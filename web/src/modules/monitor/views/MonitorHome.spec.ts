import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { useRealtimeStore } from '@/stores/realtime'

import MonitorHome from './MonitorHome.vue'

vi.mock('@/api/assets', () => ({
  assetApi: {
    spaceTree: vi.fn(async () => [
      {
        id: '1',
        type: 'SITE',
        code: 'SITE-1',
        name: '一号楼',
        path: '/1/',
        depth: 0,
        children: [],
      },
    ]),
    listEquipments: vi.fn(async () => ({
      items: [
        {
          id: '2',
          code: 'AHU-1',
          name: '空调箱 1',
          equipType: 'AHU',
          spaceId: '1',
        },
      ],
      total: 1,
      page: 1,
      size: 200,
    })),
    listPoints: vi.fn(async () => ({
      items: [
        {
          id: '3',
          code: 'SA-T',
          name: '送风温度',
          sourceType: 'FIELD',
          valueType: 'ANALOG',
          equipId: '2',
          unit: 'degC',
          precision: 1,
          enabled: true,
          writable: false,
        },
      ],
      total: 1,
      page: 1,
      size: 200,
    })),
  },
}))

describe('MonitorHome', () => {
  let pinia: ReturnType<typeof createPinia>

  beforeEach(() => {
    pinia = createPinia()
    setActivePinia(pinia)
  })

  it('render_whenMounted_shouldShowTitleAndSpaceTree', async () => {
    const wrapper = mount(MonitorHome, { global: { plugins: [pinia] } })
    await flushPromises()
    await flushPromises()

    expect(wrapper.text()).toContain('实时监控')
    expect(wrapper.text()).toContain('一号楼')
    expect(wrapper.text()).toContain('空调箱 1')
    expect(wrapper.text()).toContain('送风温度')
  })

  it('render_whenRealtimeDisconnected_shouldMarkValuesAsCommunicationLost', async () => {
    const wrapper = mount(MonitorHome, { global: { plugins: [pinia] } })
    await flushPromises()
    await flushPromises()

    expect(wrapper.text()).toContain('通讯中断：实时值已暂停更新，恢复连接后自动刷新。')
    expect(wrapper.findAll('td').some((cell) => cell.text() === '通讯中断')).toBe(true)
  })

  it('render_whenRealtimeConnected_shouldShowPushedValue', async () => {
    const wrapper = mount(MonitorHome, { global: { plugins: [pinia] } })
    await flushPromises()
    await flushPromises()

    const realtime = useRealtimeStore()
    realtime.setConnection('connected')
    realtime.mergeValues([{ pointId: '3', ts: 1735689600000, value: 23.46, quality: 0 }])
    await flushPromises()

    expect(wrapper.text()).toContain('23.5 degC')
    expect(wrapper.text()).toContain('正常')
  })
})
