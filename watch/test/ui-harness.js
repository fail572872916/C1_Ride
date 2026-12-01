import { registerHooks } from 'node:module'
import { connectionFailure } from '../core/diagnostics.js'
registerHooks({ resolve(specifier, context, next) {
  if (specifier === '@zos/ui') return { url: new URL('./mocks/ui.js', import.meta.url).href, shortCircuit: true }
  return next(specifier, context)
} })
const { RideView } = await import('../ui/view.js')
export const ui = await import('./mocks/ui.js')
export function harness() {
  ui.reset()
  const files = Array.from({ length: 8 }, (_, i) => `c1w-${1796200000000 + i * 3600000}.csv`)
  const state = { cadence: null, power: null, resistance: null, heart: null }
  const session = { active: false, state: 'idle', elapsed: 0, path: null }
  const summary = { started: 1796200000000, elapsed: 1800000, status: 'saved', rows: 1800, stats: {
    cadence: { mean: 0, max: 254 }, power: { mean: 0, max: 65534 }, heart: { mean: null, max: null },
  } }
  const model = { session, linkState: 'idle', linkFailure: null, candidates: [], snapshot: () => ({ ...state }) }
  const called = []
  const actions = Object.fromEntries(['connection', 'scan', 'connect', 'disconnect', 'start', 'togglePause', 'save'].map(key => [key, (...args) => called.push([key, ...args])]))
  actions.list = () => files
  actions.summary = () => summary
  const view = new RideView(model, actions)
  const tap = label => {
    const item = ui.snapshot().find(item => item.type === 'BUTTON' && item.text === label)
    assertButton(item, label); item.click_func()
  }
  return { view, model, state, session, summary, called, tap, files }
}
function assertButton(item, label) { if (!item) throw new Error('ButtonMissing:' + label) }

// Synthetic states used only by PC layout tests and clearly labeled previews.
export function captureStates() {
  const h = harness(), result = {}
  const save = key => { result[key] = ui.snapshot() }
  h.view.home(); save('home-missing')
  h.model.linkState = 'ready'; Object.assign(h.state, { cadence: 78, power: 126, resistance: 3, heart: 92 })
  Object.assign(h.session, { active: true, state: 'running', elapsed: 810000 })
  h.view.home(); save('home-running-synthetic')
  Object.assign(h.state, { cadence: 0, power: 0, resistance: 3, heart: null }); h.view.refresh(); save('home-zero-synthetic')
  Object.assign(h.state, { cadence: 254, power: 65534, resistance: 254, heart: 254 }); h.view.refresh(); save('home-maximum-synthetic')
  h.session.state = 'paused'; h.view.home(); save('home-paused-synthetic')
  h.model.linkState = 'empty'; h.model.candidates = []; h.view.scan(); save('scan-empty')
  h.model.linkState = 'found'; h.model.candidates = Array.from({ length: 5 }, (_, i) => ({ key: i, rssi: -50 - i }))
  h.view.scan(); save('scan-candidates-synthetic')
  h.view.showHistory(1); save('history-synthetic')
  h.view.detail(h.files[3]); save('detail-synthetic')
  h.view.confirm('save'); save('confirm-save-synthetic')
  h.view.confirm('exit'); save('confirm-exit-synthetic')
  h.view.error('记录写入失败，已暂停。请返回后重试保存。'); save('storage-error')
  h.session.active = false; h.model.linkState = 'failed'
  h.model.linkFailure = connectionFailure('prepare_failed', 'preparing', 4, -2147483648)
  h.view.home(); save('home-connection-failed-synthetic')
  h.view.connectionIssue(); save('connection-diagnostic-synthetic')
  h.view.destroy(); return result
}
