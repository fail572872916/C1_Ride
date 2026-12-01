import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import { decode, hexBytes, INITIALIZATION, POLL, isC1Lite, sameUuid, UUID } from '../core/protocol.js'
import { LiveReadings, RideSession, CSV_HEADER, duration } from '../core/ride.js'
import { SummaryReader, isRideFile } from '../core/history.js'

const base = 1796200000000
const values = { cadence: 60, power: 123, resistance: 3, heart: 80 }
function store() {
  const files = new Map()
  return { files, create(now, text) { const path = `c1w-${now}.csv`; assert.ok(!files.has(path)); files.set(path, text); return path },
    append(path, text) { assert.ok(files.has(path)); files.set(path, files.get(path) + text) } }
}
function read(text, chunk = 17) {
  const reader = new SummaryReader()
  for (let i = 0; i < text.length; i += chunk) reader.feed(text.slice(i, i + chunk))
  return reader.result()
}

test('147 脱敏真实帧与 Android 预期字段逐条相符', () => {
  const frames = fs.readFileSync(new URL('../../app/src/test/resources/c1-replay.tsv', import.meta.url), 'utf8').trim().split(/\r?\n/)
  assert.equal(frames.length, 147)
  for (const line of frames) {
    const [hex, cadence, power, resistance] = line.split('\t')
    assert.deepEqual(decode(hexBytes(hex)), { cadence: +cadence, power: +power, resistance: +resistance })
  }
})

test('无效帧和哨兵拒绝；停踩零值与功率大端规则保留', () => {
  const data = hexBytes('025323000e800000007e04490004030000000001')
  assert.deepEqual(decode(data.buffer), { cadence: 0, power: 0, resistance: 3 })
  data[16] = 77; data[17] = 1; data[18] = 2
  assert.equal(decode(data).power, 258)
  for (const index of [14, 16]) { const bad = data.slice(); bad[index] = 255; assert.equal(decode(bad), null) }
  const bad = data.slice(); bad[17] = bad[18] = 255
  assert.equal(decode(bad), null); assert.equal(decode(data.slice(0, 19)), null)
  data[2] = 0x21; assert.equal(decode(data), null)
  assert.equal(decode(null), null)
})

test('初始化和轮询与原 Android 源码匹配，无新增调阻命令', () => {
  const java = fs.readFileSync(new URL('../../app/src/main/java/cn/c1ride/app/core/BikeProtocol.java', import.meta.url), 'utf8')
  const strings = [...java.matchAll(/"([0-9a-f]{8,})"/g)].map(match => match[1])
  assert.deepEqual([...INITIALIZATION, POLL], strings)
  assert.ok(isC1Lite('KEEP_C1_LITE_123')); assert.ok(isC1Lite('KEEP_C1_LITE'))
  assert.equal(isC1Lite('KEEP_C1_PRO'), false); assert.equal(isC1Lite('OTHER_KEEP_C1_LITE'), false)
  assert.ok(sameUuid('FF01', UUID.notify)); assert.ok(sameUuid(UUID.notify.toUpperCase(), UUID.notify))
  assert.equal(sameUuid('FF02', UUID.notify), false)
  assert.throws(() => hexBytes('zz')); assert.throws(() => hexBytes('123'))
})

test('单车5秒、心率12秒严格过期，0不变成缺失', () => {
  const live = new LiveReadings()
  assert.deepEqual(live.snapshot(base), { cadence: null, power: null, resistance: null, heart: null })
  live.updateBike({ cadence: 0, power: 0, resistance: 0 }, base); live.updateHeart(80, base)
  assert.equal(live.snapshot(base + 5000).cadence, 0)
  assert.equal(live.snapshot(base + 5001).power, null)
  assert.equal(live.snapshot(base + 12000).heart, 80)
  assert.equal(live.snapshot(base + 12001).heart, null)
  assert.equal(live.snapshot(base - 1).heart, null)
  live.updateHeart(0, base + 13000); assert.equal(live.snapshot(base + 13000).heart, null)
  live.updateBike(values, base); live.clearBike(); assert.equal(live.snapshot(base).cadence, null)
})

test('暂停排除、停踩仍计时，缺失CSV空，均值包含真实0', () => {
  const disk = store(), ride = new RideSession(disk)
  ride.start(base); const path = ride.path
  ride.sample(base, values)
  ride.sample(base + 1000, { cadence: 0, power: 0, resistance: 3, heart: null })
  ride.pause(base + 2000); ride.sample(base + 11000, values)
  assert.equal(ride.elapsed, 2000)
  ride.resume(base + 12000)
  ride.sample(base + 13000, { cadence: null, power: null, resistance: null, heart: 82 })
  assert.equal(ride.finish(base + 14000), path)
  assert.equal(ride.elapsed, 4000)
  const text = disk.files.get(path), summary = read(text)
  assert.match(text, /,0,0,3,\n/); assert.match(text, /,3000,,,,82\n/)
  assert.equal(summary.elapsed, 4000); assert.equal(summary.status, 'saved'); assert.equal(summary.rows, 3)
  assert.deepEqual(summary.stats.cadence, { mean: 30, max: 60, count: 2 })
  assert.equal(summary.stats.heart.mean, 81)
})

test('中断与未写完的尾行可识别，流式处理不保留样本数组', () => {
  const text = CSV_HEADER + `#start,${base},0\n${base},0,60,123,3,80\n${base + 1000},1000,0,0,3,\n` + `${base + 2000},2000,70,`
  const summary = read(text, 1)
  assert.equal(summary.rows, 2); assert.equal(summary.elapsed, 1000); assert.equal(summary.status, 'interrupted')
  assert.equal(summary.invalid, 1)
  const reader = new SummaryReader(); reader.feed(CSV_HEADER + `#start,${base},0\n`)
  for (let i = 0; i < 10800; i++) reader.feed(`${base + i * 1000},${i * 1000},0,0,3,\n`)
  assert.equal(reader.result().rows, 10800); assert.equal(reader.pending.length, 0)
})

test('保存失败保留会话，写入失败暂停，无法创建时不进入记录', () => {
  const disk = store(), ride = new RideSession(disk)
  ride.start(base); const path = ride.path, append = disk.append
  disk.append = () => { throw new Error('Full') }
  assert.throws(() => ride.sample(base + 1000, values)); assert.equal(ride.state, 'paused')
  assert.throws(() => ride.finish(base + 2000)); assert.equal(ride.path, path); assert.equal(ride.active, true)
  disk.append = append; assert.equal(ride.finish(base + 3000), path)
  assert.equal(read(disk.files.get(path)).elapsed, 1000); assert.equal(ride.active, false)
  assert.throws(() => new RideSession({ create() { throw new Error('Full') } }).start(base))
})

test('不可读/恶意文件名排除，非法行不污染统计，时间格式', () => {
  assert.ok(isRideFile(`c1w-${base}.csv`)); assert.ok(isRideFile(`c1w-${base}-2.csv`))
  for (const path of ['../../data.csv', 'notes.txt', 'c1w-12.csv', `c1w-${base}.csv/..`]) assert.equal(isRideFile(path), false)
  assert.equal(read('broken\n'), null)
  const summary = read(CSV_HEADER + `#start,${base},0\n${base},1000,255,0,3,80\n${base},2000,0,0,0,0\n${base},3000,,,3,\n`)
  assert.equal(summary.invalid, 2); assert.equal(summary.stats.cadence.count, 0)
  assert.equal(duration(0), '00:00'); assert.equal(duration(3661000), '1:01:01')
})
