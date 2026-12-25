import type {
  BindingProperty,
  ContentBinding,
  ElementAction,
  ElementType,
  GraphicContent,
  GraphicElement,
} from '@/graphic-engine/types'

/** 图元包围盒（画布坐标，像素）。 */
export interface ElementBox {
  x: number
  y: number
  width: number
  height: number
}

export type AlignMode = 'left' | 'centerX' | 'right' | 'top' | 'centerY' | 'bottom'

/** 拖拽/缩放的图元最小尺寸。 */
const MIN_ELEMENT_SIZE = 8

/** 拖动图元时的吸附步长（像素）。 */
const SNAP_STEP = 5

/** 新建图元的缺省尺寸；与运行态 ElementRenderer 的兜底值保持一致。 */
const DEFAULT_BOX: Record<ElementType, ElementBox> = {
  SYMBOL: { x: 0, y: 0, width: 100, height: 100 },
  TEXT: { x: 0, y: 0, width: 120, height: 24 },
  RECT: { x: 0, y: 0, width: 80, height: 40 },
  LINE: { x: 0, y: 0, width: 120, height: 0 },
  IMAGE: { x: 0, y: 0, width: 160, height: 90 },
  GROUP: { x: 0, y: 0, width: 80, height: 40 },
}

export function elementBox(element: GraphicElement): ElementBox {
  const fallback = DEFAULT_BOX[element.type] ?? DEFAULT_BOX.RECT
  return {
    x: numberOr(element.x, fallback.x),
    y: numberOr(element.y, fallback.y),
    width: numberOr(element.width, fallback.width),
    height: numberOr(element.height, fallback.height),
  }
}

/** 归一化缩放结果：负宽高翻转方向，并限制最小尺寸（线条允许 0 高度）。 */
export function normalizeBox(box: ElementBox, type: ElementType = 'RECT'): ElementBox {
  let { x, y, width, height } = box
  if (width < 0) {
    x += width
    width = -width
  }
  if (height < 0) {
    y += height
    height = -height
  }
  const minWidth = type === 'LINE' ? 1 : MIN_ELEMENT_SIZE
  const minHeight = type === 'LINE' ? 0 : MIN_ELEMENT_SIZE
  return {
    x: round(x),
    y: round(y),
    width: Math.max(minWidth, round(width)),
    height: Math.max(minHeight, round(height)),
  }
}

export function snapDelta(value: number, step = SNAP_STEP): number {
  if (!Number.isFinite(value)) {
    return 0
  }
  return Math.round(value / step) * step
}

export function nextElementId(content: GraphicContent, prefix = 'el'): string {
  const used = new Set(content.elements.map((element) => element.id))
  let index = 1
  while (used.has(`${prefix}-${index}`)) {
    index += 1
  }
  return `${prefix}-${index}`
}

/** 按类型创建图元（含缺省坐标与尺寸），id 在画面内唯一。 */
export function createElement(
  content: GraphicContent,
  type: ElementType,
  overrides: Partial<GraphicElement> = {},
): GraphicElement {
  return {
    ...DEFAULT_BOX[type],
    id: nextElementId(content),
    type,
    ...overrides,
  }
}

export function addElement(content: GraphicContent, element: GraphicElement): GraphicContent {
  return { ...content, elements: [...content.elements, element] }
}

export function updateElement(
  content: GraphicContent,
  id: string,
  patch: Partial<GraphicElement>,
): GraphicContent {
  return {
    ...content,
    elements: content.elements.map((element) =>
      element.id === id ? { ...element, ...patch } : element,
    ),
  }
}

/** 合并样式补丁；空字符串 / null / undefined 表示删除该样式键。 */
export function patchElementStyle(
  content: GraphicContent,
  id: string,
  patch: Record<string, unknown>,
): GraphicContent {
  const element = content.elements.find((item) => item.id === id)
  if (element == null) {
    return content
  }
  const style: Record<string, unknown> = { ...(element.style ?? {}) }
  for (const [key, value] of Object.entries(patch)) {
    if (value === undefined || value === null || value === '') {
      delete style[key]
    } else {
      style[key] = value
    }
  }
  return updateElement(content, id, { style })
}

export function removeElements(content: GraphicContent, ids: string[]): GraphicContent {
  const set = new Set(ids)
  return { ...content, elements: content.elements.filter((element) => !set.has(element.id)) }
}

/** 平移一组图元并限制在画布内；返回新内容（不修改入参）。 */
export function translateElements(
  content: GraphicContent,
  ids: string[],
  dx: number,
  dy: number,
): GraphicContent {
  if (!Number.isFinite(dx) || !Number.isFinite(dy) || (dx === 0 && dy === 0)) {
    return content
  }
  const set = new Set(ids)
  return {
    ...content,
    elements: content.elements.map((element) => {
      if (!set.has(element.id)) {
        return element
      }
      const box = elementBox(element)
      return {
        ...element,
        x: round(clamp(box.x + dx, 0, Math.max(0, content.width - box.width))),
        y: round(clamp(box.y + dy, 0, Math.max(0, content.height - box.height))),
      }
    }),
  }
}

export function resizeElement(
  content: GraphicContent,
  id: string,
  box: ElementBox,
): GraphicContent {
  const element = content.elements.find((item) => item.id === id)
  if (element == null) {
    return content
  }
  const normalized = normalizeBox(box, element.type)
  return updateElement(content, id, {
    x: normalized.x,
    y: normalized.y,
    width: normalized.width,
    height: normalized.height,
  })
}

/** 对齐多个图元：以选区整体包围盒为基准。 */
export function alignElements(
  content: GraphicContent,
  ids: string[],
  mode: AlignMode,
): GraphicContent {
  const targets = content.elements.filter((element) => ids.includes(element.id))
  if (targets.length < 2) {
    return content
  }
  const boxes = targets.map((element) => elementBox(element))
  const left = Math.min(...boxes.map((box) => box.x))
  const top = Math.min(...boxes.map((box) => box.y))
  const right = Math.max(...boxes.map((box) => box.x + box.width))
  const bottom = Math.max(...boxes.map((box) => box.y + box.height))
  const byId = new Map<string, ElementBox>()
  targets.forEach((element, index) => {
    const box = boxes[index] as ElementBox
    const patch: Partial<ElementBox> = {}
    if (mode === 'left') {
      patch.x = left
    } else if (mode === 'centerX') {
      patch.x = left + (right - left - box.width) / 2
    } else if (mode === 'right') {
      patch.x = right - box.width
    } else if (mode === 'top') {
      patch.y = top
    } else if (mode === 'centerY') {
      patch.y = top + (bottom - top - box.height) / 2
    } else {
      patch.y = bottom - box.height
    }
    byId.set(element.id, { ...box, ...patch })
  })
  return {
    ...content,
    elements: content.elements.map((element) => {
      const box = byId.get(element.id)
      return box == null ? element : { ...element, x: round(box.x), y: round(box.y) }
    }),
  }
}

export function elementGroupId(element: GraphicElement): string | null {
  const raw = element.groupId
  return typeof raw === 'string' && raw !== '' ? raw : null
}

/** 同一图元上的分组（group 用元素扩展字段 groupId 表达，运行态忽略）。 */
export function groupMembers(content: GraphicContent, id: string): string[] {
  const element = content.elements.find((item) => item.id === id)
  if (element == null) {
    return []
  }
  const groupId = elementGroupId(element)
  if (groupId == null) {
    return [id]
  }
  return content.elements
    .filter((item) => elementGroupId(item) === groupId)
    .map((item) => item.id)
}

function nextGroupId(content: GraphicContent): string {
  const used = new Set(
    content.elements
      .map((element) => elementGroupId(element))
      .filter((value): value is string => value != null),
  )
  let index = 1
  while (used.has(`g-${index}`)) {
    index += 1
  }
  return `g-${index}`
}

export function groupElements(content: GraphicContent, ids: string[]): GraphicContent {
  const unique = [...new Set(ids)]
  if (unique.length < 2) {
    return content
  }
  const groupId = nextGroupId(content)
  const set = new Set(unique)
  return {
    ...content,
    elements: content.elements.map((element) =>
      set.has(element.id) ? { ...element, groupId } : element,
    ),
  }
}

/** 取消分组：清空选中图元所属分组的全部成员，避免留下孤立分组。 */
export function ungroupElements(content: GraphicContent, ids: string[]): GraphicContent {
  const groupIds = new Set(
    content.elements
      .filter((element) => ids.includes(element.id))
      .map((element) => elementGroupId(element))
      .filter((value): value is string => value != null),
  )
  if (groupIds.size === 0) {
    return content
  }
  return {
    ...content,
    elements: content.elements.map((element) => {
      const groupId = elementGroupId(element)
      if (groupId == null || !groupIds.has(groupId)) {
        return element
      }
      return omitKey(element, 'groupId')
    }),
  }
}

export function bindingOf(
  element: GraphicElement,
  property: BindingProperty,
): ContentBinding | null {
  return (
    (element.bindings ?? []).find((binding) => (binding.property ?? 'value') === property) ?? null
  )
}

/** 设置或移除某个绑定位置；同一图元上每个 property 最多一条绑定。 */
export function setBinding(
  content: GraphicContent,
  id: string,
  property: BindingProperty,
  binding: ContentBinding | null,
): GraphicContent {
  const element = content.elements.find((item) => item.id === id)
  if (element == null) {
    return content
  }
  const rest = (element.bindings ?? []).filter(
    (item) => (item.property ?? 'value') !== property,
  )
  const bindings = binding == null ? rest : [...rest, { ...binding, property }]
  return updateElement(content, id, { bindings })
}

export function setElementAction(
  content: GraphicContent,
  id: string,
  action: ElementAction | null,
): GraphicContent {
  const element = content.elements.find((item) => item.id === id)
  if (element == null) {
    return content
  }
  if (action == null) {
    return replaceElement(content, id, omitKey(element, 'action'))
  }
  return updateElement(content, id, { action })
}

function replaceElement(
  content: GraphicContent,
  id: string,
  next: GraphicElement,
): GraphicContent {
  return {
    ...content,
    elements: content.elements.map((element) => (element.id === id ? next : element)),
  }
}

/** 去掉图元上的某个扩展字段（updateElement 是合并语义，无法表达删除）。 */
function omitKey(element: GraphicElement, key: string): GraphicElement {
  const next: Record<string, unknown> = {}
  for (const [name, value] of Object.entries(element)) {
    if (name !== key) {
      next[name] = value
    }
  }
  return next as unknown as GraphicElement
}

function numberOr(raw: unknown, fallback: number): number {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : fallback
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

function round(value: number): number {
  return Math.round(value * 10) / 10
}
