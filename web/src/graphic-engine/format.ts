/**
 * 实时值到图元显示文本/颜色的格式换算。
 *
 * <p>图元的显示格式来自画面内容里的 {@code element.style}（Schema 允许任意扩展），
 * 一期约定的键：{@code precision}、{@code unit}、{@code enumMap}、{@code stateMap}、
 * {@code colorMap}、{@code thresholds}、{@code range}、{@code visibleMap}、
 * {@code rotationScale}、{@code baseRotation}。
 */

export const EMPTY_VALUE_TEXT = '—'

/** 数值转状态键：整数不带小数点，其余保留原值；用于 colorMap / stateMap 查找。 */
export function stateKey(value: number): string {
  if (Number.isInteger(value)) {
    return String(value)
  }
  return String(Number(value.toFixed(3)))
}

export function formatNumber(value: number, precision: number): string {
  if (!Number.isFinite(value)) {
    return EMPTY_VALUE_TEXT
  }
  return value.toFixed(Math.max(0, Math.min(6, Math.trunc(precision))))
}

function styleRecord(style: Record<string, unknown> | undefined, key: string): Record<string, unknown> | null {
  const raw = style?.[key]
  if (raw == null || typeof raw !== 'object' || Array.isArray(raw)) {
    return null
  }
  return raw as Record<string, unknown>
}

/** 从 style 的对象型映射里按状态键取值（值必须是字符串）。 */
export function lookupMap(
  style: Record<string, unknown> | undefined,
  mapKey: string,
  key: string,
): string | null {
  const map = styleRecord(style, mapKey)
  const found = map?.[key]
  return typeof found === 'string' && found.trim() !== '' ? found : null
}

function precisionOf(style: Record<string, unknown> | undefined, value: number): number {
  const configured = style?.['precision']
  if (typeof configured === 'number' && Number.isFinite(configured)) {
    return configured
  }
  return Number.isInteger(value) ? 0 : 2
}

/** 数值 → 显示文本：先查 enumMap（如 0/1 → 停止/运行），再按精度格式化并补单位。 */
export function formatPointValue(
  value: number | null | undefined,
  style?: Record<string, unknown>,
): string {
  if (value == null || !Number.isFinite(value)) {
    return EMPTY_VALUE_TEXT
  }
  const key = stateKey(value)
  const label = lookupMap(style, 'enumMap', key) ?? lookupMap(style, 'stateMap', key)
  if (label != null) {
    return label
  }
  const text = formatNumber(value, precisionOf(style, value))
  const unit = style?.['unit']
  return typeof unit === 'string' && unit.trim() !== '' ? `${text} ${unit}` : text
}

/** 文本模板里的 {value} 占位符替换；模板为空时返回 null，表示没有静态文本。 */
export function formatTextTemplate(
  template: string | undefined,
  valueText: string,
): string | null {
  if (template == null || template === '') {
    return null
  }
  return template.includes('{value}') ? template.replaceAll('{value}', valueText) : template
}

/** 数值 → 颜色：优先 colorMap，其次 thresholds（按 max 升序匹配，命中第一个）。 */
export function colorForValue(
  value: number | null | undefined,
  style?: Record<string, unknown>,
): string | null {
  if (value == null || !Number.isFinite(value)) {
    return null
  }
  const mapped = lookupMap(style, 'colorMap', stateKey(value))
  if (mapped != null) {
    return mapped
  }
  const thresholds = style?.['thresholds']
  if (!Array.isArray(thresholds)) {
    return null
  }
  const parsed = thresholds
    .map((item) => {
      if (item == null || typeof item !== 'object') {
        return null
      }
      const record = item as Record<string, unknown>
      const max = record['max']
      const color = record['color']
      return typeof max === 'number' && typeof color === 'string' ? { max, color } : null
    })
    .filter((item): item is { max: number; color: string } => item != null)
    .sort((left, right) => left.max - right.max)
  for (const threshold of parsed) {
    if (value <= threshold.max) {
      return threshold.color
    }
  }
  const fallback = style?.['thresholdColor']
  return typeof fallback === 'string' ? fallback : null
}

/** 数值 → 0~1 比例（液位、流速），区间来自 style.range，缺省 0~100。 */
export function ratioForValue(
  value: number | null | undefined,
  style?: Record<string, unknown>,
): number | null {
  if (value == null || !Number.isFinite(value)) {
    return null
  }
  const range = styleRecord(style, 'range')
  const min = typeof range?.['min'] === 'number' ? (range['min'] as number) : 0
  const max = typeof range?.['max'] === 'number' ? (range['max'] as number) : 100
  if (max <= min) {
    return 0
  }
  return Math.min(1, Math.max(0, (value - min) / (max - min)))
}
