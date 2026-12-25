import { describe, expect, it } from 'vitest'

import type { GraphicContent, GraphicElement } from '@/graphic-engine/types'

import {
  alignElements,
  bindingOf,
  boxedSelection,
  createElement,
  duplicateElements,
  elementBox,
  elementLabel,
  elementsInBox,
  groupElements,
  groupMembers,
  lineBoxByHandle,
  nextElementId,
  normalizeBox,
  outlineBox,
  patchElementStyle,
  removeElements,
  reorderElements,
  resizeBoxByHandle,
  resizeElement,
  setBinding,
  snapBox,
  translateElements,
  ungroupElements,
  unionBoxes,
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

  it('resizeBoxByHandle_whenEast_shouldKeepTopLeftAnchor', () => {
    const box = { x: 10, y: 20, width: 80, height: 40 }
    expect(resizeBoxByHandle(box, 'e', { x: 150, y: 200 })).toEqual({
      x: 10,
      y: 20,
      width: 140,
      height: 40,
    })
    expect(resizeBoxByHandle(box, 'nw', { x: 0, y: 0 })).toEqual({
      x: 0,
      y: 0,
      width: 90,
      height: 60,
    })
    expect(resizeBoxByHandle(box, 's', { x: 999, y: 80 })).toEqual({
      x: 10,
      y: 20,
      width: 80,
      height: 60,
    })
  })

  it('outlineBox_shouldNormalizeNegativeSize', () => {
    expect(outlineBox({ x: 100, y: 100, width: -40, height: -20 })).toEqual({
      x: 60,
      y: 80,
      width: 40,
      height: 20,
    })
  })

  it('lineBoxByHandle_whenDraggedPastStart_shouldKeepSignedDirection', () => {
    const box = { x: 100, y: 100, width: 50, height: 50 }
    const line = lineBoxByHandle(box, 'end', { x: 20, y: 30 })
    expect(line).toEqual({ x: 100, y: 100, width: -80, height: -70 })
    const resized = resizeElement(content([element({ id: 'l', type: 'LINE', ...box })]), 'l', line)
    const target = resized.elements[0]
    expect(target?.width).toBe(-80)
    expect(target?.height).toBe(-70)
  })

  it('boxedSelection_whenDraggedUpLeft_shouldProducePositiveBox', () => {
    expect(boxedSelection({ x: 100, y: 100 }, { x: 40, y: 30 })).toEqual({
      x: 40,
      y: 30,
      width: 60,
      height: 70,
    })
  })

  it('elementsInBox_whenIntersect_shouldSelectTouchedElements', () => {
    const current = content([
      element({ id: 'a', x: 0, y: 0, width: 40, height: 40 }),
      element({ id: 'b', x: 300, y: 300, width: 40, height: 40 }),
    ])
    expect(elementsInBox(current, { x: 20, y: 20, width: 20, height: 20 })).toEqual(['a'])
    expect(
      elementsInBox(current, { x: 20, y: 20, width: 20, height: 20 }, true),
    ).toEqual([])
  })

  it('unionBoxes_shouldCoverAllBoxes', () => {
    expect(
      unionBoxes([
        { x: 10, y: 10, width: 20, height: 20 },
        { x: 50, y: 40, width: 10, height: 10 },
      ]),
    ).toEqual({ x: 10, y: 10, width: 50, height: 40 })
    expect(unionBoxes([])).toBeNull()
  })

  it('snapBox_whenNearTargetEdge_shouldSnapAndReturnGuide', () => {
    const result = snapBox(
      { x: 96, y: 0, width: 40, height: 20 },
      [{ x: 140, y: 0, width: 60, height: 60 }],
      6,
    )
    expect(result.dx).toBe(4)
    expect(result.guides.some((guide) => guide.axis === 'x' && guide.position === 140)).toBe(true)
  })

  it('snapBox_whenNoTarget_shouldFallbackToGrid', () => {
    const result = snapBox({ x: 13, y: 27, width: 40, height: 20 }, [], 6, 10)
    expect(result.dx).toBe(-3)
    expect(result.dy).toBe(3)
    expect(result.guides).toEqual([])
  })

  it('duplicateElements_shouldCloneWithNewIdAndOffset', () => {
    const current = content([element({ id: 'a', x: 10, y: 10, bindings: [{ pointId: 'p1' }] })])
    const duplicated = duplicateElements(current, ['a'])
    expect(duplicated.ids).toEqual(['el-1'])
    const clone = duplicated.content.elements.find((item) => item.id === 'el-1')
    expect(clone?.x).toBe(22)
    expect(clone?.y).toBe(22)
    expect(clone?.bindings).toEqual([{ pointId: 'p1' }])
    expect(duplicated.content.elements).toHaveLength(2)
  })

  it('duplicateElements_whenGrouped_shouldAssignNewGroup', () => {
    const grouped = groupElements(content([element({ id: 'a' }), element({ id: 'b' })]), ['a', 'b'])
    const duplicated = duplicateElements(grouped, ['a', 'b'])
    const clones = duplicated.content.elements.filter((item) => duplicated.ids.includes(item.id))
    expect(clones).toHaveLength(2)
    expect(clones[0]?.groupId).toBeTruthy()
    expect(clones[0]?.groupId).not.toBe(grouped.elements[0]?.groupId)
    expect(clones[0]?.groupId).toBe(clones[1]?.groupId)
  })

  it('duplicateElements_whenAtCanvasEdge_shouldClampInside', () => {
    const current = content([element({ id: 'a', x: 790, y: 590, width: 20, height: 20 })])
    const duplicated = duplicateElements(current, ['a'])
    const clone = duplicated.content.elements[1]
    expect(clone?.x).toBe(780)
    expect(clone?.y).toBe(580)
  })

  it('reorderElements_shouldMoveAcrossLayers', () => {
    const current = content([element({ id: 'a' }), element({ id: 'b' }), element({ id: 'c' })])
    expect(reorderElements(current, ['a'], 'front').elements.map((item) => item.id)).toEqual([
      'b',
      'c',
      'a',
    ])
    expect(reorderElements(current, ['c'], 'back').elements.map((item) => item.id)).toEqual([
      'c',
      'a',
      'b',
    ])
    expect(reorderElements(current, ['a'], 'forward').elements.map((item) => item.id)).toEqual([
      'b',
      'a',
      'c',
    ])
    expect(reorderElements(current, ['c'], 'backward').elements.map((item) => item.id)).toEqual([
      'a',
      'c',
      'b',
    ])
  })

  it('elementLabel_shouldPreferTextThenSymbolName', () => {
    expect(elementLabel(element({ id: 'a', type: 'TEXT', text: '送风温度' }))).toBe('送风温度')
    expect(
      elementLabel(element({ id: 'b', type: 'SYMBOL', symbolCode: 'fan' }), { fan: '风机' }),
    ).toBe('风机')
    expect(elementLabel(element({ id: 'c', type: 'RECT' }))).toBe('矩形')
  })
})
