import test from 'node:test'
import assert from 'node:assert/strict'
import { ForegroundTicker, RuntimeStats } from '../core/runtime.js'
import { RideSession, LiveReadings } from '../core/ride.js'
import { SummaryReader } from '../core/history.js'

function clock() {
  let time = 1796200000000, id = 0
  const jobs = new Map()
  return {
    now: () => time,
    setTimeout(task, delay) { const next = id++; jobs.set(next, { task, at: time + delay }); return next },
    clearTimeout(next) { jobs.delete(next) },
    consume(ms) { time += ms },
    fire(late = 0) {
      assert.equal(jobs.size, 1)
      const [next, job] = jobs.entries().next().value
      time = Math.max(time, job.at) + late; jobs.delete(next); job.task()
    },
    get size() { return jobs.size },
  }
}

test('慢任务后只排一个延迟任务，不追赶补帧；重复启动和销毁不遗留计时器', () => {
  const time = clock(), calls = []
  const ticker = new ForegroundTicker(time, lag => { calls.push([time.now(), lag]); time.consume(3400) })
  const start = time.now(); ticker.start(); ticker.start()
  time.fire(250)
  assert.deepEqual(calls, [[start + 1250, 250]]); assert.equal(time.size, 1)
  time.fire()
  assert.deepEqual(calls[1], [start + 5650, 0]); assert.equal(time.size, 1)
  ticker.stop(); ticker.stop(); assert.equal(time.size, 0)
  ticker.start(); time.fire(); assert.equal(calls.length, 3)
  ticker.stop(); assert.equal(time.size, 0)
})

test('回调中停止和异常后的下一轮都不会累积计时器', () => {
  const time = clock()
  const ticker = new ForegroundTicker(time, () => ticker.stop())
  ticker.start(); time.fire(); assert.equal(time.size, 0)
  const failing = new ForegroundTicker(time, () => { throw new Error('TestFailure') })
  failing.start(); assert.throws(() => time.fire(), /TestFailure/); assert.equal(time.size, 1)
  failing.stop(); assert.equal(time.size, 0)
})

test('调度延迟和慢写入使用真实时间，暂停排除，过期留空且不补虚构样本', () => {
  const time = clock(), live = new LiveReadings(), reader = new SummaryReader()
  let rows = 0, slow = false
  const ride = new RideSession({
    create(now, content) { reader.feed(content); return 'test-only' },
    append(path, text) { reader.feed(text); if (!text.startsWith('#')) rows++; if (slow) time.consume(3200) },
  })
  const start = time.now(); ride.start(start)
  live.updateBike({ cadence: 0, power: 0, resistance: 3 }, start); live.updateHeart(80, start)
  const ticker = new ForegroundTicker(time, () => ride.sample(time.now(), live.snapshot(time.now())))
  ticker.start(); time.fire(); assert.equal(rows, 1)
  slow = true; time.fire(6000); slow = false
  assert.equal(rows, 2) // delayed sample only, no synthetic catch-up rows
  assert.equal(time.size, 1)
  ride.pause(time.now()); const pausedAt = time.now()
  time.fire(); time.fire(1500); assert.equal(rows, 2)
  ride.resume(time.now()); const pausedFor = time.now() - pausedAt
  live.updateBike({ cadence: 0, power: 0, resistance: 3 }, time.now())
  time.fire(); assert.equal(rows, 3)
  ride.finish(time.now()); ticker.stop()
  const result = reader.result()
  assert.equal(result.elapsed, time.now() - start - pausedFor)
  assert.equal(result.rows, 3); assert.equal(result.stats.cadence.count, 2)
  assert.equal(result.stats.cadence.mean, 0); assert.equal(result.stats.power.mean, 0)
  assert.equal(result.stats.heart.count, 2); assert.equal(time.size, 0)
})

test('分钟运行诊断只保留固定大小计数，汇总最大耗时并重置，不含读数或身份', () => {
  const stats = new RuntimeStats(0), keys = Object.keys(stats)
  const sample = { textWrites: 1, homeBuilds: 0, sampleMs: 3.9, uiMs: 2.2, lagMs: 0, bleQueue: 0, bleTimers: 1 }
  for (let i = 1; i < 60; i++) assert.equal(stats.observe({ ...sample, now: i * 1000 }), null)
  const line = stats.observe({ ...sample, now: 60000, sampleMs: 45, uiMs: 80, lagMs: 300, homeBuilds: 1 })
  assert.equal(line, 'runtime windowMs=60000 ticks=60 textWrites=60 homeBuilds=1 sampleMaxMs=45 uiMaxMs=80 lagMaxMs=300 bleQueueMax=0 bleTimersMax=1')
  assert.equal(stats.ticks, 0)
  for (let i = 61; i <= 14400; i++) stats.observe({ ...sample, now: i * 1000 })
  assert.deepEqual(Object.keys(stats), keys)
  assert.ok(Object.values(stats).every(value => typeof value === 'number'))
  assert.equal(stats.observe({ ...sample, now: -1 }), null); assert.equal(stats.since, -1)
})
