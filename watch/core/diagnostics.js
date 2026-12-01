// Only fixed technical categories and bounded numeric status values cross into UI/logs.
const REASONS = Object.freeze({
  connect_rejected: ['C1', '连接请求被拒绝'],
  connection_lost: ['C2', '蓝牙连接中断'],
  connection_timeout: ['C3', '等待蓝牙连接超时'],
  profile_failed: ['P1', '服务请求被拒绝'],
  prepare_failed: ['P2', '单车服务检查失败'],
  prepare_timeout: ['P3', '等待服务检查超时'],
  profile_invalid: ['P4', '服务回调信息不完整'],
  callback_rejected: ['P5', '服务回调注册失败'],
  write_failed: ['W1', '数据写入失败'],
  write_timeout: ['W2', '等待数据写入超时'],
  write_exception: ['W3', '数据写入异常'],
  ble_exception: ['E1', '蓝牙接口异常'],
})
const PHASES = Object.freeze({
  connecting: '连接蓝牙', preparing: '检查单车服务', subscribing: '订阅数据',
  initializing: '初始化单车', ready: '接收数据',
})

export function nativeStatus(value) {
  return Number.isInteger(value) && value >= -2147483648 && value <= 2147483647 ? value : null
}

export function connectionFailure(reason, phase, attempt, status) {
  const known = Object.prototype.hasOwnProperty.call(REASONS, reason) ? reason : 'ble_exception'
  const [code, label] = REASONS[known]
  const stage = Object.prototype.hasOwnProperty.call(PHASES, phase) ? phase : 'connecting'
  return { reason: known, code, label, stage, stageLabel: PHASES[stage],
    attempt: Math.max(1, Math.min(4, Number.isInteger(attempt) ? attempt : 1)), status: nativeStatus(status) }
}

export function failureLog(failure) {
  return `ble_event=${failure.reason} code=${failure.code} stage=${failure.stage} attempt=${failure.attempt}` +
    (failure.status === null ? '' : ` status=${failure.status}`)
}
