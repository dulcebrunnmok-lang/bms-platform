/** 平台允许使用的 BACnet 优先级下界（1~7 为生命安全与原系统保留，网关硬编码拒绝）。 */
export const PLATFORM_PRIORITY_MIN = 8

/** 平台允许使用的 BACnet 优先级上界（16 为原系统默认值，平台不使用）。 */
export const PLATFORM_PRIORITY_MAX = 15

/** 推荐优先级：人工 < 日程 < 规则，保证高优先级的来源覆盖低优先级来源。 */
export const RECOMMENDED_PRIORITIES = {
  ui: 8,
  schedule: 12,
  rule: 14,
} as const

export interface PriorityValidation {
  /** 阻断保存的错误。 */
  errors: string[]
  /** 不阻断保存、但需要提示运营人员的风险。 */
  warnings: string[]
}

const LABELS: { key: keyof PrioritySource; label: string }[] = [
  { key: 'ui', label: '手动控制' },
  { key: 'schedule', label: '日程' },
  { key: 'rule', label: '规则' },
]

interface PrioritySource {
  ui: number
  schedule: number
  rule: number
}

/**
 * 校验项目 BACnet 优先级（control-safety.md 6.1）。
 *
 * <p>平台永远不允许使用 1~7 与 16；同一来源合用同一优先级会导致互相覆盖，属于错误；
 * 手动 / 日程 / 规则未能保持由高到低时给出风险提示，允许按现场情况调整。
 */
export function validatePriorities(settings: PrioritySource): PriorityValidation {
  const errors: string[] = []
  const warnings: string[] = []
  const values: Record<keyof PrioritySource, number> = {
    ui: settings.ui,
    schedule: settings.schedule,
    rule: settings.rule,
  }

  for (const { key, label } of LABELS) {
    const value = values[key]
    if (!Number.isInteger(value) || value < PLATFORM_PRIORITY_MIN || value > PLATFORM_PRIORITY_MAX) {
      errors.push(
        `${label}优先级必须为 ${PLATFORM_PRIORITY_MIN}~${PLATFORM_PRIORITY_MAX} 的整数，1~7 与 16 由现场系统保留`,
      )
    }
  }

  if (errors.length === 0) {
    const used = new Map<number, string>()
    for (const { key, label } of LABELS) {
      const duplicate = used.get(values[key])
      if (duplicate != null) {
        errors.push(`${duplicate}与${label}使用了相同的优先级 ${values[key]}，会互相覆盖`)
      } else {
        used.set(values[key], label)
      }
    }
  }

  if (errors.length === 0) {
    if (values.ui > values.schedule) {
      warnings.push('手动控制优先级低于日程：人工操作可能被日程覆盖')
    }
    if (values.schedule > values.rule) {
      warnings.push('日程优先级低于联动规则：日程下发可能被规则覆盖')
    }
  }

  return { errors, warnings }
}

/** 判断当前设置是否已是推荐值。 */
export function isRecommendedPriority(settings: PrioritySource): boolean {
  return (
    settings.ui === RECOMMENDED_PRIORITIES.ui &&
    settings.schedule === RECOMMENDED_PRIORITIES.schedule &&
    settings.rule === RECOMMENDED_PRIORITIES.rule
  )
}
