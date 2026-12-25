import { BINDING_PROPERTIES } from './types'
import type {
  BindingProperty,
  ElementAction,
  ElementType,
  GraphicContent,
  GraphicElement,
  ResolvedBinding,
} from './types'

/** 同一图元上按绑定位置索引的解析结果。 */
export type ElementBindings = Partial<Record<BindingProperty, ResolvedBinding>>

/** 画布上待渲染的图元：内容 + 已解析绑定。 */
export interface BoundElement {
  element: GraphicElement
  bindings: ElementBindings
  /** 该图元订阅的点位（去重，已按出现顺序）。 */
  pointIds: string[]
}

const ELEMENT_TYPES: ElementType[] = ['SYMBOL', 'TEXT', 'RECT', 'LINE', 'IMAGE', 'GROUP']

const DEFAULT_WIDTH = 1600

const DEFAULT_HEIGHT = 900

/**
 * 校验并归一化画面内容（JSONB 字段，服务端已按 Schema 校验，前端只做防御性收敛）。
 *
 * <p>画布尺寸缺失或非法时退回 1600×900；类型非法的图元直接丢弃，避免整张画面渲染失败。
 */
export function normalizeContent(raw: Record<string, unknown> | null | undefined): GraphicContent {
  const width = positiveNumber(raw?.['width']) ?? DEFAULT_WIDTH
  const height = positiveNumber(raw?.['height']) ?? DEFAULT_HEIGHT
  const rawElements = raw?.['elements']
  const elements: GraphicElement[] = Array.isArray(rawElements)
    ? rawElements.filter(isElement)
    : []
  const background =
    raw?.['background'] != null && typeof raw['background'] === 'object'
      ? (raw['background'] as GraphicContent['background'])
      : undefined
  return { width, height, background, elements }
}

function positiveNumber(raw: unknown): number | null {
  return typeof raw === 'number' && Number.isFinite(raw) && raw > 0 ? raw : null
}

function isElement(raw: unknown): raw is GraphicElement {
  if (raw == null || typeof raw !== 'object') {
    return false
  }
  const element = raw as Record<string, unknown>
  return (
    typeof element['id'] === 'string' &&
    element['id'] !== '' &&
    typeof element['type'] === 'string' &&
    ELEMENT_TYPES.includes(element['type'] as ElementType)
  )
}

/** 把运行态绑定挂到对应图元上；未命中图元的绑定（内容已变更）忽略。 */
export function bindElements(
  content: GraphicContent,
  bindings: ResolvedBinding[] | null | undefined,
): BoundElement[] {
  const byElement = new Map<string, ElementBindings>()
  for (const binding of bindings ?? []) {
    const property = (binding.property ?? 'value') as BindingProperty
    if (!BINDING_PROPERTIES.includes(property)) {
      continue
    }
    const slots = byElement.get(binding.elementId) ?? {}
    if (slots[property] != null) {
      continue
    }
    slots[property] = binding
    byElement.set(binding.elementId, slots)
  }
  return content.elements.map((element) => {
    const slots = byElement.get(element.id) ?? {}
    const pointIds: string[] = []
    for (const property of BINDING_PROPERTIES) {
      const pointId = slots[property]?.pointId
      if (pointId != null && !pointIds.includes(pointId)) {
        pointIds.push(pointId)
      }
    }
    return { element, bindings: slots, pointIds }
  })
}

/** 画面需要订阅的点位（去重）。 */
export function collectPointIds(bound: BoundElement[]): string[] {
  const ids: string[] = []
  const seen = new Set<string>()
  for (const item of bound) {
    for (const pointId of item.pointIds) {
      if (!seen.has(pointId)) {
        seen.add(pointId)
        ids.push(pointId)
      }
    }
  }
  return ids
}

/** 解析图元的点击行为；未配置时返回 null。 */
export function elementAction(element: GraphicElement): ElementAction | null {
  const raw: unknown = element.action
  if (raw == null || typeof raw !== 'object') {
    return null
  }
  const action = raw as Record<string, unknown>
  const type = action['type']
  if (type !== 'CONTROL' && type !== 'NAVIGATE') {
    return null
  }
  return {
    type,
    pointId: typeof action['pointId'] === 'string' ? action['pointId'] : undefined,
    graphicId: typeof action['graphicId'] === 'string' ? action['graphicId'] : undefined,
    equipId: typeof action['equipId'] === 'string' ? action['equipId'] : undefined,
  }
}

/** 控制行为指向的点位：优先 action.pointId，其次图元第一个绑定的点位。 */
export function actionPointId(bound: BoundElement): string | null {
  const action = elementAction(bound.element)
  if (action?.pointId != null) {
    return action.pointId
  }
  return bound.pointIds[0] ?? null
}
