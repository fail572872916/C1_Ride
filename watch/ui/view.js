import * as ui from '@zos/ui'
import { duration } from '../core/ride.js'

export const COLORS = Object.freeze({
  background: 0x080f20, surface: 0x172a46, pressed: 0x294566,
  blue: 0x93d4ff, silver: 0xd7e8ff, ink: 0x101d31, text: 0xf0f5ff,
  muted: 0xabbdd5, dim: 0x6b809d, danger: 0xffbba8,
})
const missing = value => value === null || value === undefined ? '—' : String(value)
const pad = number => String(number).padStart(2, '0')
export function dateLabel(timestamp) {
  const date = new Date(timestamp)
  return `${pad(date.getMonth() + 1)}/${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}
const STATE = {
  idle: '未连接', scanning: '正在搜索单车…', found: '请选择自己的单车', empty: '未找到 C1 Lite',
  scan_failed: '扫描失败，请重试', connecting: '正在连接…', preparing: '正在检查单车服务…',
  subscribing: '正在订阅数据…', initializing: '正在初始化…', ready: '单车已连接',
  retrying: '连接中断，正在重试…', failed: '连接失败，请重新扫描',
}

// One native page with explicit screen states. The data ticker only updates existing text widgets.
export class RideView {
  constructor(model, actions) {
    this.model = model; this.actions = actions; this.widgets = []
    this.screen = 'home'; this.historyPage = 0; this.scanPage = 0
    this.textWrites = 0; this.homeBuilds = 0
  }
  add(type, options) {
    const result = ui.createWidget(type, options)
    this.widgets.push(result)
    return result
  }
  text(x, y, w, h, text, size = 24, color = COLORS.text) {
    return this.add(ui.widget.TEXT, { x, y, w, h, text: String(text), text_size: size, color,
      align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V, text_style: ui.text_style.ELLIPSIS })
  }
  liveText(key, x, y, w, h, value, size, color) {
    this.refs[key] = this.text(x, y, w, h, value, size, color)
    this.textValues[key] = String(value)
  }
  setText(key, value) {
    const text = String(value)
    if (this.textValues[key] === text) return
    this.refs[key].setProperty(ui.prop.TEXT, text)
    this.textValues[key] = text; this.textWrites++
  }
  button(x, y, w, h, text, action, primary = false, enabled = true, size = 25) {
    return this.add(ui.widget.BUTTON, { x, y, w, h, text, text_size: size, radius: Math.min(28, h / 2),
      normal_color: primary && enabled ? COLORS.silver : COLORS.surface,
      press_color: enabled ? primary ? 0x9bc4e8 : COLORS.pressed : COLORS.surface,
      color: enabled ? primary ? COLORS.ink : COLORS.text : COLORS.dim,
      click_func: () => { if (enabled) action() },
    })
  }
  clear() {
    for (const item of this.widgets) ui.deleteWidget(item)
    this.widgets = []; this.refs = {}; this.textValues = {}
    this.add(ui.widget.FILL_RECT, { x: 0, y: 0, w: 466, h: 466, color: COLORS.background })
  }
  header(title, subtitle = '') {
    this.text(133, 34, 200, 40, title, 28, COLORS.silver)
    if (subtitle) this.text(80, 80, 306, 32, subtitle, 21, COLORS.muted)
  }
  connectionMode() {
    if (this.model.linkState === 'failed' && this.model.linkFailure) return 'failed'
    return ['ready', 'initializing', 'preparing', 'connecting', 'subscribing', 'retrying'].includes(this.model.linkState) ? 'linked' : 'idle'
  }
  home() {
    this.homeBuilds++
    this.screen = 'home'; this.clear()
    const snapshot = this.model.snapshot(), session = this.model.session
    this.text(133, 29, 200, 34, '骑伴 C1', 27, COLORS.silver)
    this.connectionModeKey = this.connectionMode()
    this.button(96, 73, 180, 48, this.connectionModeKey === 'failed' ? '连接诊断' : this.connectionModeKey === 'linked' ? '连接管理' : '连接单车', () => this.actions.connection())
    this.button(286, 73, 84, 48, '记录', () => this.showHistory(), false, true, 23)
    this.add(ui.widget.IMG, { x: 98, y: 123, w: 270, h: 153, src: 'gauge.png' })
    this.liveText('status', 83, 126, 300, 28, '', 21, COLORS.muted)
    this.liveText('cadence', 126, 154, 214, 86, missing(snapshot.cadence), 80, COLORS.blue)
    this.text(133, 236, 200, 26, '踏频  rpm', 22, COLORS.muted)
    this.liveText('power', 86, 265, 94, 38, missing(snapshot.power), 28, COLORS.text)
    this.text(86, 300, 94, 26, '功率 W', 21, COLORS.muted)
    this.liveText('heart', 189, 265, 88, 38, missing(snapshot.heart), 32, COLORS.blue)
    this.text(189, 300, 88, 26, '心率', 21, COLORS.muted)
    this.liveText('resistance', 286, 265, 94, 38, missing(snapshot.resistance), 32, COLORS.text)
    this.text(286, 300, 94, 26, '阻力', 21, COLORS.muted)
    this.liveText('elapsed', 128, 326, 210, 34, duration(session.elapsed), 32, COLORS.silver)
    this.canStart = snapshot.cadence !== null
    if (!session.active) {
      this.button(111, 365, 244, 56, '开始记录', () => this.actions.start(), true, snapshot.cadence !== null)
    } else {
      this.button(111, 365, 116, 56, session.state === 'running' ? '暂停' : '继续', () => this.actions.togglePause(), true)
      this.button(239, 365, 116, 56, '保存', () => this.confirm('save'))
    }
    this.refresh(snapshot)
  }
  refresh(snapshot) {
    if (this.screen !== 'home') return
    if (this.connectionModeKey !== this.connectionMode()) { this.home(); return }
    snapshot = snapshot || this.model.snapshot()
    const session = this.model.session
    // Rebuild only when the immutable native button closure actually changes.
    const canStart = snapshot.cadence !== null
    if (!session.active && this.canStart !== canStart) { this.home(); return }
    let status = STATE[this.model.linkState] || '未连接'
    const failure = this.model.linkFailure
    if (failure && this.model.linkState === 'failed') status = `${failure.label} · ${failure.code}`
    else if (failure && this.model.linkState === 'retrying') status = `重试中 · ${failure.code}`
    if (this.model.linkState === 'ready' && snapshot.cadence === null) status = '等待新的单车数据'
    if (session.active) status = session.state === 'running' ? '记录中 · ' + status : '已暂停 · 不计时'
    this.setText('status', status); this.setText('cadence', missing(snapshot.cadence)); this.setText('power', missing(snapshot.power))
    this.setText('heart', missing(snapshot.heart)); this.setText('resistance', missing(snapshot.resistance))
    this.setText('elapsed', duration(session.elapsed))
  }
  connectionIssue() {
    const failure = this.model.linkFailure
    if (!failure) { this.home(); return }
    this.screen = 'connection-issue'; this.clear()
    this.header('连接诊断', failure.label)
    this.text(80, 130, 306, 68, failure.code, 56, COLORS.blue)
    this.text(80, 211, 306, 34, `阶段：${failure.stageLabel}`, 25)
    this.text(80, 254, 306, 34, `系统状态：${missing(failure.status)}`, 25)
    this.text(80, 294, 306, 30, `尝试 ${failure.attempt} / 4 · 反馈短码和状态即可`, 21, COLORS.muted)
    this.button(111, 351, 116, 56, '重新扫描', () => this.actions.scan(), true, true, 22)
    this.button(239, 351, 116, 56, '返回', () => this.home())
  }
  scan(resetPage = false) {
    if (resetPage) this.scanPage = 0
    this.screen = 'scan'; this.clear()
    const all = this.model.candidates
    this.scanPage = Math.min(this.scanPage, Math.max(0, Math.ceil(all.length / 2) - 1))
    this.header('连接单车', `${STATE[this.model.linkState] || '选择单车'} · ${all.length} 台`)
    const start = this.scanPage * 2
    all.slice(start, start + 2).forEach((candidate, i) => {
      const rssi = Number.isFinite(candidate.rssi) ? `${candidate.rssi} dBm` : '信号未知'
      this.button(80, 141 + i * 74, 306, 62, `C1 Lite · ${start + i + 1}   ${rssi}`, () => this.confirm('connect', candidate), false, true, 24)
    })
    if (!all.length) {
      this.text(80, 158, 306, 44, this.model.linkState === 'scanning' ? '请给单车通电' : '本次未找到 C1 Lite', 27)
      this.text(75, 211, 316, 64, '退出正在连接单车的应用\n靠近单车后重新扫描', 23, COLORS.muted).setProperty(ui.prop.MORE,
        { x: 75, y: 211, w: 316, h: 64, text_style: ui.text_style.WRAP })
    }
    if (all.length > 2) {
      this.button(113, 289, 114, 50, '上一页', () => { this.scanPage--; this.scan() }, false, this.scanPage > 0, 22)
      this.button(239, 289, 114, 50, '下一页', () => { this.scanPage++; this.scan() }, false, start + 2 < all.length, 22)
    }
    this.button(113, 351, 114, 56, '重扫', () => this.actions.scan(), true, this.model.linkState !== 'scanning')
    this.button(239, 351, 114, 56, '返回', () => this.home())
  }
  confirm(kind, candidate = null) {
    this.screen = 'confirm'; this.confirmKind = kind; this.clear()
    const data = {
      connect: ['连接 C1 Lite？', '退出手机上的 Keep / 骑伴\n让单车空闲可连接\n阻力仅显示，不调节', '连接', () => this.actions.connect(candidate)],
      disconnect: ['单车连接', '断开后读数显示为“—”\n正在记录时计时继续\n重新连接后继续接收', '断开', () => this.actions.disconnect()],
      save: ['结束并保存？', `有效用时 ${duration(this.model.session.elapsed)}\n记录保存在手表本机\n结束后可在“记录”中查看`, '保存', () => this.actions.save(false)],
      exit: ['保存并退出？', '本次将保存为中断记录\n打开“记录”可查看\n暂不支持继续同次骑行', '退出', () => this.actions.save(true, true)],
    }[kind]
    this.header(data[0])
    this.text(85, 147, 296, 146, data[1], 25, COLORS.muted).setProperty(ui.prop.MORE,
      { x: 85, y: 147, w: 296, h: 146, text_style: ui.text_style.WRAP, line_space: 12 })
    this.button(111, 346, 116, 60, '取消', () => this.home())
    this.button(239, 346, 116, 60, data[2], data[3], true)
  }
  showHistory(page = 0) {
    this.screen = 'history'; this.historyPage = Math.max(0, page); this.clear()
    let paths
    try { paths = this.actions.list().filter(path => path !== this.model.session.path) }
    catch (_) { this.error('无法读取本机记录'); return }
    const totalPages = Math.max(1, Math.ceil(paths.length / 3))
    this.historyPage = Math.min(this.historyPage, totalPages - 1)
    this.header('本机记录', `共 ${paths.length} 次 · ${this.historyPage + 1} / ${totalPages}`)
    paths.slice(this.historyPage * 3, this.historyPage * 3 + 3).forEach((path, i) => {
      let summary
      try { summary = this.actions.summary(path) } catch (_) { /* retain and show unreadable entry */ }
      const label = summary ? `${dateLabel(summary.started)} · ${duration(summary.elapsed)}` : '记录未完整写入 · 点击查看'
      this.button(80, 124 + i * 70, 306, 62, label, () => this.detail(path), false, true, 24)
    })
    if (!paths.length) {
      this.text(100, 175, 266, 48, '还没有骑行记录', 29)
      this.text(80, 231, 306, 36, '连接单车，开始后手动保存', 23, COLORS.muted)
    }
    this.button(113, 338, 114, 50, '上一页', () => this.showHistory(this.historyPage - 1), false, this.historyPage > 0, 22)
    this.button(239, 338, 114, 50, '下一页', () => this.showHistory(this.historyPage + 1), false, this.historyPage + 1 < totalPages, 22)
    this.button(185, 398, 96, 48, '返回', () => this.home(), false, true, 22)
  }
  detail(path) {
    this.screen = 'detail'; this.clear()
    let summary
    try { summary = this.actions.summary(path) } catch (_) { /* show preserved unreadable entry */ }
    if (!summary) { this.error('记录不完整，原文件已保留'); return }
    this.header('骑行详情', `${dateLabel(summary.started)} · ${summary.status === 'saved' ? '已保存' : '中断记录'}`)
    this.text(90, 122, 286, 70, duration(summary.elapsed), 58, COLORS.blue)
    this.text(113, 190, 240, 30, '有效用时 · 暂停不计时', 22, COLORS.muted)
    this.text(100, 229, 266, 28, '样本均值 / 峰值', 21, COLORS.muted)
    const metric = (key, label, unit, y) => {
      const stat = summary.stats[key]
      this.text(70, y, 326, 32, `${label}  ${missing(stat.mean)} / ${missing(stat.max)} ${unit}`, 25)
    }
    metric('cadence', '踏频', 'rpm', 267)
    metric('power', '单车功率', 'W', 303)
    metric('heart', '心率', 'bpm', 339)
    this.button(140, 377, 186, 56, '返回记录', () => this.showHistory(this.historyPage), true)
  }
  error(message) {
    this.screen = 'error'; this.clear(); this.header('请稍后重试')
    this.text(80, 155, 306, 130, message, 25, COLORS.danger).setProperty(ui.prop.MORE,
      { x: 80, y: 155, w: 306, h: 130, text_style: ui.text_style.WRAP })
    this.button(140, 345, 186, 60, '返回', () => this.home(), true)
  }
  back() {
    if (this.screen !== 'home') { this.home(); return true }
    if (this.model.session.active) { this.confirm('exit'); return true }
    return false
  }
  destroy() {
    for (const item of this.widgets) ui.deleteWidget(item)
    this.widgets = []; this.refs = {}; this.textValues = {}
  }
}
