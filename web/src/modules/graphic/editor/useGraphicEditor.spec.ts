import { describe, expect, it } from 'vitest'

import type { GraphicElement } from '@/graphic-engine/types'

import { useGraphicEditor } from './useGraphicEditor'

function element(overrides: Partial<GraphicElement>): GraphicElement {
  return { id: 'el-1', type: 'RECT', x: 10, y: 10, width: 80, height: 40, ...overrides }
}

function loadEditor(elements: GraphicElement[]) {
  const editor = useGraphicEditor()
  editor.load({ width: 800, height: 600, elements })
  return editor
}

describe('useGraphicEditor', () => {
  it('addShape_shouldAppendSelectAndMarkDirty', () => {
    const editor = loadEditor([])
    editor.addShape('TEXT')
    expect(editor.content.value.elements).toHaveLength(1)
    expect(editor.selectedIds.value).toEqual(['el-1'])
    expect(editor.dirty.value).toBe(true)
    expect(editor.canUndo.value).toBe(true)
  })

  it('undo_shouldRestorePreviousContentAndRedoShouldReapply', () => {
    const editor = loadEditor([])
    editor.addShape('RECT')
    editor.undo()
    expect(editor.content.value.elements).toHaveLength(0)
    expect(editor.canRedo.value).toBe(true)
    editor.redo()
    expect(editor.content.value.elements).toHaveLength(1)
  })

  it('translateWithGesture_shouldCreateSingleHistoryEntry', () => {
    const editor = loadEditor([element({ id: 'a', x: 10, y: 10 })])
    editor.select(['a'])
    editor.begin()
    editor.translate(5, 0)
    editor.translate(5, 0)
    editor.commit()
    expect(editor.content.value.elements[0]?.x).toBe(20)
    editor.undo()
    expect(editor.content.value.elements[0]?.x).toBe(10)
  })

  it('commit_whenContentUnchanged_shouldNotCreateHistory', () => {
    const editor = loadEditor([element({ id: 'a' })])
    editor.begin()
    editor.commit()
    expect(editor.canUndo.value).toBe(false)
    expect(editor.dirty.value).toBe(false)
  })

  it('selectElement_whenGrouped_shouldSelectWholeGroup', () => {
    const editor = loadEditor([element({ id: 'a' }), element({ id: 'b' })])
    editor.select(['a', 'b'])
    editor.group()
    editor.clearSelection()
    editor.selectElement('a')
    expect(editor.selectedIds.value.sort()).toEqual(['a', 'b'])
  })

  it('selectElement_whenAdditiveAndSelected_shouldToggleOff', () => {
    const editor = loadEditor([element({ id: 'a' }), element({ id: 'b' })])
    editor.select(['a'])
    editor.selectElement('a', true)
    expect(editor.selectedIds.value).toEqual([])
  })

  it('removeSelected_shouldDeleteAndClearSelection', () => {
    const editor = loadEditor([element({ id: 'a' }), element({ id: 'b' })])
    editor.select(['a'])
    editor.removeSelected()
    expect(editor.content.value.elements.map((item) => item.id)).toEqual(['b'])
    expect(editor.selectedIds.value).toEqual([])
  })

  it('setCanvas_shouldUpdateCanvasSize', () => {
    const editor = loadEditor([])
    editor.setCanvas({ width: 1200 })
    expect(editor.content.value.width).toBe(1200)
    expect(editor.content.value.height).toBe(600)
  })

  it('cancel_shouldRestoreGestureSnapshot', () => {
    const editor = loadEditor([element({ id: 'a', x: 10 })])
    editor.select(['a'])
    editor.begin()
    editor.translate(20, 0)
    editor.cancel()
    expect(editor.content.value.elements[0]?.x).toBe(10)
  })

  it('duplicateSelected_shouldSelectClonesAndSupportUndo', () => {
    const editor = loadEditor([element({ id: 'a', x: 10 })])
    editor.select(['a'])
    editor.duplicateSelected()
    expect(editor.content.value.elements).toHaveLength(2)
    expect(editor.selectedIds.value).toEqual(['el-1'])
    editor.undo()
    expect(editor.content.value.elements).toHaveLength(1)
  })

  it('reorder_shouldChangeLayerOrder', () => {
    const editor = loadEditor([
      element({ id: 'a' }),
      element({ id: 'b' }),
      element({ id: 'c' }),
    ])
    editor.select(['a'])
    editor.reorder('front')
    expect(editor.content.value.elements.map((item) => item.id)).toEqual(['b', 'c', 'a'])
    editor.undo()
    expect(editor.content.value.elements.map((item) => item.id)).toEqual(['a', 'b', 'c'])
  })

  it('nudge_shouldMoveSelectionAsSingleHistoryEntry', () => {
    const editor = loadEditor([element({ id: 'a', x: 10, y: 10 })])
    editor.select(['a'])
    editor.nudge(1, 0)
    editor.nudge(1, 0)
    expect(editor.content.value.elements[0]?.x).toBe(12)
    editor.undo()
    expect(editor.content.value.elements[0]?.x).toBe(11)
  })

  it('selectAll_shouldSelectEveryElement', () => {
    const editor = loadEditor([element({ id: 'a' }), element({ id: 'b' })])
    editor.selectAll()
    expect(editor.selectedIds.value.sort()).toEqual(['a', 'b'])
  })
})
