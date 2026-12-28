import { describe, expect, it } from 'vitest'

import {
  PLATFORM_PRIORITY_MAX,
  PLATFORM_PRIORITY_MIN,
  RECOMMENDED_PRIORITIES,
  isRecommendedPriority,
  validatePriorities,
} from './priority'

describe('validatePriorities', () => {
  it('推荐值（8/12/14）没有错误与提示', () => {
    const result = validatePriorities(RECOMMENDED_PRIORITIES)
    expect(result.errors).toEqual([])
    expect(result.warnings).toEqual([])
  })

  it('拒绝 1~7 与 16 等平台禁用区间', () => {
    expect(validatePriorities({ ui: 7, schedule: 12, rule: 14 }).errors[0]).toContain('8~15')
    expect(validatePriorities({ ui: 8, schedule: 12, rule: 16 }).errors[0]).toContain('8~15')
    expect(validatePriorities({ ui: 0, schedule: 12, rule: 14 }).errors).not.toEqual([])
  })

  it('拒绝非整数优先级', () => {
    const result = validatePriorities({ ui: 8.5, schedule: 12, rule: 14 })
    expect(result.errors).toHaveLength(1)
    expect(result.errors[0]).toContain('整数')
  })

  it('同一优先级被多个来源使用时阻止保存', () => {
    const result = validatePriorities({ ui: 8, schedule: 8, rule: 14 })
    expect(result.errors[0]).toContain('互相覆盖')
  })

  it('手动低于日程、日程低于规则时给出提示但不阻断', () => {
    const result = validatePriorities({ ui: 14, schedule: 12, rule: 10 })
    expect(result.errors).toEqual([])
    expect(result.warnings).toHaveLength(2)
  })

  it('允许区间内的非推荐值', () => {
    const result = validatePriorities({ ui: 9, schedule: 11, rule: 15 })
    expect(result.errors).toEqual([])
    expect(result.warnings).toEqual([])
  })

  it('常量区间与推荐值自洽', () => {
    expect(PLATFORM_PRIORITY_MIN).toBe(8)
    expect(PLATFORM_PRIORITY_MAX).toBe(15)
    expect(isRecommendedPriority(RECOMMENDED_PRIORITIES)).toBe(true)
    expect(isRecommendedPriority({ ui: 9, schedule: 12, rule: 14 })).toBe(false)
  })
})
