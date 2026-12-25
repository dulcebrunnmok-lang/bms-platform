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

/** 八向缩放手柄；线条只有起点/终点两个手柄。 */
export type HandleName = 'nw' | 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w'

export type LineHandle = 'start' | 'end'

export type ReorderMode = 'front' | 'back' | 'forward' | 'backward'

/** 吸附参考线（内容坐标）：横线 position 为 y，纵线 position 为 x。 */
export interface SnapGuide {
  axis: 'x' | 'y'
  position: number
  from: number
  to: number
}

export interface SnapResult {
  /** 需要附加到原始位移上的修正量。 */
  dx: number
  dy: number
  guides: SnapGuide[]
}

export const ELEMENT_TYPE_LABELS: Record<ElementType, string> = {
  SYMBOL: '图元',
  TEXT: '文本',
  RECT: '矩形',
  LINE: '线条',
  IMAGE: '图片',
  GROUP: '分组',
}

/** 拖拽/缩放的图元最小尺寸。 */
const MIN_ELEMENT_SIZE = 8

/** 拖动图元时的吸附步长（像素）。 */
const SNAP_STEP = 5

/** 网格吸附步长（与编辑器网格背景一致）。 */
export const GRID_STEP = 10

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
      const width = Math.abs(box.width)
      const height = Math.abs(box.height)
      const left = Math.min(box.x, box.x + box.width)
      const top = Math.min(box.y, box.y + box.height)
      return {
        ...element,
        x: round(clamp(left + dx, 0, Math.max(0, content.width - width))),
        y: round(clamp(top + dy, 0, Math.max(0, content.height - height))),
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
  // 线条保留带符号的宽高（负值表示反向绘制），其余图元统一归一化为正尺寸。
  if (element.type === 'LINE') {
    return updateElement(content, id, {
      x: round(box.x),
      y: round(box.y),
      width: round(box.width),
      height: round(box.height),
    })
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

/** 归一化包围盒：负宽高转换为「左上角 + 正尺寸」。 */
export function outlineBox(box: ElementBox): ElementBox {
  return {
    x: box.width < 0 ? box.x + box.width : box.x,
    y: box.height < 0 ? box.y + box.height : box.y,
    width: Math.abs(box.width),
    height: Math.abs(box.height),
  }
}

export function boxesOf(content: GraphicContent, ids: string[]): ElementBox[] {
  const set = new Set(ids)
  return content.elements.filter((element) => set.has(element.id)).map(elementBox)
}

/** 两个对角点 → 正尺寸包围盒（框选用）。 */
export function boxedSelection(
  start: { x: number; y: number },
  end: { x: number; y: number },
): ElementBox {
  return {
    x: Math.min(start.x, end.x),
    y: Math.min(start.y, end.y),
    width: Math.abs(end.x - start.x),
    height: Math.abs(end.y - start.y),
  }
}

/** 多个包围盒的并集；空数组返回 null。 */
export function unionBoxes(boxes: ElementBox[]): ElementBox | null {
  if (boxes.length === 0) {
    return null
  }
  let left = Number.POSITIVE_INFINITY
  let top = Number.POSITIVE_INFINITY
  let right = Number.NEGATIVE_INFINITY
  let bottom = Number.NEGATIVE_INFINITY
  for (const box of boxes) {
    const box2 = outlineBox(box)
    left = Math.min(left, box2.x)
    top = Math.min(top, box2.y)
    right = Math.max(right, box2.x + box2.width)
    bottom = Math.max(bottom, box2.y + box2.height)
  }
  return { x: left, y: top, width: right - left, height: bottom - top }
}

function expandBox(box: ElementBox, padding: number): ElementBox {
  return {
    x: box.x - padding,
    y: box.y - padding,
    width: box.width + padding * 2,
    height: box.height + padding * 2,
  }
}

export function boxesIntersect(a: ElementBox, b: ElementBox): boolean {
  const boxA = expandBox(outlineBox(a), 1)
  const boxB = expandBox(outlineBox(b), 1)
  return (
    boxA.x < boxB.x + boxB.width &&
    boxB.x < boxA.x + boxA.width &&
    boxA.y < boxB.y + boxB.height &&
    boxB.y < boxA.y + boxA.height
  )
}

/** 框选：默认相交即选中，contained=true 时要求完全包含。 */
export function elementsInBox(
  content: GraphicContent,
  box: ElementBox,
  contained = false,
): string[] {
  const target = outlineBox(box)
  return content.elements
    .filter((element) => {
      const current = outlineBox(elementBox(element))
      if (contained) {
        return (
          current.x >= target.x &&
          current.y >= target.y &&
          current.x + current.width <= target.x + target.width &&
          current.y + current.height <= target.y + target.height
        )
      }
      return boxesIntersect(target, current)
    })
    .map((element) => element.id)
}

/** 八向缩放：point 为被拖拽手柄的内容坐标。 */
export function resizeBoxByHandle(
  box: ElementBox,
  handle: HandleName,
  point: { x: number; y: number },
): ElementBox {
  const base = outlineBox(box)
  const right = base.x + base.width
  const bottom = base.y + base.height
  const next: ElementBox = { ...base }
  if (handle.includes('w')) {
    next.x = point.x
    next.width = right - point.x
  } else if (handle.includes('e')) {
    next.width = point.x - base.x
  }
  if (handle.includes('n')) {
    next.y = point.y
    next.height = bottom - point.y
  } else if (handle.includes('s')) {
    next.height = point.y - base.y
  }
  return next
}

/** 线条端点拖拽：保留带符号的宽高，以便画任意方向的线段。 */
export function lineBoxByHandle(
  box: ElementBox,
  handle: LineHandle,
  point: { x: number; y: number },
): ElementBox {
  const start = { x: box.x, y: box.y }
  const end = { x: box.x + box.width, y: box.y + box.height }
  if (handle === 'start') {
    start.x = point.x
    start.y = point.y
  } else {
    end.x = point.x
    end.y = point.y
  }
  return { x: start.x, y: start.y, width: end.x - start.x, height: end.y - start.y }
}

/** 对齐吸附：优先贴其他图元/画布边线，其次贴网格。 */
export function snapBox(
  box: ElementBox,
  targets: ElementBox[],
  tolerance: number,
  step = 0,
): SnapResult {
  const guides: SnapGuide[] = []
  const xEdges = [box.x, box.x + box.width / 2, box.x + box.width]
  const yEdges = [box.y, box.y + box.height / 2, box.y + box.height]
  const x = tolerance > 0 ? nearestSnap(xEdges, targets, 'x', tolerance) : null
  const y = tolerance > 0 ? nearestSnap(yEdges, targets, 'y', tolerance) : null
  const dx = x == null ? (step > 0 ? snapValue(box.x, step) - box.x : 0) : x.delta
  const dy = y == null ? (step > 0 ? snapValue(box.y, step) - box.y : 0) : y.delta
  if (x != null) {
    guides.push({
      axis: 'x',
      position: x.position,
      from: x.target.y,
      to: x.target.y + x.target.height,
    })
  }
  if (y != null) {
    guides.push({
      axis: 'y',
      position: y.position,
      from: y.target.x,
      to: y.target.x + y.target.width,
    })
  }
  return { dx: round(dx), dy: round(dy), guides }
}

interface NearestSnap {
  delta: number
  position: number
  target: ElementBox
}

function nearestSnap(
  edges: number[],
  targets: ElementBox[],
  axis: 'x' | 'y',
  tolerance: number,
): NearestSnap | null {
  let best: NearestSnap | null = null
  for (const target of targets) {
    const box = outlineBox(target)
    const positions =
      axis === 'x'
        ? [box.x, box.x + box.width / 2, box.x + box.width]
        : [box.y, box.y + box.height / 2, box.y + box.height]
    for (const position of positions) {
      for (const edge of edges) {
        const delta = position - edge
        if (Math.abs(delta) > tolerance) {
          continue
        }
        if (best == null || Math.abs(delta) < Math.abs(best.delta)) {
          best = { delta: position - edge, position, target: box }
        }
      }
    }
  }
  return best
}

function snapValue(value: number, step: number): number {
  return Math.round(value / step) * step
}

/** 复制图元（含绑定、样式、分组）：偏移 12px 后置于顶层，返回新 id 以便选中。 */
export function duplicateElements(
  content: GraphicContent,
  ids: string[],
): { content: GraphicContent; ids: string[] } {
  const selected = content.elements.filter((element) => ids.includes(element.id))
  if (selected.length === 0) {
    return { content, ids: [] }
  }
  const used = new Set(content.elements.map((element) => element.id))
  const usedGroups = new Set(
    content.elements
      .map((element) => elementGroupId(element))
      .filter((value): value is string => value != null),
  )
  const allocateId = (): string => {
    let index = 1
    while (used.has(`el-${index}`)) {
      index += 1
    }
    const id = `el-${index}`
    used.add(id)
    return id
  }
  const allocateGroup = (): string => {
    let index = 1
    while (usedGroups.has(`g-${index}`)) {
      index += 1
    }
    const id = `g-${index}`
    usedGroups.add(id)
    return id
  }
  const groupMap = new Map<string, string>()
  const clones = selected.map((element) => {
    const clone = JSON.parse(JSON.stringify(element)) as GraphicElement
    clone.id = allocateId()
    const groupId = elementGroupId(element)
    if (groupId != null) {
      const mapped = groupMap.get(groupId) ?? allocateGroup()
      groupMap.set(groupId, mapped)
      clone.groupId = mapped
    }
    const box = outlineBox(elementBox(element))
    clone.x = round(clamp(box.x + 12, 0, Math.max(0, content.width - box.width)))
    clone.y = round(clamp(box.y + 12, 0, Math.max(0, content.height - box.height)))
    return clone
  })
  return {
    content: { ...content, elements: [...content.elements, ...clones] },
    ids: clones.map((clone) => clone.id),
  }
}

/** 层级调整：front/back 置顶置底，forward/backward 逐层上移下移。 */
export function reorderElements(
  content: GraphicContent,
  ids: string[],
  mode: ReorderMode,
): GraphicContent {
  const set = new Set(ids)
  if (set.size === 0 || !content.elements.some((element) => set.has(element.id))) {
    return content
  }
  if (mode === 'front') {
    return {
      ...content,
      elements: [
        ...content.elements.filter((element) => !set.has(element.id)),
        ...content.elements.filter((element) => set.has(element.id)),
      ],
    }
  }
  if (mode === 'back') {
    return {
      ...content,
      elements: [
        ...content.elements.filter((element) => set.has(element.id)),
        ...content.elements.filter((element) => !set.has(element.id)),
      ],
    }
  }
  const elements = [...content.elements]
  if (mode === 'forward') {
    for (let index = elements.length - 2; index >= 0; index -= 1) {
      const current = elements[index] as GraphicElement
      const next = elements[index + 1] as GraphicElement
      if (set.has(current.id) && !set.has(next.id)) {
        elements[index] = next
        elements[index + 1] = current
      }
    }
  } else {
    for (let index = 1; index < elements.length; index += 1) {
      const current = elements[index] as GraphicElement
      const previous = elements[index - 1] as GraphicElement
      if (set.has(current.id) && !set.has(previous.id)) {
        elements[index] = previous
        elements[index - 1] = current
      }
    }
  }
  return { ...content, elements }
}

/** 图层面板展示名：文本 > 图元名称 > 类型。 */
export function elementLabel(
  element: GraphicElement,
  symbolNames: Record<string, string> = {},
): string {
  const text = typeof element.text === 'string' ? element.text.trim() : ''
  if (text !== '') {
    return text.length > 14 ? `${text.slice(0, 14)}…` : text
  }
  const code = element.symbolCode
  if (code != null && code !== '') {
    return symbolNames[code] ?? code
  }
  return ELEMENT_TYPE_LABELS[element.type] ?? element.id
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
