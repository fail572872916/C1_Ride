// C1 Lite legacy protocol, ported from the Android app and QZ (GPL-3.0).
// Exact upstream commit and adaptations: ../../THIRD_PARTY_NOTICES.md.
export const UUID = Object.freeze({
  service: '000000ff-0000-1000-8000-00805f9b34fb',
  notify: '0000ff01-0000-1000-8000-00805f9b34fb',
  write: '0000ff02-0000-1000-8000-00805f9b34fb',
  cccd: '00002902-0000-1000-8000-00805f9b34fb',
})

export const INITIALIZATION = Object.freeze([
  '014bf6002e353664613432616464303663393938',
  '0145013531303935313934640036623321c8',
  '014502633866656365353736386366333330',
  '01500334', '0153210000',
  '045322000080', '045322000080', '045322000080', '01532a0000',
])
export const POLL = '0153230000'

export function hexBytes(hex) {
  if (typeof hex !== 'string' || !/^(?:[0-9a-f]{2})*$/i.test(hex)) throw new Error('InvalidHex')
  const bytes = new Uint8Array(hex.length / 2)
  for (let i = 0; i < bytes.length; i++) bytes[i] = parseInt(hex.substr(i * 2, 2), 16)
  return bytes
}

export function decode(packet) {
  if (!packet) return null
  const bytes = packet instanceof Uint8Array ? packet : new Uint8Array(packet)
  if (bytes.length !== 20 || bytes[0] !== 2 || bytes[1] !== 0x53 || bytes[2] !== 0x23) return null
  const cadence = bytes[16], resistance = bytes[14], rawPower = bytes[17] * 256 + bytes[18]
  if (cadence === 255 || resistance === 255 || rawPower === 65535) return null
  return { cadence, power: cadence === 0 ? 0 : rawPower, resistance }
}

export function sameUuid(actual, expected) {
  if (typeof actual !== 'string') return false
  let value = actual.toLowerCase().replace(/[{}-]/g, '')
  if (value.length === 4) value = '0000' + value + '00001000800000805f9b34fb'
  return value === expected.replace(/-/g, '').toLowerCase()
}

export function isC1Lite(name) {
  return typeof name === 'string' && /^KEEP[_ -]C1[_ -]LITE(?:[_ -]|$)/i.test(name)
}
