export class LiveReadings {
  constructor() { this.clearBike(); this.clearHeart() }
  clearBike() { this.bike = null; this.bikeAt = null }
  clearHeart() { this.heart = null; this.heartAt = null }
  updateBike(reading, now) { this.bike = reading; this.bikeAt = now }
  updateHeart(bpm, now) {
    // Zepp's unavailable/sentinel values must not refresh a previous measurement.
    if (!Number.isInteger(bpm) || bpm <= 0 || bpm >= 255) { this.clearHeart(); return }
    this.heart = bpm; this.heartAt = now
  }
  snapshot(now) {
    const fresh = (at, timeout) => at !== null && now >= at && now - at <= timeout
    const bike = fresh(this.bikeAt, 5000) ? this.bike : null
    return {
      cadence: bike ? bike.cadence : null,
      power: bike ? bike.power : null,
      resistance: bike ? bike.resistance : null,
      heart: fresh(this.heartAt, 12000) ? this.heart : null,
    }
  }
}

export const CSV_HEADER = 'timestamp_ms,elapsed_ms,cadence_rpm,power_w,resistance,heart_bpm\n'
const marker = (type, now, elapsed) => `#${type},${now},${Math.floor(elapsed)}\n`
const field = value => value === null || value === undefined ? '' : String(value)

// A synchronous append-only sink is injected by the platform adapter.
export class RideSession {
  constructor(store) {
    this.store = store
    this.state = 'idle'
    this.elapsed = 0
    this.path = null
    this.lastSample = -1
    this.dirtyTail = false
  }
  get active() { return this.state !== 'idle' }
  advance(now) {
    if (this.state === 'running') this.elapsed += Math.max(0, now - this.clock)
    this.clock = now
    return this.elapsed
  }
  start(now) {
    if (this.active) return false
    // Do not mark recording as started until exclusive file creation succeeds.
    const path = this.store.create(now, CSV_HEADER + marker('start', now, 0))
    this.path = path; this.elapsed = 0; this.clock = now
    this.lastSample = -1; this.dirtyTail = false; this.state = 'running'
    return true
  }
  append(text) {
    try {
      // A previous partial write must not swallow the next marker or sample.
      this.store.append(this.path, (this.dirtyTail ? '\n' : '') + text)
      this.dirtyTail = false
    } catch (error) {
      this.dirtyTail = true; this.state = 'paused'
      throw error
    }
  }
  sample(now, values) {
    this.advance(now)
    if (this.state !== 'running' || this.elapsed - this.lastSample < 1000 && this.lastSample >= 0) return
    const line = [now, Math.floor(this.elapsed), values.cadence, values.power, values.resistance, values.heart].map(field).join(',') + '\n'
    try {
      this.append(line)
      this.lastSample = this.elapsed
    } catch (error) {
      this.state = 'paused'
      throw error
    }
  }
  pause(now) {
    if (this.state !== 'running') return
    this.advance(now); this.state = 'paused'
    this.append(marker('pause', now, this.elapsed))
  }
  resume(now) {
    if (this.state !== 'paused') return
    this.append(marker('resume', now, this.elapsed))
    this.clock = now; this.state = 'running'
  }
  finish(now, interrupted = false) {
    if (!this.active) return null
    this.advance(now)
    // Failure keeps the file and the session available for another save attempt.
    this.state = 'paused'
    this.append(marker(interrupted ? 'interrupted' : 'saved', now, this.elapsed))
    const path = this.path
    this.state = 'idle'; this.path = null
    return path
  }
}

export function duration(ms) {
  const seconds = Math.max(0, Math.floor(ms / 1000))
  const minutes = Math.floor(seconds / 60)
  return minutes < 60 ? `${String(minutes).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
    : `${Math.floor(minutes / 60)}:${String(minutes % 60).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
}
