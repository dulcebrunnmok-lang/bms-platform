import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it } from 'vitest'

import { useRealtimeStore } from '@/stores/realtime'

import ConnectionStatus from './ConnectionStatus.vue'

describe('ConnectionStatus', () => {
  let pinia: ReturnType<typeof createPinia>

  beforeEach(() => {
    pinia = createPinia()
    setActivePinia(pinia)
  })

  it('render_whenDisconnected_shouldShowCommunicationLost', () => {
    const realtime = useRealtimeStore()
    realtime.setConnection('disconnected', '与服务端的连接已断开')

    const wrapper = mount(ConnectionStatus, { global: { plugins: [pinia] } })

    expect(wrapper.text()).toContain('通讯中断')
    expect(wrapper.classes()).toContain('lost')
    expect(wrapper.attributes('title')).toBe('与服务端的连接已断开')
  })

  it('render_whenConnected_shouldShowOk', () => {
    const realtime = useRealtimeStore()
    realtime.setConnection('connected')

    const wrapper = mount(ConnectionStatus, { global: { plugins: [pinia] } })

    expect(wrapper.text()).toContain('通讯正常')
    expect(wrapper.classes()).toContain('ok')
  })
})
