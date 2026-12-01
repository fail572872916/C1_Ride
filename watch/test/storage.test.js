import test from 'node:test'
import assert from 'node:assert/strict'
import { createRideStore } from '../core/files.js'
import { RideSession } from '../core/ride.js'

const base = 1796200000000
// Contract mock deliberately accepts only the documented nested options, small partial IO,
// fd=0, and undefined for missing paths. It does not stand in for real Zepp filesystem QA.
function disk() {
  const files = new Map(), handles = new Map(), directories = new Set()
  let next = 0
  const fs = {
    O_RDONLY: 1, O_WRONLY: 2, O_CREAT: 4, O_EXCL: 8, O_APPEND: 16,
    files, handles, maxWrite: 7, maxRead: 11, failWrite: false,
    statSync({ path }) { return files.has(path) ? { size: files.get(path).length } : directories.has(path) ? { size: 0 } : undefined },
    mkdirSync({ path }) { directories.add(path); return 0 },
    readdirSync({ path }) { return directories.has(path) ? [...files.keys()].filter(p => p.startsWith(path + '/')).map(p => p.slice(path.length + 1)) : undefined },
    openSync({ path, flag }) {
      if (flag & fs.O_CREAT) {
        if (files.has(path) && flag & fs.O_EXCL) return -1
        if (!files.has(path)) files.set(path, '')
      }
      if (!files.has(path)) return -1
      const id = next++; handles.set(id, { path, position: flag & fs.O_APPEND ? files.get(path).length : 0 }); return id
    },
    closeSync({ fd }) { assert.ok(handles.has(fd)); handles.delete(fd); return 0 },
    writeSync({ fd, buffer, options, ...unknown }) {
      assert.deepEqual(unknown, {}); assert.ok(options); assert.equal(options.position, null)
      if (fs.failWrite) return 0
      const handle = handles.get(fd), count = Math.min(options.length, fs.maxWrite)
      const text = Buffer.from(buffer).subarray(options.offset, options.offset + count).toString('ascii')
      const before = files.get(handle.path)
      files.set(handle.path, before.slice(0, handle.position) + text + before.slice(handle.position + count))
      handle.position += count; return count
    },
    readSync({ fd, buffer, options, ...unknown }) {
      assert.deepEqual(unknown, {}); assert.ok(options)
      const text = files.get(handles.get(fd).path), count = Math.min(text.length - options.position, options.length, fs.maxRead)
      new Uint8Array(buffer).set(Buffer.from(text.slice(options.position, options.position + count)), options.offset)
      return count
    },
  }
  return fs
}

test('原生存储适配：嵌套offset、partial读写、fd0、空列表、重名不覆盖和流式详情', () => {
  const fs = disk(), store = createRideStore(fs), ride = new RideSession(store)
  assert.deepEqual(store.list(), [])
  ride.start(base); const first = ride.path
  ride.sample(base, { cadence: 0, power: 0, resistance: 3, heart: null }); ride.finish(base + 1000)
  const original = fs.files.get('rides/' + first)
  const second = store.create(base, 'second\n')
  assert.notEqual(first, second); assert.equal(fs.files.get('rides/' + first), original)
  assert.deepEqual(store.list(), [first, second].sort().reverse())
  const summary = store.summary(first)
  assert.equal(summary.elapsed, 1000); assert.equal(summary.status, 'saved'); assert.equal(summary.stats.cadence.mean, 0)
  assert.equal(summary.stats.heart.mean, null); assert.equal(fs.handles.size, 0)
  assert.throws(() => store.append('../private.csv', 'x')); assert.throws(() => store.summary('missing.csv'))
})

test('创建失败不覆盖文件，追加失败关闭句柄且保留骑行会话', () => {
  const fs = disk(), store = createRideStore(fs), ride = new RideSession(store)
  fs.openSync = () => -1
  assert.throws(() => ride.start(base)); assert.equal(ride.active, false)
  const fs2 = disk(), store2 = createRideStore(fs2), ride2 = new RideSession(store2)
  ride2.start(base); const path = ride2.path
  fs2.failWrite = true
  assert.throws(() => ride2.finish(base + 1000)); assert.equal(ride2.path, path); assert.equal(ride2.state, 'paused')
  assert.equal(fs2.handles.size, 0)
  fs2.failWrite = false; ride2.finish(base + 5000)
  assert.equal(store2.summary(path).status, 'saved'); assert.equal(store2.summary(path).elapsed, 1000)
})

test('半条样本写入失败后另起行保存，不吞掉结束标记；旧样本保持原样', () => {
  const fs = disk(), store = createRideStore(fs), ride = new RideSession(store)
  const values = { cadence: 60, power: 100, resistance: 3, heart: 80 }
  ride.start(base); const path = ride.path
  ride.sample(base, values); const original = fs.files.get('rides/' + path)
  const write = fs.writeSync; let calls = 0
  fs.writeSync = options => ++calls === 2 ? 0 : write(options)
  assert.throws(() => ride.sample(base + 1000, values)); assert.equal(ride.state, 'paused')
  fs.writeSync = write; ride.finish(base + 2000)
  assert.ok(fs.files.get('rides/' + path).startsWith(original))
  const result = store.summary(path)
  assert.equal(result.status, 'saved'); assert.equal(result.rows, 1); assert.equal(result.invalid, 1)
  assert.equal(result.elapsed, 1000)
})
