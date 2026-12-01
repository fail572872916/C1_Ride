import { isRideFile, SummaryReader } from './history.js'

const DIRECTORY = 'rides'
const ascii = text => {
  const bytes = new Uint8Array(text.length)
  for (let i = 0; i < text.length; i++) bytes[i] = text.charCodeAt(i)
  return bytes.buffer
}

// Zepp API_LEVEL 2+ uses nested options for all read/write offsets.
export function createRideStore(fs) {
  const resolve = name => {
    if (!isRideFile(name)) throw new Error('InvalidRide')
    return DIRECTORY + '/' + name
  }
  const directory = () => {
    if (!fs.statSync({ path: DIRECTORY }) && fs.mkdirSync({ path: DIRECTORY }) !== 0) throw new Error('DirectoryFailed')
  }
  const withFile = (path, flag, action) => {
    const fd = fs.openSync({ path, flag })
    if (!Number.isInteger(fd) || fd < 0) throw new Error('OpenFailed')
    try { return action(fd) } finally {
      if (fs.closeSync({ fd }) !== 0) throw new Error('CloseFailed')
    }
  }
  const writeAll = (fd, text) => {
    const buffer = ascii(text)
    let offset = 0
    while (offset < buffer.byteLength) {
      const count = fs.writeSync({ fd, buffer, options: { offset, length: buffer.byteLength - offset, position: null } })
      if (!(count > 0) || count > buffer.byteLength - offset) throw new Error('WriteFailed')
      offset += count
    }
  }
  return {
    create(now, content) {
      directory()
      for (let n = 0; n < 100; n++) {
        const name = `c1w-${Math.floor(now)}${n ? '-' + n : ''}.csv`, path = resolve(name)
        if (fs.statSync({ path })) continue
        withFile(path, fs.O_WRONLY | fs.O_CREAT | fs.O_EXCL, fd => writeAll(fd, content))
        return name
      }
      throw new Error('NameCollision')
    },
    append(name, text) {
      withFile(resolve(name), fs.O_WRONLY | fs.O_APPEND, fd => writeAll(fd, text))
    },
    list() {
      directory()
      const names = fs.readdirSync({ path: DIRECTORY })
      if (!Array.isArray(names)) throw new Error('DirectoryReadFailed')
      return names.filter(isRideFile).sort().reverse()
    },
    summary(name) {
      const reader = new SummaryReader()
      withFile(resolve(name), fs.O_RDONLY, fd => {
        const buffer = new ArrayBuffer(2048)
        let position = 0
        while (true) {
          const count = fs.readSync({ fd, buffer, options: { offset: 0, length: buffer.byteLength, position } })
          if (count === 0) break
          if (!(count > 0) || count > buffer.byteLength) throw new Error('ReadFailed')
          const bytes = new Uint8Array(buffer)
          let chunk = ''
          for (let i = 0; i < count; i++) chunk += String.fromCharCode(bytes[i])
          reader.feed(chunk); position += count
        }
      })
      return reader.result()
    },
  }
}
