import { HeartRate } from '@zos/sensor'
import { setPageBrightTime, resetPageBrightTime, pauseDropWristScreenOff, resetDropWristScreenOff } from '@zos/display'
import { onGesture, offGesture, onKey, offKey, GESTURE_RIGHT, KEY_BACK, KEY_EVENT_CLICK, showToast } from '@zos/interaction'
import { exit } from '@zos/router'
import { LiveReadings, RideSession } from '../core/ride.js'
import { createBikeLink } from '../platform/ble.js'
import { rideStore } from '../platform/store.js'
import { RideView } from '../ui/view.js'
import { failureLog } from '../core/diagnostics.js'
import { ForegroundTicker, RuntimeStats } from '../core/runtime.js'

const log = event => console.log('[C1Watch] ' + event)

Page({
  onInit() {
    this.closed = false; this.live = new LiveReadings(); this.session = new RideSession(rideStore)
    this.candidates = []; this.linkState = 'idle'; this.heartEnabled = false; this.heartSensor = null
    this.link = createBikeLink({
      state: state => {
        if (this.closed) return
        this.linkState = state; log('ble_state=' + state)
        if (this.view) {
          if (this.view.screen === 'scan') this.view.scan()
          else this.view.refresh()
        }
      },
      devices: candidates => {
        if (this.closed) return
        this.candidates = candidates
        if (this.view && this.view.screen === 'scan') this.view.scan()
      },
      bike: reading => {
        if (this.closed) return
        if (reading) this.live.updateBike(reading, Date.now())
        else this.live.clearBike()
      },
      event: (event, failure) => log(failure ? failureLog(failure) : 'ble_event=' + event),
    })
  },
  build() {
    const page = this
    const model = {
      session: this.session,
      get linkState() { return page.linkState },
      get linkFailure() { return page.link.failure },
      get candidates() { return page.candidates },
      snapshot: () => this.live.snapshot(Date.now()),
    }
    this.view = new RideView(model, {
      connection: () => {
        if (this.linkState === 'failed' && this.link.failure) this.view.connectionIssue()
        else if (['idle', 'found', 'empty', 'failed', 'scan_failed'].includes(this.linkState)) this.scan()
        else if (this.linkState === 'scanning') this.view.scan()
        else this.view.confirm('disconnect')
      },
      scan: () => this.scan(),
      connect: candidate => { this.link.connect(candidate); this.view.home() },
      disconnect: () => { this.link.stop(); this.view.home() },
      start: () => this.startRide(),
      togglePause: () => this.togglePause(),
      save: (interrupted, leave) => this.saveRide(interrupted, leave),
      list: () => rideStore.list(), summary: path => rideStore.summary(path),
    })
    this.view.home(); this.setHeart(true)
    setPageBrightTime({ brightTime: 60000 })
    this.runtime = new RuntimeStats(Date.now())
    this.ticker = new ForegroundTicker({ now: () => Date.now(), setTimeout, clearTimeout }, lag => this.tick(lag))
    this.ticker.start()
    onGesture({ callback: event => event === GESTURE_RIGHT ? this.view.back() : false })
    onKey({ callback: (key, event) => key === KEY_BACK && event === KEY_EVENT_CLICK ? this.view.back() : false })
  },
  scan() {
    this.view.scan(true)
    if (!this.session.active) setPageBrightTime({ brightTime: 60000 })
    this.link.scan()
  },
  setHeart(enabled) {
    try {
      if (this.heartSensor && this.heartCallback) this.heartSensor.offCurrentChange(this.heartCallback)
      this.heartEnabled = false; this.live.clearHeart()
      if (enabled) {
        this.heartSensor = this.heartSensor || new HeartRate()
        this.heartCallback = () => {
          if (!this.closed && this.heartEnabled) this.live.updateHeart(this.heartSensor.getCurrent(), Date.now())
        }
        this.heartEnabled = true
        this.heartSensor.onCurrentChange(this.heartCallback)
      }
      log('heart_measurement=' + this.heartEnabled)
    } catch (_) {
      this.heartEnabled = false; this.live.clearHeart(); log('heart_unavailable')
    }
  },
  keepRecordingVisible() {
    // OS 3.5 foreground edition: no claim of background or screen-off recording.
    setPageBrightTime({ brightTime: 2147483000 })
    pauseDropWristScreenOff({ duration: 0 })
  },
  startRide() {
    if (this.live.snapshot(Date.now()).cadence === null) {
      showToast({ content: '请先连接并收到有效单车数据' }); return
    }
    try {
      this.session.start(Date.now()); this.keepRecordingVisible(); this.tick()
      log('ride_started'); this.view.home()
    } catch (_) { log('ride_start_failed'); this.view.error('无法开始记录，请检查本机存储。') }
  },
  togglePause() {
    try {
      if (this.session.state === 'running') { this.session.pause(Date.now()); log('ride_paused') }
      else { this.session.resume(Date.now()); log('ride_resumed') }
      this.view.home()
    } catch (_) { log('ride_pause_resume_failed'); this.view.error('存储失败，已暂停。请返回后重试保存。') }
  },
  tick(lagMs = 0) {
    if (this.closed) return
    const started = Date.now(), snapshot = this.live.snapshot(started)
    const writes = this.view.textWrites, builds = this.view.homeBuilds
    let failed = false
    try { this.session.sample(started, snapshot) }
    catch (_) { failed = true; log('ride_append_failed') }
    const sampled = Date.now()
    if (failed) this.view.error('记录写入失败，已暂停。请返回后重试保存。')
    else this.view.refresh(snapshot)
    const finished = Date.now()
    const report = this.runtime.observe({ now: finished, lagMs, sampleMs: sampled - started,
      uiMs: finished - sampled, textWrites: this.view.textWrites - writes, homeBuilds: this.view.homeBuilds - builds,
      bleQueue: this.link.queue.length, bleTimers: this.link.timers.length })
    if (report) log(report)
  },
  saveRide(interrupted, leave = false) {
    try {
      const path = this.session.finish(Date.now(), interrupted)
      log(interrupted ? 'ride_interrupted_saved' : 'ride_saved')
      resetDropWristScreenOff(); resetPageBrightTime()
      setPageBrightTime({ brightTime: 60000 })
      if (leave) exit()
      else if (path) this.view.detail(path)
      else this.view.home()
    } catch (_) { log('ride_save_failed'); this.view.error('保存失败，记录已保留。请返回后重试保存。') }
  },
  onDestroy() {
    this.closed = true
    if (this.ticker) this.ticker.stop()
    if (this.session.active) {
      try { this.session.finish(Date.now(), true); log('ride_interrupted_saved') }
      catch (_) { log('ride_interrupt_save_failed') }
    }
    this.setHeart(false); this.link.stop()
    offGesture(); offKey(); resetDropWristScreenOff(); resetPageBrightTime()
    if (this.view) this.view.destroy()
    log('page_destroyed')
  },
})
