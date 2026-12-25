import { describe, expect, it } from 'vitest'

import { bindElements } from './resolve'
import { elementState, elementStates, type LivePointValue } from './state'
import type { GraphicElement, ResolvedBinding } from './types'

function boundWith(element: GraphicElement, bindings: ResolvedBinding[]) {
  const bound = bindElements({ width: 100, height: 100, elements: [element] }, bindings)[0]
  if (bound == null) {
    throw new Error('bound element missing')
  }
  return bound
}

function live(value: number | null, quality = 0): LivePointValue {
  return { value, quality }
}

describe('graphic element state', () => {
  it('elementState_whenValueBound_shouldFormatWithUnitAndPrecision', () => {
    const bound = boundWith(
      { id: 'a', type: 'TEXT', style: { precision: 1, unit: '℃' } },
      [{ elementId: 'a', property: 'value', pointId: '1' }],
    )
    const state = elementState(bound, { '1': live(23.456) }, false)
    expect(state.text).toBe('23.5 ℃')
    expect(state.stale).toBe(false)
  })

  it('elementState_whenTextTemplateBound_shouldReplacePlaceholder', () => {
    const bound = boundWith(
      { id: 'a', type: 'TEXT', text: '送风温度 {value}' },
      [{ elementId: 'a', property: 'value', pointId: '1' }],
    )
    expect(elementState(bound, { '1': live(18) }, false).text).toBe('送风温度 18')
  })

  it('elementState_whenStateBound_shouldApplyStateMapAndColorMap', () => {
    const bound = boundWith(
      {
        id: 'a',
        type: 'RECT',
        style: {
          stateMap: { '0': '停止', '1': '运行' },
          colorMap: { '0': '#94a3b8', '1': '#16a34a' },
        },
      },
      [{ elementId: 'a', property: 'state', pointId: '2' }],
    )
    const state = elementState(bound, { '2': live(1) }, false)
    expect(state.text).toBe('运行')
    expect(state.color).toBe('#16a34a')
  })

  it('elementState_whenColorBound_shouldUseThresholds', () => {
    const bound = boundWith(
      {
        id: 'a',
        type: 'RECT',
        style: {
          thresholds: [
            { max: 26, color: '#16a34a' },
            { max: 30, color: '#f59e0b' },
            { max: 100, color: '#dc2626' },
          ],
        },
      },
      [{ elementId: 'a', property: 'color', pointId: '3' }],
    )
    expect(elementState(bound, { '3': live(28) }, false).color).toBe('#f59e0b')
  })

  it('elementState_whenVisibleBoundZero_shouldHide', () => {
    const bound = boundWith({ id: 'a', type: 'RECT' }, [
      { elementId: 'a', property: 'visible', pointId: '4' },
    ])
    expect(elementState(bound, { '4': live(0) }, false).visible).toBe(false)
    expect(elementState(bound, { '4': live(1) }, false).visible).toBe(true)
  })

  it('elementState_whenLevelBound_shouldComputeRatioFromRange', () => {
    const bound = boundWith(
      { id: 'a', type: 'RECT', style: { range: { min: 0, max: 200 } } },
      [{ elementId: 'a', property: 'level', pointId: '5' }],
    )
    expect(elementState(bound, { '5': live(50) }, false).level).toBe(0.25)
    expect(elementState(bound, { '5': live(400) }, false).level).toBe(1)
  })

  it('elementState_whenFlowBound_shouldSpeedUpWithValue', () => {
    const bound = boundWith({ id: 'a', type: 'LINE' }, [
      { elementId: 'a', property: 'flow', pointId: '6' },
    ])
    const slow = elementState(bound, { '6': live(10) }, false).flowDuration
    const fast = elementState(bound, { '6': live(90) }, false).flowDuration
    expect(slow).not.toBeNull()
    expect(fast).not.toBeNull()
    expect(fast!).toBeLessThan(slow!)
    expect(elementState(bound, { '6': live(0) }, false).flowDuration).toBeNull()
  })

  it('elementState_whenRotationBound_shouldAddBaseRotation', () => {
    const bound = boundWith(
      { id: 'a', type: 'SYMBOL', style: { baseRotation: 10, rotationScale: 2 } },
      [{ elementId: 'a', property: 'rotation', pointId: '7' }],
    )
    expect(elementState(bound, { '7': live(30) }, false).rotation).toBe(70)
  })

  it('elementState_whenCommunicationLost_shouldMarkStaleAndShowDash', () => {
    const bound = boundWith({ id: 'a', type: 'TEXT' }, [
      { elementId: 'a', property: 'value', pointId: '8' },
    ])
    const state = elementState(bound, { '8': live(12) }, true)
    expect(state.stale).toBe(true)
    expect(state.text).toBe('—')
    expect(state.qualityLabel).toBe('通讯中断')
  })

  it('elementState_whenQualityBad_shouldMarkStale', () => {
    const bound = boundWith({ id: 'a', type: 'TEXT' }, [
      { elementId: 'a', property: 'value', pointId: '9' },
    ])
    const state = elementState(bound, { '9': live(12, 0x0002) }, false)
    expect(state.stale).toBe(true)
    expect(state.qualityLabel).toBe('通讯失败')
  })

  it('elementState_whenValueMissing_shouldMarkStale', () => {
    const bound = boundWith({ id: 'a', type: 'TEXT' }, [
      { elementId: 'a', property: 'value', pointId: '10' },
    ])
    expect(elementState(bound, {}, false).stale).toBe(true)
  })

  it('elementStates_when500BoundElements_shouldComputeWithinBudget', () => {
    const elements: GraphicElement[] = []
    const bindings: ResolvedBinding[] = []
    const values: Record<string, LivePointValue> = {}
    for (let index = 0; index < 500; index += 1) {
      const id = `el-${index}`
      elements.push({ id, type: 'TEXT', style: { precision: 1 } })
      bindings.push({ elementId: id, property: 'value', pointId: String(index) })
      values[String(index)] = live(index / 10)
    }
    const bound = bindElements({ width: 2000, height: 1200, elements }, bindings)
    const startedAt = performance.now()
    const states = elementStates(bound, values, false)
    const elapsed = performance.now() - startedAt
    expect(Object.keys(states)).toHaveLength(500)
    // 每次实时推送（500 ms 合并一次）都要重算全画面：一帧内完成才不影响 30 FPS
    expect(elapsed).toBeLessThan(250)
  })
})
