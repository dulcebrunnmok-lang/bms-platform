import { describe, expect, it } from 'vitest'

import type { ScheduleSlot } from '@/api/strategy'

import {
  executionStatusLabel,
  parseActionValue,
  slotSummary,
  toActionInputs,
  triggerLabel,
  weekdayText,
} from './actions'

describe('strategy actions', () => {
  it('parseActionValue_shouldConvertNumberBooleanAndEmpty', () => {
    expect(parseActionValue('12.5')).toBe(12.5)
    expect(parseActionValue('true')).toBe(true)
    expect(parseActionValue('false')).toBe(false)
    expect(parseActionValue('  ')).toBeNull()
    expect(parseActionValue('abc')).toBeNull()
  })

  it('toActionInputs_shouldDropInvalidPointAndDeduplicate', () => {
    expect(
      toActionInputs([
        { pointId: '9001', value: '1' },
        { pointId: '', value: '2' },
        { pointId: '9001', value: '3' },
        { pointId: '0', value: '4' },
      ]),
    ).toEqual([{ pointId: '9001', value: 3 }])
  })

  it('toActionInputs_shouldKeepSnowflakeIdAsString', () => {
    expect(toActionInputs([{ pointId: '394740909767393281', value: '1' }])).toEqual([
      { pointId: '394740909767393281', value: 1 },
    ])
  })

  it('weekdayText_shouldSummarizeCommonRanges', () => {
    expect(weekdayText([1, 2, 3, 4, 5, 6, 7])).toBe('每天')
    expect(weekdayText([1, 2, 3, 4, 5])).toBe('工作日')
    expect(weekdayText([2, 4])).toBe('周二、周四')
  })

  it('slotSummary_shouldAppendTime', () => {
    const slot: ScheduleSlot = { daysOfWeek: [1, 3], time: '09:00' }
    expect(slotSummary(slot)).toBe('周一、周三 09:00')
  })

  it('executionStatusLabelAndTrigger_shouldMapValues', () => {
    expect(executionStatusLabel('PARTIAL')).toBe('部分成功')
    expect(executionStatusLabel('FAILED')).toBe('失败')
    expect(triggerLabel('SCHEDULE')).toBe('日程')
    expect(triggerLabel('SCENE')).toBe('场景')
  })
})
