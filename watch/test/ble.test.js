import test from 'node:test'
import assert from 'node:assert/strict'
import { BikeLink } from '../core/bike-link.js'
import { INITIALIZATION, POLL, UUID, hexBytes } from '../core/protocol.js'
import { connectionFailure, failureLog } from '../core/diagnostics.js'

function timer() {
  let now = 0, next = 0
  const jobs = new Map()
  return {
    setTimeout(callback, delay) { const id = ++next; jobs.set(id, { at: now + delay, callback }); return id },
    clearTimeout(id) { jobs.delete(id) },
    advance(ms) {
      const end = now + ms
      while (true) {
        const entry = [...jobs].filter(([, job]) => job.at <= end).sort((a, b) => a[1].at - b[1].at)[0]
        if (!entry) break
        now = entry[1].at; jobs.delete(entry[0]); entry[1].callback()
      }
      now = end
    },
    get size() { return jobs.size },
  }
}
function harness() {
  const clock = timer(), cb = {}, writes = [], states = [], events = [], readings = [], disconnected = [], profiles = []
  const api = {
    mstStartScan(callback) { cb.scan = callback; return true }, mstStopScan() {},
    mstOnPrepare(callback) { cb.prepare = callback }, mstOnDescWriteComplete(callback) { cb.descriptor = callback },
    mstOnCharaWriteComplete(callback) { cb.write = callback }, mstOnCharaNotification(callback) { cb.notification = callback },
    mstConnect(address, callback) { cb.connect = callback; return true },
    mstBuildProfile(profile) { profiles.push(profile); return true },
    mstWriteDescriptor(profile, uuid, desc, buffer, length) { writes.push({ kind: 'descriptor', profile, uuid, desc, hex: Buffer.from(buffer).toString('hex'), length }) },
    mstWriteCharacteristic(profile, uuid, buffer, length) { writes.push({ kind: 'write', profile, uuid, hex: Buffer.from(buffer).toString('hex'), length }) },
    mstOffAllCb() {}, mstDestroyProfileInstance() {}, mstDisconnect(id) { disconnected.push(id) },
  }
  const bike = new BikeLink(api, clock, { state: v => states.push(v), event: v => events.push(v), bike: v => readings.push(v), devices() {} })
  const candidate = { address: new Uint8Array([1, 2, 3, 4, 5, 6]).buffer }
  const connect = () => { bike.connect(candidate); cb.connect({ connected: 0, connect_id: 9 }) }
  const finish = (shape = 'object') => {
    connect()
    if (shape === 'object') cb.prepare({ profile: 31, status: 0 })
    else cb.prepare(31, 0)
    assert.equal(writes.length, 1); assert.equal(writes[0].kind, 'descriptor')
    assert.equal(writes[0].desc, '2902'); assert.equal(writes[0].hex, '0100')
    if (shape === 'object') cb.descriptor({ profile: 31, chara: UUID.notify, desc: '2902', status: 0 })
    else cb.descriptor(31, UUID.notify, UUID.cccd, 0)
    for (let i = 0; i < INITIALIZATION.length; i++) {
      clock.advance(200)
      assert.equal(writes[i + 1].hex, INITIALIZATION[i])
      // A wrong characteristic completion cannot advance the queue.
      cb.write(31, UUID.notify, 0); assert.equal(bike.operation.kind, 'write')
      if (shape === 'object') cb.write({ profile: 31, uuid: UUID.write, status: 0 })
      else cb.write(31, UUID.write, 0)
    }
  }
  return { clock, cb, api, bike, candidate, connect, finish, writes, states, events, readings, disconnected, profiles }
}

for (const shape of ['object', 'positional']) test(`BLE ${shape}: CCCD→9条初始化→延迟轮询，写操作串行`, () => {
  const h = harness(); h.finish(shape)
  assert.equal(h.bike.state, 'ready'); assert.equal(h.profiles[0].list[0].list[0].uuid, UUID.service)
  h.clock.advance(3499); assert.equal(h.writes.length, 10)
  h.clock.advance(1); assert.equal(h.writes[10].hex, POLL)
  h.clock.advance(1000); assert.equal(h.writes.length, 11) // no concurrent poll before completion
  h.cb.write(31, UUID.write, 0)
  h.clock.advance(999); assert.equal(h.writes.length, 11)
  h.clock.advance(1); assert.equal(h.writes[11].hex, POLL)
  const frame = hexBytes('025323000e800000007e04490004030000000001')
  if (shape === 'object') h.cb.notification({ profile: 31, uuid: UUID.notify, data: frame.buffer, length: 20 })
  else h.cb.notification(31, UUID.notify, frame.buffer, 20)
  assert.deepEqual(h.readings.at(-1), { cadence: 0, power: 0, resistance: 3 })
  const count = h.readings.length
  h.cb.notification(99, UUID.notify, frame.buffer, 20); h.cb.notification(31, UUID.write, frame.buffer, 20)
  h.cb.notification(31, UUID.notify, frame.buffer, 19)
  assert.equal(h.readings.length, count)
  h.bike.stop(); assert.equal(h.clock.size, 0)
})

test('12秒扫描去重、名称过滤与内存上限；停止后的扫描回调无效', () => {
  const h = harness(); h.bike.scan(); const callback = h.cb.scan
  const addr = n => new Uint8Array([n % 256, Math.floor(n / 256), 0, 0, 0, 0]).buffer
  for (let i = 0; i < 200; i++) callback({ dev_name: 'KEEP_C1_LITE_' + i, dev_addr: addr(i), rssi: -50 })
  callback({ dev_name: 'KEEP_C1_LITE_0', dev_addr: addr(0), rssi: -40 })
  callback({ dev_name: 'OTHER', dev_addr: addr(220) })
  callback({ dev_name: 'KEEP_C1_LITE', dev_addr: new ArrayBuffer(2) })
  assert.equal(h.bike.candidates.length, 12); assert.equal(Object.keys(h.bike.seen).length, 128)
  h.clock.advance(12000); assert.equal(h.bike.state, 'found')
  callback({ dev_name: 'KEEP_C1_LITE', dev_addr: addr(240) }); assert.equal(h.bike.candidates.length, 12)
  h.bike.stop(); assert.equal(h.clock.size, 0)
})

test('扫描拒绝和空结果可重试；不会虚报连接成功', () => {
  const h = harness(); h.api.mstStartScan = () => false; h.bike.scan()
  assert.equal(h.bike.state, 'scan_failed')
  h.api.mstStartScan = () => true; h.bike.scan(); h.clock.advance(12000)
  assert.equal(h.bike.state, 'empty'); h.bike.stop()
})

test('超时仅重连3次，最终失败；显式断开清理所有计时器', () => {
  const h = harness(); h.bike.connect(h.candidate)
  for (let i = 1; i <= 3; i++) {
    h.clock.advance(15000); assert.equal(h.bike.state, 'retrying')
    h.clock.advance(1500 * i); assert.equal(h.bike.state, 'connecting')
  }
  h.clock.advance(15000); assert.equal(h.bike.state, 'failed')
  assert.equal(h.events.length, 4); assert.equal(h.clock.size, 0)
  h.bike.connect(h.candidate); h.bike.stop(); h.clock.advance(100000)
  assert.equal(h.bike.state, 'idle'); assert.equal(h.clock.size, 0)
})

test('写失败/超时不进入ready；断开后迟到的成功连接被释放，旧数据被丢弃', () => {
  const h = harness(); h.connect(); h.cb.prepare({ profile: 31, status: 0 })
  h.cb.descriptor({ profile: 31, chara: UUID.notify, desc: '2902', status: 1 })
  assert.equal(h.bike.state, 'retrying'); assert.ok(h.disconnected.includes(9))
  h.bike.stop(); h.connect(); h.cb.prepare(32, 0); h.clock.advance(3000)
  assert.equal(h.bike.state, 'retrying'); assert.ok(h.events.includes('write_timeout'))
  h.bike.stop(); h.bike.connect(h.candidate)
  const oldConnect = h.cb.connect, oldNotification = h.cb.notification, oldPrepare = h.cb.prepare
  h.bike.stop(); oldConnect({ connected: 0, connect_id: 88 }); oldPrepare(88, 0)
  assert.ok(h.disconnected.includes(88)); assert.equal(h.bike.state, 'idle')
  const count = h.readings.length
  oldNotification(32, UUID.notify, hexBytes('025323000e800000007e04490004030000000001').buffer, 20)
  assert.equal(h.readings.length, count); assert.equal(h.clock.size, 0)
})

test('服务失败省略profile时立即保留P2和系统状态，迟到回调不能覆盖诊断', () => {
  const h = harness(); h.connect()
  const oldPrepare = h.cb.prepare
  h.cb.prepare({ status: 7 })
  assert.equal(h.bike.state, 'retrying')
  assert.deepEqual(h.bike.failure, { reason: 'prepare_failed', code: 'P2', label: '单车服务检查失败',
    stage: 'preparing', stageLabel: '检查单车服务', attempt: 1, status: 7 })
  oldPrepare({ profile: 31, status: 0 }); assert.equal(h.writes.length, 0)
  h.clock.advance(1500); h.cb.connect({ connected: 0, connect_id: 10 })
  h.cb.prepare({ status: -2 }); assert.equal(h.bike.failure.attempt, 2)
  assert.equal(h.bike.failure.status, -2)
  h.bike.stop(); assert.equal(h.bike.failure, null)
})

test('区分连接C3与服务P3超时；仅显式false立即拒绝，不将无返回值误判为失败', () => {
  const h = harness(); h.bike.connect(h.candidate)
  assert.equal(h.cb.prepare, undefined) // Register profile callbacks after native connection.
  h.clock.advance(15000); assert.equal(h.bike.failure.code, 'C3')
  h.bike.stop()
  h.api.mstBuildProfile = () => undefined
  h.api.mstConnect = (address, callback) => { h.cb.connect = callback }
  h.bike.connect(h.candidate); assert.equal(h.bike.state, 'connecting')
  h.cb.connect({ connected: 0, connect_id: 9 }); assert.equal(h.bike.state, 'preparing')
  h.clock.advance(14999); assert.equal(h.bike.state, 'preparing')
  h.clock.advance(1); assert.equal(h.bike.failure.code, 'P3')
  h.bike.stop(); h.connect(); h.cb.prepare({ profile: 31, status: 0 })
  assert.equal(h.bike.state, 'subscribing'); assert.equal(h.writes.length, 1)
  h.bike.stop(); h.api.mstBuildProfile = () => false; h.connect()
  assert.equal(h.bike.failure.code, 'P1'); assert.equal(h.writes.length, 1)
  h.bike.stop()
})

test('异步连接回调中的接口异常可诊断；缺失profile与回调注册拒绝各自有短码', () => {
  const h = harness(); h.api.mstBuildProfile = () => { throw new Error('private payload') }
  assert.doesNotThrow(() => h.connect())
  assert.equal(h.bike.failure.code, 'E1'); assert.equal(h.bike.failure.stage, 'preparing')
  h.bike.stop(); h.api.mstBuildProfile = () => true; h.connect()
  h.cb.prepare({ status: 0 }); assert.equal(h.bike.failure.code, 'P4')
  h.bike.stop(); h.api.mstOnPrepare = () => false; h.connect()
  assert.equal(h.bike.failure.code, 'P5'); assert.equal(h.writes.length, 0)
  h.bike.stop()
})

test('诊断仅固定阶段与整数状态，拒绝外来正文；profile为数值0不误判缺失', () => {
  const invalid = connectionFailure('private identity', 'private path', 999, 'private payload')
  assert.equal(invalid.code, 'E1'); assert.equal(invalid.status, null); assert.equal(invalid.attempt, 4)
  assert.ok(!failureLog(invalid).includes('private'))
  assert.equal(failureLog(connectionFailure('prepare_failed', 'preparing', 2, -1)),
    'ble_event=prepare_failed code=P2 stage=preparing attempt=2 status=-1')
  const h = harness(); h.connect(); h.cb.prepare(0, 0)
  assert.equal(h.bike.state, 'subscribing'); assert.equal(h.writes[0].profile, 0)
  h.bike.stop()
})

test('四小时模拟轮询保持单写串行和有界任务，停止后不再写入', () => {
  const h = harness(); h.finish()
  const states = h.states.length
  h.clock.advance(3500)
  for (let i = 0; i < 14400; i++) {
    assert.equal(h.bike.operation.hex, POLL)
    assert.equal(h.bike.queue.length, 0)
    assert.equal(h.bike.timers.length, 1); assert.equal(h.clock.size, 1)
    h.cb.write({ profile: 31, uuid: UUID.write, status: 0 })
    assert.equal(h.bike.timers.length, 1); assert.equal(h.clock.size, 1)
    h.clock.advance(1000)
  }
  assert.equal(h.states.length, states) // no per-poll state/UI/log churn
  const writes = h.writes.length
  h.bike.stop(); h.clock.advance(60000)
  assert.equal(h.writes.length, writes); assert.equal(h.clock.size, 0); assert.equal(h.bike.timers.length, 0)
})
