import { computed, ref } from 'vue'

import { normalizeContent } from '@/graphic-engine/resolve'
import type {
  BindingProperty,
  ContentBinding,
  ElementAction,
  ElementType,
  GraphicContent,
  GraphicElement,
} from '@/graphic-engine/types'

import {
  addElement as addToContent,
  alignElements,
  createElement,
  duplicateElements,
  groupElements,
  groupMembers as membersOf,
  patchElementStyle,
  removeElements,
  reorderElements,
  resizeElement,
  setBinding as setContentBinding,
  setElementAction,
  translateElements,
  ungroupElements,
  updateElement,
  type AlignMode,
  type ElementBox,
  type ReorderMode,
} from './editor'

const HISTORY_LIMIT = 100

const EMPTY_CONTENT: GraphicContent = { width: 1600, height: 900, elements: [] }

function serialize(value: GraphicContent): string {
  return JSON.stringify(value)
}

export function useGraphicEditor() {
  const content = ref<GraphicContent>({ ...EMPTY_CONTENT, elements: [] })

  const selectedIds = ref<string[]>([])

  const past = ref<string[]>([])

  const future = ref<string[]>([])

  const dirty = ref(false)

  /** 手势（拖动/缩放）开始时的内容快照；避免每次指针移动都压栈。 */
  let pending: string | null = null

  const selectedElements = computed(() => {
    const ids = new Set(selectedIds.value)
    return content.value.elements.filter((element) => ids.has(element.id))
  })

  const primary = computed<GraphicElement | null>(() =>
    selectedElements.value.length === 1 ? (selectedElements.value[0] ?? null) : null,
  )

  const canUndo = computed(() => past.value.length > 0)

  const canRedo = computed(() => future.value.length > 0)

  function load(raw: Record<string, unknown> | null | undefined): void {
    content.value = normalizeContent(raw)
    selectedIds.value = []
    past.value = []
    future.value = []
    dirty.value = false
    pending = null
  }

  function markSaved(): void {
    dirty.value = false
  }

  /** 画面元信息（名称、类型）变更也视为未保存。 */
  function markDirty(): void {
    dirty.value = true
  }

  /** 开始一次可撤销的手势（拖动、缩放、连续属性编辑）。 */
  function begin(): void {
    if (pending == null) {
      pending = serialize(content.value)
    }
  }

  /** 结束手势：内容确实变化才写入历史。 */
  function commit(): void {
    const before = pending
    pending = null
    if (before == null || before === serialize(content.value)) {
      return
    }
    past.value.push(before)
    if (past.value.length > HISTORY_LIMIT) {
      past.value.shift()
    }
    future.value = []
    dirty.value = true
  }

  function cancel(): void {
    if (pending == null) {
      return
    }
    content.value = normalizeContent(JSON.parse(pending) as Record<string, unknown>)
    pending = null
    pruneSelection()
  }

  function undo(): void {
    const before = past.value.pop()
    if (before == null) {
      return
    }
    future.value.push(serialize(content.value))
    content.value = normalizeContent(JSON.parse(before) as Record<string, unknown>)
    pruneSelection()
    dirty.value = true
  }

  function redo(): void {
    const next = future.value.pop()
    if (next == null) {
      return
    }
    past.value.push(serialize(content.value))
    content.value = normalizeContent(JSON.parse(next) as Record<string, unknown>)
    pruneSelection()
    dirty.value = true
  }

  /** 单步可撤销的修改：自动 begin/commit。 */
  function apply(change: (current: GraphicContent) => GraphicContent): void {
    begin()
    content.value = change(content.value)
    pruneSelection()
    commit()
  }

  function select(ids: string[]): void {
    const existing = new Set(content.value.elements.map((element) => element.id))
    selectedIds.value = [...new Set(ids)].filter((id) => existing.has(id))
  }

  /** 点击图元：分组内任选一个成员都选中整组。 */
  function selectElement(id: string, additive = false): void {
    const members = membersOf(content.value, id)
    if (!additive) {
      select(members)
      return
    }
    const current = new Set(selectedIds.value)
    const allSelected = members.every((member) => current.has(member))
    if (allSelected) {
      members.forEach((member) => current.delete(member))
      select([...current])
      return
    }
    members.forEach((member) => current.add(member))
    select([...current])
  }

  function clearSelection(): void {
    selectedIds.value = []
  }

  function addShape(type: ElementType, overrides: Partial<GraphicElement> = {}): void {
    const element = createElement(content.value, type, overrides)
    apply((current) => addToContent(current, element))
    selectedIds.value = [element.id]
  }

  function addSymbol(code: string, overrides: Partial<GraphicElement> = {}): void {
    addShape('SYMBOL', { symbolCode: code, ...overrides })
  }

  function update(id: string, patch: Partial<GraphicElement>): void {
    apply((current) => updateElement(current, id, patch))
  }

  function updateStyle(id: string, patch: Record<string, unknown>): void {
    apply((current) => patchElementStyle(current, id, patch))
  }

  function setBinding(id: string, property: BindingProperty, binding: ContentBinding | null): void {
    apply((current) => setContentBinding(current, id, property, binding))
  }

  function setAction(id: string, action: ElementAction | null): void {
    apply((current) => setElementAction(current, id, action))
  }

  function removeSelected(): void {
    if (selectedIds.value.length === 0) {
      return
    }
    const ids = [...selectedIds.value]
    apply((current) => removeElements(current, ids))
    selectedIds.value = []
  }

  function align(mode: AlignMode): void {
    if (selectedIds.value.length < 2) {
      return
    }
    apply((current) => alignElements(current, selectedIds.value, mode))
  }

  function group(): void {
    if (selectedIds.value.length < 2) {
      return
    }
    apply((current) => groupElements(current, selectedIds.value))
  }

  function ungroup(): void {
    if (selectedIds.value.length === 0) {
      return
    }
    apply((current) => ungroupElements(current, selectedIds.value))
    clearSelection()
  }

  /** 拖动中的增量平移：由调用方在手势开始/结束时调用 begin/commit。 */
  function translate(dx: number, dy: number): void {
    if (selectedIds.value.length === 0) {
      return
    }
    content.value = translateElements(content.value, selectedIds.value, dx, dy)
  }

  function resize(id: string, box: ElementBox): void {
    content.value = resizeElement(content.value, id, box)
  }

  /** 复制选中图元（含绑定与分组），并把选区切到副本上。 */
  function duplicateSelected(): void {
    if (selectedIds.value.length === 0) {
      return
    }
    begin()
    const result = duplicateElements(content.value, selectedIds.value)
    content.value = result.content
    selectedIds.value = result.ids
    commit()
  }

  function reorder(mode: ReorderMode): void {
    if (selectedIds.value.length === 0) {
      return
    }
    apply((current) => reorderElements(current, selectedIds.value, mode))
  }

  /** 方向键微调：一次按键作为一条撤销记录。 */
  function nudge(dx: number, dy: number): void {
    if (selectedIds.value.length === 0) {
      return
    }
    apply((current) => translateElements(current, selectedIds.value, dx, dy))
  }

  function selectAll(): void {
    select(content.value.elements.map((element) => element.id))
  }

  function setCanvas(patch: Partial<Pick<GraphicContent, 'width' | 'height'>>): void {
    apply((current) => ({ ...current, ...patch }))
  }

  function setBackgroundColor(color: string): void {
    apply((current) => ({
      ...current,
      background: { ...(current.background ?? {}), color },
    }))
  }

  function pruneSelection(): void {
    const existing = new Set(content.value.elements.map((element) => element.id))
    selectedIds.value = selectedIds.value.filter((id) => existing.has(id))
  }

  return {
    content,
    selectedIds,
    selectedElements,
    primary,
    dirty,
    canUndo,
    canRedo,
    load,
    markSaved,
    markDirty,
    begin,
    commit,
    cancel,
    undo,
    redo,
    select,
    selectElement,
    clearSelection,
    addShape,
    addSymbol,
    update,
    updateStyle,
    setBinding,
    setAction,
    removeSelected,
    align,
    group,
    ungroup,
    translate,
    resize,
    duplicateSelected,
    reorder,
    nudge,
    selectAll,
    setCanvas,
    setBackgroundColor,
  }
}
