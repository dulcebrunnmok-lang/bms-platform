import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import GraphicCanvas from './GraphicCanvas.vue'
import { bindElements } from './resolve'
import { elementStates, type LivePointValue } from './state'
import type { GraphicElement, ResolvedBinding } from './types'

function build(count: number) {
  const elements: GraphicElement[] = []
  const bindings: ResolvedBinding[] = []
  const values: Record<string, LivePointValue> = {}
  for (let index = 0; index < count; index += 1) {
    const id = `el-${index}`
    elements.push({
      id,
      type: index % 2 === 0 ? 'TEXT' : 'RECT',
      x: index * 10,
      y: index * 4,
      width: 40,
      height: 20,
      action: { type: 'CONTROL' },
    })
    bindings.push({ elementId: id, property: 'value', pointId: String(index) })
    values[String(index)] = { value: index, quality: 0 }
  }
  const content = { width: 3000, height: 2000, elements }
  const bound = bindElements(content, bindings)
  return { content, bound, states: elementStates(bound, values, false), symbols: {} }
}

describe('GraphicCanvas', () => {
  it(
    'render_when500BoundElements_shouldRenderAllElements',
    () => {
      const wrapper = mount(GraphicCanvas, { props: build(500) })
      expect(wrapper.findAll('.graphic-element')).toHaveLength(500)
    },
    20000,
  )

  it('zoomButton_shouldScaleCanvasTransform', async () => {
    const wrapper = mount(GraphicCanvas, { props: build(1) })
    const buttons = wrapper.findAll('.tool')
    await buttons[0]!.trigger('click')
    expect(wrapper.find('g').attributes('transform')).toContain('scale(1.25)')
  })

  it('click_whenElementClicked_shouldEmitElementClick', async () => {
    const wrapper = mount(GraphicCanvas, { props: build(1) })
    await wrapper.find('.graphic-element').trigger('click')
    expect(wrapper.emitted('element-click')).toHaveLength(1)
  })
})
