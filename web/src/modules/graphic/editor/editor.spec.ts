import { describe, expect, it } from 'vitest'

import type { GraphicContent, GraphicElement } from '@/graphic-engine/types'

import {
  alignElements,
  bindingOf,
  createElement,
  elementBox,
  groupElements,
  groupMembers,
  nextElementId,
  normalizeBox,
  patchElementStyle,
  removeElements,
  resizeElement,
  setBinding,
  translateElements,
  ungroupElements,
} from './editor'

function element(overrides: Partial<GraphicElement>): GraphicElement {
  return { id: 'el-1', type: 'RECT', x: 0, y: 0, width: 80, height: 40, ...overrides }
}

function content(elements: GraphicElement[]): GraphicContent {
  return { width: 800, height: 600, elements }
}

describe('graphic editor', () => {
  it('nextElementId_whenIdExists_shouldSkipUsedId', () => {
    const current = content([element({ id: 'el-1' }), element({ id: 'el-2' })])
    expect(nextElementId(current)).toBe('el-3')
  })

  it('createElement_shouldFillDefaultSizeAndUniqueId', () => {
    const created = createElement(content([]), 'TEXT')
    expect(created.id).toBe('el-1')
    expect(created.type).toBe('TEXT')
    expect(elementBox(created).width).toBeGreaterThan(0)
  })

  it('translateElements_shouldMoveOnlySelectedAndClampToCanvas', () => {
    const current = content([
      element({ id: 'a', x: 10, y: 10 }),
      element({ id: 'b', x: 100, y: 100 }),
    ])
    const moved = translateElements(current, ['a'], -50, 1000)
    const a = moved.elements.find((item) => item.id === 'a')
    const b = moved.elements.find((item) => item.id === 'b')
    expect(a?.x).toBe(0)
    expect(a?.y).toBe(560)
    expect(b?.x).toBe(100)
    expect(b?.y).toBe(100)
  })

  it('alignElements_whenLeft_shouldAlignToSelectionLeft', () => {
    const current = content([
      element({ id: 'a', x: 0, width: 80 }),
      element({ id: 'b', x: 100, width: 40 }),
    ])
    const aligned = alignElements(current, ['a', 'b'], 'left')
    expect(aligned.elements.map((item) => item.x)).toEqual([0, 0])
  })

  it('alignElements_whenCenterX_shouldCenterInsideSelection', () => {
    const current = content([
      element({ id: 'a', x: 0, width: 80 }),
      element({ id: 'b', x: 100, width: 40 }),
    ])
    const aligned = alignElements(current, ['a', 'b'], 'centerX')
    expect(aligned.elements.map((item) => item.x)).toEqual([30, 50])
  })

  it('alignElements_whenSingleSelection_shouldKeepContent', () => {
    const current = content([element({ id: 'a', x: 50 })])
    expect(alignElements(current, ['a'], 'left')).toBe(current)
  })

  it('resizeElement_whenNegativeSize_shouldFlipAndClamp', () => {
    const current = content([element({ id: 'a', x: 100, y: 100, width: 80, height: 40 })])
    const resized = resizeElement(current, 'a', { x: 100, y: 100, width: -50, height: -30 })
    const a = resized.elements[0]
    expect(a?.x).toBe(50)
    expect(a?.y).toBe(70)
    expect(a?.width).toBe(50)
    expect(a?.height).toBe(30)
  })

  it('normalizeBox_whenTooSmall_shouldApplyMinSize', () => {
    expect(normalizeBox({ x: 0, y: 0, width: 1, height: 1 })).toEqual({
      x: 0,
      y: 0,
      width: 8,
      height: 8,
    })
  })

  it('groupElements_shouldShareGroupIdAndExpandMembers', () => {
    const current = content([element({ id: 'a' }), element({ id: 'b' }), element({ id: 'c' })])
    const grouped = groupElements(current, ['a', 'b'])
    expect(groupMembers(grouped, 'a')).toEqual(['a', 'b'])
    expect(groupMembers(grouped, 'c')).toEqual(['c'])
  })

  it('ungroupElements_shouldClearWholeGroup', () => {
    const grouped = groupElements(content([element({ id: 'a' }), element({ id: 'b' })]), [
      'a',
      'b',
    ])
    const ungrouped = ungroupElements(grouped, ['a'])
    expect(groupMembers(ungrouped, 'a')).toEqual(['a'])
    expect(ungrouped.elements.every((item) => item.groupId == null)).toBe(true)
  })

  it('setBinding_shouldReplaceBindingAtSameProperty', () => {
    const current = content([
      element({ id: 'a', bindings: [{ pointId: '1', property: 'value' }] }),
    ])
    const bound = setBinding(current, 'a', 'value', { pointId: '2' })
    expect(bound.elements[0]?.bindings).toEqual([{ pointId: '2', property: 'value' }])
    const withState = setBinding(bound, 'a', 'state', { semanticKey: 'run-sensor' })
    expect(withState.elements[0]?.bindings).toHaveLength(2)
    expect(bindingOf(withState.elements[0] as GraphicElement, 'state')?.semanticKey).toBe(
      'run-sensor',
    )
    const cleared = setBinding(withState, 'a', 'state', null)
    expect(bindingOf(cleared.elements[0] as GraphicElement, 'state')).toBeNull()
  })

  it('patchElementStyle_whenEmptyValue_shouldDeleteKey', () => {
    const current = content([element({ id: 'a', style: { fill: '#fff', stroke: '#000' } })])
    const patched = patchElementStyle(current, 'a', { fill: '', strokeWidth: 2 })
    expect(patched.elements[0]?.style).toEqual({ stroke: '#000', strokeWidth: 2 })
  })

  it('removeElements_shouldDropSelectedIds', () => {
    const current = content([element({ id: 'a' }), element({ id: 'b' })])
    expect(removeElements(current, ['a']).elements.map((item) => item.id)).toEqual(['b'])
  })
})
