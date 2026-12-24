import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import MonitorHome from './MonitorHome.vue'

describe('MonitorHome', () => {
  it('render_whenMounted_shouldShowTitle', () => {
    const wrapper = mount(MonitorHome)

    expect(wrapper.text()).toContain('实时监控')
  })
})
