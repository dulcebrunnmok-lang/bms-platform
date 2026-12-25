import { decodeQuality } from '@/modules/monitor/quality'

import {
  EMPTY_VALUE_TEXT,
  colorForValue,
  formatPointValue,
  formatTextTemplate,
  lookupMap,
  ratioForValue,
  stateKey,
} from './format'
import type { BoundElement } from './resolve'

/** 渲染一个图元所需的全部动态状态。 */
export interface ElementState {
  /** 显示文本（value / state 绑定或静态 text）。 */
  text: string | null
  /** 覆盖填充色（color / state 绑定）。 */
  color: string | null
  visible: boolean
  /** 旋转角（rotation 绑定，单位度）。 */
  rotation: number | null
  /** 液位比例 0~1（level 绑定）。 */
  level: number | null
  /** 流向动画周期（秒）；null 表示静止（flow 绑定）。 */
  flowDuration: number | null
  /** 任一绑定无值、质量异常或通讯中断：图元置灰并显示 —。 */
  stale: boolean
  /** 质量提示（用于 tooltip）。 */
  qualityLabel: string | null
}

export interface LivePointValue {
  value: number | null
  quality: number
}

export const EMPTY_ELEMENT_STATE: ElementState = {
  text: null,
  color: null,
  visible: true,
  rotation: null,
  level: null,
  flowDuration: null,
  stale: false,
  qualityLabel: null,
}

function styleNumber(style: Record<string, unknown> | undefined, key: string): number | null {
  const raw = style?.[key]
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : null
}

function visibleForValue(
  value: number | null | undefined,
  style: Record<string, unknown> | undefined,
): boolean {
  if (value == null) {
    return true
  }
  const mapped = lookupMap(style, 'visibleMap', stateKey(value))
  if (mapped === 'true') {
    return true
  }
  if (mapped === 'false') {
    return false
  }
  return value !== 0
}

/**
 * 计算图元的动态状态。
 *
 * <p>绑定语义（画面内容 Schema 的 property）：
 * value → 文本；state → 文本 + 颜色（stateMap/colorMap）；color → 颜色；
 * visible → 显隐；rotation → 旋转角（baseRotation + value × rotationScale）；
 * level → 液位比例（style.range，缺省 0~100）；flow → 流向动画速度。
 */
export function elementState(
  bound: BoundElement,
  values: Record<string, LivePointValue | undefined>,
  communicationLost: boolean,
): ElementState {
  const style = bound.element.style
  const hasBinding = bound.pointIds.length > 0

  let text = bound.element.text ?? null
  let color: string | null = null
  let visible = true
  let rotation = typeof bound.element.rotation === 'number' ? bound.element.rotation : null
  let level: number | null = null
  let flowDuration: number | null = null
  let quality = 0
  let stale = false

  const valueBinding = bound.bindings.value
  const valueLive = valueBinding == null ? null : (values[valueBinding.pointId] ?? null)
  const valueText =
    valueBinding == null ? null : formatPointValue(valueLive?.value ?? null, style)
  if (valueBinding != null) {
    const templateText = valueText == null ? null : formatTextTemplate(bound.element.text, valueText)
    text = templateText ?? valueText
    if (valueLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, valueLive.quality)
    }
  }

  const stateBinding = bound.bindings.state
  const stateValue =
    stateBinding == null ? null : (values[stateBinding.pointId]?.value ?? null)
  if (stateBinding != null) {
    const stateLive = values[stateBinding.pointId]
    if (stateLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, stateLive.quality)
    }
    if (stateValue != null) {
      const key = stateKey(stateValue)
      const label = lookupMap(style, 'stateMap', key) ?? lookupMap(style, 'enumMap', key)
      if (label != null) {
        text = label
      }
      color = color ?? lookupMap(style, 'colorMap', key)
    }
  }

  const colorBinding = bound.bindings.color
  if (colorBinding != null) {
    const colorLive = values[colorBinding.pointId]
    if (colorLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, colorLive.quality)
      color = colorForValue(colorLive.value, style) ?? color
    }
  }

  const visibleBinding = bound.bindings.visible
  if (visibleBinding != null) {
    const visibleLive = values[visibleBinding.pointId]
    if (visibleLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, visibleLive.quality)
      visible = visibleForValue(visibleLive.value, style)
    }
  }

  const rotationBinding = bound.bindings.rotation
  if (rotationBinding != null) {
    const rotationLive = values[rotationBinding.pointId]
    if (rotationLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, rotationLive.quality)
    }
    const base = styleNumber(style, 'baseRotation') ?? rotation ?? 0
    const scale = styleNumber(style, 'rotationScale') ?? 1
    rotation = rotationLive?.value == null ? base : base + rotationLive.value * scale
  }

  const levelBinding = bound.bindings.level
  if (levelBinding != null) {
    const levelLive = values[levelBinding.pointId]
    if (levelLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, levelLive.quality)
    }
    level = ratioForValue(levelLive?.value ?? null, style) ?? 0
  }

  const flowBinding = bound.bindings.flow
  if (flowBinding != null) {
    const flowLive = values[flowBinding.pointId]
    if (flowLive == null) {
      stale = true
    } else {
      quality = Math.max(quality, flowLive.quality)
    }
    const ratio = ratioForValue(flowLive?.value ?? null, style)
    if (ratio != null && ratio > 0) {
      flowDuration = Math.min(2, Math.max(0.4, 2 - 1.6 * ratio))
    }
  }

  if (communicationLost) {
    stale = true
  }
  const badQuality = !communicationLost && quality !== 0
  stale = stale || badQuality
  if (stale && hasBinding) {
    text = EMPTY_VALUE_TEXT
  }

  const qualityLabel = communicationLost
    ? '通讯中断'
    : quality === 0
      ? null
      : decodeQuality(quality).label

  return { text, color, visible, rotation, level, flowDuration, stale, qualityLabel }
}

/** 批量计算整张画面所有图元的状态（每次实时值合并后重算一次）。 */
export function elementStates(
  bound: BoundElement[],
  values: Record<string, LivePointValue | undefined>,
  communicationLost: boolean,
): Record<string, ElementState> {
  const states: Record<string, ElementState> = {}
  for (const item of bound) {
    states[item.element.id] = elementState(item, values, communicationLost)
  }
  return states
}
