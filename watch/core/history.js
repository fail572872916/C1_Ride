export const isRideFile = name => /^c1w-[0-9]{13}(?:-[0-9]{1,3})?\.csv$/.test(name)

// Streaming, bounded-memory reducer: a long ride is never loaded as one string.
export class SummaryReader {
  constructor() {
    this.pending = ''; this.header = false; this.started = null
    this.elapsed = 0; this.rows = 0; this.invalid = 0; this.status = 'interrupted'
    this.stats = {}
    for (const key of ['cadence', 'power', 'resistance', 'heart']) this.stats[key] = { sum: 0, count: 0, max: null }
  }
  feed(chunk) {
    this.pending += chunk
    let end
    while ((end = this.pending.indexOf('\n')) >= 0) {
      const line = this.pending.slice(0, end).replace(/\r$/, '')
      this.pending = this.pending.slice(end + 1)
      this.line(line)
    }
    if (this.pending.length > 256) { this.pending = ''; this.invalid++ }
  }
  line(line) {
    if (line === 'timestamp_ms,elapsed_ms,cadence_rpm,power_w,resistance,heart_bpm') { this.header = true; return }
    if (!this.header || !line) return
    const cells = line.split(',')
    if (cells[0][0] === '#') {
      if (cells.length !== 3 || !/^\d+$/.test(cells[1]) || !/^\d+$/.test(cells[2])) return
      if (cells[0] === '#start' && this.started === null) this.started = Number(cells[1])
      if (this.started === null) return
      if (!['#start', '#pause', '#resume', '#saved', '#interrupted'].includes(cells[0])) return
      this.elapsed = Math.max(this.elapsed, Number(cells[2]))
      if (cells[0] === '#saved') this.status = 'saved'
      if (cells[0] === '#interrupted') this.status = 'interrupted'
      return
    }
    if (this.started === null || cells.length !== 6 || !/^\d+$/.test(cells[0]) || !/^\d+$/.test(cells[1])) { this.invalid++; return }
    const values = cells.slice(2).map(value => value === '' ? null : /^\d+$/.test(value) ? Number(value) : NaN)
    if (values.some(value => value !== null && (!Number.isFinite(value) || value > 65534))
      || values[0] !== null && values[0] > 254 || values[2] !== null && values[2] > 254
      || values[3] !== null && (values[3] <= 0 || values[3] >= 255)) { this.invalid++; return }
    this.elapsed = Math.max(this.elapsed, Number(cells[1])); this.rows++
    Object.keys(this.stats).forEach((key, i) => {
      if (values[i] === null) return
      const stat = this.stats[key]
      stat.sum += values[i]; stat.count++; stat.max = stat.max === null ? values[i] : Math.max(stat.max, values[i])
    })
  }
  result() {
    if (!this.header || this.started === null) return null
    const stats = {}
    for (const key of Object.keys(this.stats)) {
      const stat = this.stats[key]
      stats[key] = { mean: stat.count ? Math.round(stat.sum / stat.count) : null, max: stat.max, count: stat.count }
    }
    return { started: this.started, elapsed: this.elapsed, rows: this.rows, status: this.status,
      invalid: this.invalid + (this.pending ? 1 : 0), stats }
  }
}
