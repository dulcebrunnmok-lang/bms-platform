import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it } from 'vitest'

import { useRealtimeStore } from './realtime'

describe('useRealtimeStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('isCommunicationLost_whenIdle_shouldBeTrue', () => {
    const store = useRealtimeStore()

    expect(store.connection).toBe('idle')
    expect(store.isCommunicationLost).toBe(true)
  })

  it('isCommunicationLost_whenConnected_shouldBeFalse', () => {
    const store = useRealtimeStore()

    store.setConnection('connected')

    expect(store.isCommunicationLost).toBe(false)
  })

  it('mergeValues_whenSamePointPushedTwice_shouldKeepLatestValue', () => {
    const store = useRealtimeStore()

    store.mergeValues([
      { pointId: '100', ts: 1, value: 20, quality: 0 },
      { pointId: '101', ts: 1, value: 30, quality: 0 },
    ])
    store.mergeValues([{ pointId: '100', ts: 2, value: 21, quality: 0 }])

    expect(store.values['100']).toEqual({ pointId: '100', ts: 2, value: 21, quality: 0 })
    expect(store.values['101'].value).toBe(30)
    expect(store.lastMessageAt).toBeGreaterThan(0)
  })

  it('setConnection_whenDisconnected_shouldRecordReason', () => {
    const store = useRealtimeStore()

    store.setConnection('disconnected', '与服务端的连接已断开')

    expect(store.isCommunicationLost).toBe(true)
    expect(store.connectionReason).toBe('与服务端的连接已断开')
  })

  it('reset_shouldClearValuesAndConnection', () => {
    const store = useRealtimeStore()
    store.mergeValues([{ pointId: '100', ts: 1, value: 20, quality: 0 }])
    store.setConnection('connected')

    store.reset()

    expect(store.values).toEqual({})
    expect(store.connection).toBe('idle')
    expect(store.isCommunicationLost).toBe(true)
  })
})
