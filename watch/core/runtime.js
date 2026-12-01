// At most one scheduled tick. Slow synchronous IO/UI gets a full rest interval;
// missed ticks are never replayed with invented samples or a burst of work.
export class ForegroundTicker {
  constructor(clock, task) {
    this.clock = clock; this.task = task; this.active = false; this.timer = undefined
  }
  start() {
    if (this.active) return
    this.active = true; this.schedule()
  }
  schedule() {
    const due = this.clock.now() + 1000
    this.timer = this.clock.setTimeout(() => {
      this.timer = undefined
      if (!this.active) return
      try { this.task(Math.max(0, this.clock.now() - due)) }
      finally { if (this.active) this.schedule() }
    }, 1000)
  }
  stop() {
    this.active = false
    if (this.timer !== undefined) this.clock.clearTimeout(this.timer)
    this.timer = undefined
  }
}

// Fixed-size counters, not a trace/sample buffer. Only technical timings and
// queue sizes are emitted, at most once per minute. No reading or identity.
export class RuntimeStats {
  constructor(now) { this.reset(now) }
  reset(now) {
    this.since = now; this.ticks = 0; this.textWrites = 0; this.homeBuilds = 0
    this.sampleMaxMs = 0; this.uiMaxMs = 0; this.lagMaxMs = 0
    this.bleQueueMax = 0; this.bleTimersMax = 0
  }
  observe(values) {
    this.ticks++
    this.textWrites += values.textWrites; this.homeBuilds += values.homeBuilds
    this.sampleMaxMs = Math.max(this.sampleMaxMs, Math.max(0, Math.floor(values.sampleMs)))
    this.uiMaxMs = Math.max(this.uiMaxMs, Math.max(0, Math.floor(values.uiMs)))
    this.lagMaxMs = Math.max(this.lagMaxMs, Math.max(0, Math.floor(values.lagMs)))
    this.bleQueueMax = Math.max(this.bleQueueMax, values.bleQueue)
    this.bleTimersMax = Math.max(this.bleTimersMax, values.bleTimers)
    if (values.now < this.since) { this.reset(values.now); return null }
    if (values.now - this.since < 60000) return null
    const line = `runtime windowMs=${values.now - this.since} ticks=${this.ticks}` +
      ` textWrites=${this.textWrites} homeBuilds=${this.homeBuilds}` +
      ` sampleMaxMs=${this.sampleMaxMs} uiMaxMs=${this.uiMaxMs} lagMaxMs=${this.lagMaxMs}` +
      ` bleQueueMax=${this.bleQueueMax} bleTimersMax=${this.bleTimersMax}`
    this.reset(values.now)
    return line
  }
}
