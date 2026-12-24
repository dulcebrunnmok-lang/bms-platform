import type { ControlCommandStatus } from '@/api/control'

export type StatusTone = 'info' | 'success' | 'warning' | 'danger'

export interface StatusDisplay {
  label: string
  tone: StatusTone
  /** 必须展示给用户的补充说明（例如 TIMEOUT 的执行结果未知提示）。 */
  hint?: string
}

/**
 * 指令状态展示（control-safety.md 第 5 节）。
 *
 * <p>TIMEOUT 必须提示“执行结果未知，请检查现场状态”，不能提示“执行失败”。
 */
export function describeStatus(status: ControlCommandStatus | string | null | undefined): StatusDisplay {
  switch (status) {
    case 'PENDING':
      return { label: '待下发', tone: 'info' }
    case 'REJECTED':
      return { label: '已拒绝', tone: 'danger' }
    case 'SENT':
      return { label: '已下发', tone: 'info', hint: '等待网关回执' }
    case 'SUCCESS':
      return { label: '执行成功', tone: 'success' }
    case 'FAILED':
      return { label: '执行失败', tone: 'danger' }
    case 'TIMEOUT':
      return {
        label: '执行结果未知',
        tone: 'warning',
        hint: '执行结果未知，请检查现场状态。TIMEOUT 不代表没有执行。',
      }
    default:
      return { label: '未知状态', tone: 'info' }
  }
}

/** 控制级别说明（control-safety.md 第 2 节）。 */
export function levelLabel(level: string | null | undefined): string {
  switch (level) {
    case 'L1':
      return 'L1 低（无需二次确认）'
    case 'L2':
      return 'L2 中（需要二次确认）'
    case 'L3':
      return 'L3 高（仅人工操作，必须填写原因）'
    default:
      return '级别未知（按最严格处理）'
  }
}

/**
 * 写协议提示：Modbus 没有优先级机制，写入会直接覆盖原值（control-safety.md 6.2）。
 *
 * @returns 需要展示的警告文案；不需要提示时返回 null
 */
export function protocolWarning(protocol: string | null | undefined): string | null {
  if (protocol == null) {
    return null
  }
  if (protocol === 'MODBUS_TCP' || protocol === 'MODBUS_RTU') {
    return '该协议无优先级保护，请确认现场无其他系统写入该寄存器。'
  }
  return null
}

/** 统一的展示值格式：开关量显示开/关，数值带单位。 */
export function formatCommandValue(value: number | boolean | null | undefined, unit?: string | null): string {
  if (value == null) {
    return '—'
  }
  if (typeof value === 'boolean') {
    return value ? '开' : '关'
  }
  return unit == null || unit === '' ? String(value) : `${value} ${unit}`
}
