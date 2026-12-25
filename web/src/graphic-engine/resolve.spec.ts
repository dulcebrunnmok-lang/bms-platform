import { describe, expect, it } from 'vitest'

import {
  actionPointId,
  bindElements,
  collectPointIds,
  elementAction,
  normalizeContent,
} from './resolve'
import type { GraphicContent, GraphicElement, ResolvedBinding } from './types'

function contentWith(elements: GraphicContent['elements']): GraphicContent {
  return { width: 800, height: 600, elements }
}

describe('graphic resolve', () => {
  it('normalizeContent_whenSizeMissing_shouldFallbackToDefaultCanvas', () => {
    const content = normalizeContent({ elements: [] })
    expect(content.width).toBe(1600)
    expect(content.height).toBe(900)
    expect(content.elements).toHaveLength(0)
  })

  it('normalizeContent_whenElementTypeInvalid_shouldDropElement', () => {
    const content = normalizeContent({
      width: 100,
      height: 100,
      elements: [
        { id: 'a', type: 'TEXT' },
        { id: 'b', type: 'UNKNOWN' },
        { type: 'RECT' },
        null,
      ],
    })
    expect(content.elements.map((element) => element.id)).toEqual(['a'])
  })

  it('bindElements_whenPropertyMissing_shouldDefaultToValue', () => {
    const content = contentWith([{ id: 'a', type: 'TEXT' }])
    const bindings = [{ elementId: 'a', pointId: '1' } as ResolvedBinding]
    const bound = bindElements(content, bindings)
    expect(bound[0]?.bindings.value?.pointId).toBe('1')
    expect(bound[0]?.pointIds).toEqual(['1'])
  })

  it('bindElements_whenDuplicateProperty_shouldKeepFirstBinding', () => {
    const content = contentWith([{ id: 'a', type: 'TEXT' }])
    const bound = bindElements(content, [
      { elementId: 'a', property: 'value', pointId: '1' },
      { elementId: 'a', property: 'value', pointId: '2' },
    ])
    expect(bound[0]?.bindings.value?.pointId).toBe('1')
  })

  it('bindElements_whenBindingTargetMissing_shouldIgnore', () => {
    const content = contentWith([{ id: 'a', type: 'TEXT' }])
    const bound = bindElements(content, [{ elementId: 'missing', property: 'value', pointId: '1' }])
    expect(bound[0]?.pointIds).toEqual([])
  })

  it('collectPointIds_shouldDeduplicateAcrossElements', () => {
    const content = contentWith([
      { id: 'a', type: 'RECT' },
      { id: 'b', type: 'RECT' },
    ])
    const bound = bindElements(content, [
      { elementId: 'a', property: 'state', pointId: '7' },
      { elementId: 'b', property: 'value', pointId: '7' },
      { elementId: 'b', property: 'color', pointId: '8' },
    ])
    expect(collectPointIds(bound)).toEqual(['7', '8'])
  })

  it('elementAction_whenTypeUnknown_shouldReturnNull', () => {
    const unsupported = { id: 'a', type: 'RECT', action: { type: 'POPUP' } } as unknown as GraphicElement
    expect(elementAction(unsupported)).toBeNull()
    expect(elementAction({ id: 'a', type: 'RECT' })).toBeNull()
  })

  it('actionPointId_whenActionHasPointId_shouldPreferIt', () => {
    const content = contentWith([
      { id: 'a', type: 'TEXT', action: { type: 'CONTROL', pointId: '9' } },
    ])
    const bound = bindElements(content, [{ elementId: 'a', property: 'value', pointId: '1' }])
    expect(actionPointId(bound[0]!)).toBe('9')
  })

  it('actionPointId_whenActionHasNoPointId_shouldUseFirstBinding', () => {
    const content = contentWith([{ id: 'a', type: 'TEXT', action: { type: 'CONTROL' } }])
    const bound = bindElements(content, [{ elementId: 'a', property: 'value', pointId: '1' }])
    expect(actionPointId(bound[0]!)).toBe('1')
  })
})
