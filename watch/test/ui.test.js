import test from 'node:test'
import assert from 'node:assert/strict'
import { harness, captureStates, ui } from './ui-harness.js'

test('未连接不显示示例值，开始按钮随有效数据启用；刷新不持续创建控件', () => {
  const h = harness(); h.view.home()
  h.tap('开始记录'); assert.equal(h.called.length, 0)
  assert.equal(ui.snapshot().filter(item => item.text === '—').length, 4)
  h.model.linkState = 'ready'; Object.assign(h.state, { cadence: 0, power: 0 })
  h.view.refresh(); h.tap('开始记录'); assert.deepEqual(h.called[0], ['start'])
  const count = ui.widgets.length
  for (let i = 0; i < 60; i++) h.view.refresh()
  assert.equal(ui.widgets.length, count)
  h.state.cadence = null; h.view.refresh(); h.tap('开始记录'); assert.equal(h.called.length, 1)
  h.view.destroy(); assert.equal(ui.snapshot().length, 0)
})

test('三小时稳定读数只更新用时；暂停不重写原生文本，切页清理缓存', () => {
  const h = harness()
  h.model.linkState = 'ready'; Object.assign(h.state, { cadence: 0, power: 0, resistance: 3, heart: null })
  Object.assign(h.session, { active: true, state: 'running' }); h.view.home()
  const count = ui.widgets.length, initialWrites = ui.widgets.reduce((n, item) => n + item.textWrites, 0)
  for (let i = 1; i <= 10800; i++) { h.session.elapsed = i * 1000; h.view.refresh() }
  assert.equal(ui.widgets.length, count)
  assert.equal(ui.widgets.reduce((n, item) => n + item.textWrites, 0) - initialWrites, 10800)
  assert.equal(h.view.refs.elapsed.options.text, '3:00:00')
  assert.equal(h.view.refs.cadence.options.text, '0'); assert.equal(h.view.refs.heart.options.text, '—')
  h.session.state = 'paused'; h.view.home()
  const pausedWrites = h.view.textWrites, pausedBuilds = h.view.homeBuilds
  for (let i = 0; i < 3600; i++) h.view.refresh()
  assert.equal(h.view.textWrites, pausedWrites); assert.equal(h.view.homeBuilds, pausedBuilds)
  h.view.showHistory(); h.view.home()
  assert.equal(h.view.refs.elapsed.options.text, '3:00:00')
  assert.equal(h.view.refs.cadence.options.text, '0')
  assert.equal(ui.snapshot().length, h.view.widgets.length)
  h.view.destroy(); assert.equal(ui.snapshot().length, 0)
})

test('变化值、过期缺失与恢复真实0都更新；相同文本不重复跨原生边界', () => {
  const h = harness(); h.model.linkState = 'ready'
  Object.assign(h.session, { active: true, state: 'running' })
  Object.assign(h.state, { cadence: 78, power: 126, resistance: 3, heart: 92 }); h.view.home()
  const count = h.view.textWrites
  h.view.refresh(); assert.equal(h.view.textWrites, count)
  Object.assign(h.state, { cadence: 0, power: 0 }); h.view.refresh()
  assert.equal(h.view.textWrites, count + 2)
  Object.assign(h.state, { cadence: null, power: null, resistance: null, heart: null }); h.view.refresh()
  assert.equal(h.view.textWrites, count + 7) // four readings and the stale status
  assert.equal(ui.snapshot().filter(item => item.text === '—').length, 4)
  Object.assign(h.state, { cadence: 0, power: 0, resistance: 3 }); h.view.refresh()
  assert.equal(h.view.refs.cadence.options.text, '0'); assert.equal(h.view.refs.heart.options.text, '—')
  assert.equal(h.view.refs.status.options.text, '记录中 · 单车已连接')
  const resumed = h.view.textWrites
  h.view.refresh(); assert.equal(h.view.textWrites, resumed)
  h.view.destroy()
})

test('记录可点击进入详情并回到原分页；确认前不保存，返回键保护活动骑行', () => {
  const h = harness(); h.view.showHistory(1)
  const label = ui.snapshot().find(item => item.type === 'BUTTON').text
  h.tap(label); assert.equal(h.view.screen, 'detail')
  assert.ok(ui.snapshot().some(item => item.text === '心率  — / — bpm'))
  h.tap('返回记录'); assert.equal(h.view.historyPage, 1)
  h.session.active = true; h.session.state = 'running'; h.view.home()
  h.tap('保存'); assert.equal(h.view.screen, 'confirm'); assert.equal(h.called.length, 0)
  h.tap('取消'); assert.equal(h.view.screen, 'home')
  h.tap('保存'); h.tap('保存'); assert.deepEqual(h.called[0], ['save', false])
  h.view.home(); assert.equal(h.view.back(), true); assert.equal(h.view.confirmKind, 'exit')
  h.tap('退出'); assert.deepEqual(h.called[1], ['save', true, true])
  h.view.destroy()
})

test('扫描分页和连接确认；显式选择后才发起连接，取消保留主页', () => {
  const h = harness(); h.model.linkState = 'found'
  h.model.candidates = Array.from({ length: 5 }, (_, i) => ({ key: i, rssi: -50 - i }))
  h.view.scan(); h.tap('下一页'); assert.equal(h.view.scanPage, 1)
  const label = ui.snapshot().find(item => item.type === 'BUTTON' && item.text.startsWith('C1 Lite')).text
  h.tap(label); assert.equal(h.view.screen, 'confirm'); assert.equal(h.called.length, 0)
  h.tap('连接'); assert.equal(h.called[0][1], h.model.candidates[2])
  h.view.destroy()
})

test('连接失败主页直接显示短码，连接诊断可读系统状态并重新扫描', () => {
  const h = harness(); h.view.home()
  h.model.linkState = 'failed'
  h.model.linkFailure = { code: 'P2', label: '单车服务检查失败', stageLabel: '检查单车服务', status: 7, attempt: 4 }
  h.view.refresh()
  assert.ok(ui.snapshot().some(item => item.text === '单车服务检查失败 · P2'))
  assert.ok(ui.snapshot().some(item => item.text === '连接诊断'))
  h.view.connectionIssue()
  assert.ok(ui.snapshot().some(item => item.text === '系统状态：7'))
  h.tap('返回'); assert.equal(h.view.screen, 'home')
  h.view.connectionIssue(); h.tap('重新扫描'); assert.deepEqual(h.called[0], ['scan'])
  h.model.linkFailure = null; h.view.connectionIssue(); assert.equal(h.view.screen, 'home')
  h.view.destroy()
})

test('14个布局状态：可点击区域≥48px，按钮圆屏安全区，互不重叠且留8px间距', () => {
  const layouts = captureStates(); assert.equal(Object.keys(layouts).length, 14)
  for (const [name, widgets] of Object.entries(layouts)) {
    const buttons = widgets.filter(w => w.type === 'BUTTON')
    for (const b of buttons) {
      assert.ok(b.w >= 48 && b.h >= 48, name + ':' + b.text)
      for (const [x, y] of [[b.x, b.y], [b.x + b.w, b.y], [b.x, b.y + b.h], [b.x + b.w, b.y + b.h]]) {
        assert.ok(Math.hypot(x - 233, y - 233) <= 230, name + ': circle ' + b.text)
      }
    }
    for (let i = 0; i < buttons.length; i++) for (let j = i + 1; j < buttons.length; j++) {
      const a = buttons[i], b = buttons[j]
      const gapX = Math.max(a.x - b.x - b.w, b.x - a.x - a.w)
      const gapY = Math.max(a.y - b.y - b.h, b.y - a.y - a.h)
      assert.ok(gapX >= 8 || gapY >= 8, name + ': overlap or gap ' + a.text + '/' + b.text)
    }
  }
})
