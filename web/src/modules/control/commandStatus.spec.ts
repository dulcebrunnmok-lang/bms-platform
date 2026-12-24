import { describe, expect, it } from 'vitest'

import {
  describeStatus,
  formatCommandValue,
  levelLabel,
  protocolWarning,
} from './commandStatus'

describe('commandStatus', () => {
  it('describeStatus_whenTimeout_shouldSayResultUnknownNotFailed', () => {
    const display = describeStatus('TIMEOUT')

    expect(display.label).toBe('执行结果未知')
    expect(display.tone).toBe('warning')
    expect(display.hint).toContain('执行结果未知，请检查现场状态')
    expect(display.hint).not.toContain('执行失败')
  })

  it('describeStatus_whenSuccessOrFailed_shouldUseDistinctLabels', () => {
    expect(describeStatus('SUCCESS').label).toBe('执行成功')
    expect(describeStatus('FAILED').label).toBe('执行失败')
    expect(describeStatus('REJECTED').tone).toBe('danger')
    expect(describeStatus(null).label).toBe('未知状态')
  })

  it('levelLabel_whenL3_shouldExplainManualOperationAndReason', () => {
    expect(levelLabel('L3')).toContain('仅人工操作')
    expect(levelLabel('L3')).toContain('必须填写原因')
    expect(levelLabel('L1')).toContain('无需二次确认')
  })

  it('protocolWarning_whenModbus_shouldExplainNoPriorityProtection', () => {
    expect(protocolWarning('MODBUS_TCP')).toContain('无优先级保护')
    expect(protocolWarning('MODBUS_RTU')).toContain('无优先级保护')
    expect(protocolWarning('BACNET_IP')).toBeNull()
    expect(protocolWarning(null)).toBeNull()
  })

  it('formatCommandValue_whenDigital_shouldShowOpenClose', () => {
    expect(formatCommandValue(true)).toBe('开')
    expect(formatCommandValue(false)).toBe('关')
    expect(formatCommandValue(22.5, 'degC')).toBe('22.5 degC')
    expect(formatCommandValue(null, 'degC')).toBe('—')
  })
})
