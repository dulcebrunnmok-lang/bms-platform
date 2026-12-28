import type { ScheduleAction, ScheduleSlot } from '@/api/strategy'

/** 表单里的动作行（值为原始文本，提交时转换）。 */
export interface ActionDraft {
  pointId: string
  value: string
}

export const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

export const ALL_WEEKDAYS = [1, 2, 3, 4, 5, 6, 7]

/** 目标值文本 → 契约允许的 number / boolean / null。 */
export function parseActionValue(text: string): number | boolean | null {
  const value = text.trim()
  if (value === '') {
    return null
  }
  if (value === 'true') {
    return true
  }
  if (value === 'false') {
    return false
  }
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

/** 动作行 → 请求体动作；未选点位的行忽略，同一点位以最后一行为准。 */
export function toActionInputs(rows: ActionDraft[]): ScheduleAction[] {
  const byPoint = new Map<string, ScheduleAction>()
  for (const row of rows) {
    // 雪花 ID 超出 JS 安全整数范围，必须按字符串校验与传递，避免精度丢失。
    const pointId = row.pointId.trim()
    if (!/^\d+$/.test(pointId) || /^0+$/.test(pointId)) {
      continue
    }
    byPoint.set(pointId, { pointId, value: parseActionValue(row.value) })
  }
  return [...byPoint.values()]
}

/** 时段的星期摘要：每天 / 工作日 / 周二、周四。 */
export function weekdayText(daysOfWeek: number[]): string {
  const days = [...new Set(daysOfWeek)].sort((left, right) => left - right)
  if (days.length === 7) {
    return '每天'
  }
  if (days.length === 5 && days.every((day, index) => day === index + 1)) {
    return '工作日'
  }
  return days.map((day) => WEEKDAY_LABELS[day - 1] ?? `周${day}`).join('、')
}

export function slotSummary(slot: ScheduleSlot): string {
  return `${weekdayText(slot.daysOfWeek)} ${slot.time}`
}

export function actionSummary(actions: ScheduleAction[] | undefined): string {
  return `${actions?.length ?? 0} 个动作`
}

/** 执行状态的中文标签（页面统一展示）。 */
export function executionStatusLabel(status: string): string {
  if (status === 'SUCCEEDED') {
    return '成功'
  }
  if (status === 'PARTIAL') {
    return '部分成功'
  }
  if (status === 'RUNNING') {
    return '执行中'
  }
  return '失败'
}

export function triggerLabel(triggerType: string): string {
  return triggerType === 'SCHEDULE' ? '日程' : '场景'
}
