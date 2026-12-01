import { UUID, INITIALIZATION, POLL, hexBytes, decode, sameUuid, isC1Lite } from './protocol.js'
import { connectionFailure } from './diagnostics.js'

const PROFILE = 'c1ride_lite'
const addressKey = buffer => Array.from(new Uint8Array(buffer)).map(v => v.toString(16).padStart(2, '0')).join('')

// The native BLE and timer APIs are injected so cancellation and sequencing can be checked on a PC.
export class BikeLink {
  constructor(api, clock, listener) {
    this.api = api; this.clock = clock; this.listener = listener
    this.epoch = 0; this.scanEpoch = 0; this.timers = []
    this.profile = null; this.connection = null; this.state = 'idle'
    this.candidates = []; this.seen = {}; this.wanted = false
    this.queue = []; this.operation = null; this.retries = 0
    this.failure = null
  }
  later(ms, callback) {
    const id = this.clock.setTimeout(() => {
      this.timers = this.timers.filter(value => value !== id)
      callback()
    }, ms)
    this.timers.push(id)
    return id
  }
  cancelTimer(id) {
    if (id === undefined || id === null) return
    this.clock.clearTimeout(id); this.timers = this.timers.filter(value => value !== id)
  }
  status(state) {
    if (this.state === state) return
    this.state = state; this.listener.state(state)
  }
  scan() {
    this.stop()
    this.candidates = []; this.seen = {}
    const token = ++this.scanEpoch
    this.status('scanning'); this.publish()
    try {
      const accepted = this.api.mstStartScan(result => {
        if (token !== this.scanEpoch || this.state !== 'scanning' || !result || !result.dev_addr) return
        const address = new Uint8Array(result.dev_addr)
        if (address.byteLength !== 6) return
        const key = addressKey(address)
        const first = !this.seen[key]
        // A bounded set avoids unlimited memory use in a busy BLE environment.
        const tracked = first && Object.keys(this.seen).length < 128
        if (tracked) this.seen[key] = true
        let added = false
        if (isC1Lite(result.dev_name) && !this.candidates.some(item => item.key === key) && this.candidates.length < 12) {
          this.candidates.push({ key, address: new Uint8Array(address).buffer, rssi: result.rssi })
          added = true
        }
        // Only candidate changes affect the visible list; unrelated advertisements do not redraw it.
        if (added) this.publish()
      })
      if (!accepted) { this.endScan(); this.status('scan_failed'); return }
      this.later(12000, () => { if (token === this.scanEpoch) this.endScan() })
    } catch (_) { this.endScan(); this.status('scan_failed') }
  }
  publish() { this.listener.devices(this.candidates.slice(), Object.keys(this.seen).length) }
  endScan() {
    this.scanEpoch++
    try { this.api.mstStopScan() } catch (_) { /* already stopped */ }
    if (this.state === 'scanning') this.status(this.candidates.length ? 'found' : 'empty')
    this.publish()
  }
  connect(candidate) {
    this.stop()
    this.selected = { address: new Uint8Array(candidate.address).buffer }
    this.wanted = true; this.retries = 0
    this.open()
  }
  clearConnection() {
    this.epoch++
    for (const id of this.timers) this.clock.clearTimeout(id)
    this.timers = []; this.queue = []; this.operation = null; this.pollTimer = undefined
    const profile = this.profile, connection = this.connection
    this.profile = null; this.connection = null
    try { this.api.mstOffAllCb() } catch (_) { /* no callbacks */ }
    if (profile !== null) { try { this.api.mstDestroyProfileInstance(profile) } catch (_) { /* best effort */ } }
    if (connection !== null) { try { this.api.mstDisconnect(connection) } catch (_) { /* already disconnected */ } }
    this.listener.bike(null)
  }
  stop() {
    this.wanted = false
    this.failure = null
    this.endScan(); this.clearConnection(); this.status('idle')
  }
  fail(token, reason, status) {
    if (token !== this.epoch || !this.wanted) return
    this.failure = connectionFailure(reason, this.state, this.retries + 1, status)
    this.clearConnection()
    this.listener.event(reason, this.failure)
    if (++this.retries > 3) { this.wanted = false; this.status('failed'); return }
    this.status('retrying')
    const next = this.epoch
    this.later(1500 * this.retries, () => { if (this.wanted && next === this.epoch) this.open() })
  }
  open() {
    const token = ++this.epoch
    this.status('connecting')
    this.prepared = false
    const fail = (reason, status) => this.fail(token, reason, status)
    const matches = profile => token === this.epoch && this.profile !== null && profile === this.profile
    const registerCallbacks = () => {
      const registered = this.api.mstOnPrepare((profile, status) => {
        // OS 3 sample firmware passes a result object; newer reference docs use positional args.
        if (profile && typeof profile === 'object') { status = profile.status; profile = profile.profile }
        if (token !== this.epoch || this.connection === null || this.prepared) return
        if (this.profile !== null && this.profile !== profile) return
        const hasProfile = Number.isInteger(profile)
        if (this.profile === null && hasProfile) this.profile = profile
        // A failed discovery may omit the profile pointer. Preserve its real error
        // instead of silently ignoring the callback and reporting a generic timeout.
        if (status !== 0) { fail('prepare_failed', status); return }
        if (!hasProfile) { fail('profile_invalid'); return }
        if (!matches(profile)) return
        this.prepared = true
        this.cancelTimer(this.watchdog)
        this.status('subscribing')
        this.queue = [{ kind: 'descriptor', hex: '0100' }].concat(INITIALIZATION.map(hex => ({ kind: 'write', hex })))
        this.pump(token)
      })
      if (registered === false) { fail('callback_rejected'); return false }
      this.api.mstOnDescWriteComplete((profile, uuid, desc, status) => {
        if (profile && typeof profile === 'object') {
          const result = profile
          profile = result.profile; uuid = result.chara || result.uuid
          desc = result.desc || result.descUUID; status = result.status
        }
        if (matches(profile) && sameUuid(uuid, UUID.notify) && sameUuid(desc, UUID.cccd)) this.complete(token, 'descriptor', status)
      })
      this.api.mstOnCharaWriteComplete((profile, uuid, status) => {
        if (profile && typeof profile === 'object') {
          const result = profile
          profile = result.profile; uuid = result.uuid; status = result.status
        }
        if (matches(profile) && sameUuid(uuid, UUID.write)) this.complete(token, 'write', status)
      })
      this.api.mstOnCharaNotification((profile, uuid, data, length) => {
        if (profile && typeof profile === 'object') {
          const result = profile
          profile = result.profile; uuid = result.uuid; data = result.data; length = result.length
        }
        if (!matches(profile) || !sameUuid(uuid, UUID.notify) || length !== 20) return
        const reading = decode(data)
        if (reading) this.listener.bike(reading)
      })
      return true
    }
    try {
      this.watchdog = this.later(15000, () => fail('connection_timeout'))
      const accepted = this.api.mstConnect(this.selected.address, result => {
        if (token !== this.epoch) {
          // A cancelled connect can still succeed later. Release that orphan, without touching the new link.
          if (result && result.connected === 0 && result.connect_id !== this.connection) {
            try { this.api.mstDisconnect(result.connect_id) } catch (_) { /* already closed */ }
          }
          return
        }
        if (!result || result.connected !== 0) { fail('connection_lost', result && result.connected); return }
        this.connection = result.connect_id
        this.status('preparing')
        this.cancelTimer(this.watchdog)
        this.watchdog = this.later(15000, () => fail('prepare_timeout'))
        // Match the official OS 3 sample's callback registration order.
        try {
          if (!registerCallbacks()) return
          const built = this.api.mstBuildProfile({
            pair: false, id: this.connection, profile: PROFILE, dev: this.selected.address,
            len: 1, list: [{ uuid: true, size: 1, len: 1, list: [{ uuid: UUID.service, permission: 0, serv: 0, len1: 2, len2: 2, list: [
              { uuid: UUID.notify, permission: 0, desc: 1, len: 1, list: [{ uuid: '2902', permission: 0 }] },
              { uuid: UUID.write, permission: 0, desc: 0, len: 0, list: [] },
            ] }] }],
          })
          // Only an explicit false is an immediate rejection. Firmware that does
          // not return a value must still be allowed to finish asynchronously.
          if (built === false && token === this.epoch && !this.prepared) { fail('profile_failed'); return }
          // Follow the official OS 3 feature sample: build asynchronously emits mstOnPrepare.
          // The callback supplies the actual pointer; do not issue a second prepare/discovery.
        } catch (_) { fail('ble_exception') }
      })
      if (accepted === false && token === this.epoch && this.connection === null) { fail('connect_rejected'); return }
    } catch (_) { fail('ble_exception') }
  }
  pump(token) {
    if (token !== this.epoch || this.profile === null || this.operation) return
    if (!this.queue.length) return
    const item = this.queue.shift(), bytes = hexBytes(item.hex)
    this.operation = item
    item.timeout = this.later(3000, () => this.fail(token, 'write_timeout'))
    try {
      // The OS 3 reference sample uses the 16-bit descriptor UUID here.
      if (item.kind === 'descriptor') this.api.mstWriteDescriptor(this.profile, UUID.notify, '2902', bytes.buffer, bytes.length)
      else this.api.mstWriteCharacteristic(this.profile, UUID.write, bytes.buffer, bytes.length)
    } catch (_) { this.fail(token, 'write_exception') }
  }
  complete(token, kind, status) {
    if (token !== this.epoch || !this.operation || this.operation.kind !== kind) return
    const item = this.operation
    this.cancelTimer(item.timeout); this.operation = null
    if (status !== 0) { this.fail(token, 'write_failed', status); return }
    if (this.queue.length) {
      this.status('initializing'); this.later(200, () => this.pump(token))
    } else {
      this.failure = null
      this.status('ready'); this.schedulePoll(token, item.poll ? 1000 : 3500)
    }
  }
  schedulePoll(token, delay) {
    if (this.pollTimer !== undefined) this.cancelTimer(this.pollTimer)
    this.pollTimer = this.later(delay, () => {
      this.pollTimer = undefined
      if (token !== this.epoch || this.state !== 'ready') return
      this.queue.push({ kind: 'write', hex: POLL, poll: true }); this.pump(token)
    })
  }
}
