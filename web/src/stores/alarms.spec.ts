import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import type { AlarmEventItem } from '@/api/alarm'

vi.mock('@/api/alarm', () => ({
  alarmApi: {
    active: vi.fn(),
    ack: vi.fn(),
    close: vi.fn(),
    batchAck: vi.fn(),
  },
}))

import { alarmApi } from '@/api/alarm'

import { useAlarmStore } from './alarms'

const alarmApiMock = vi.mocked(alarmApi)

function event(overrides: Partial<AlarmEventItem> = {}): AlarmEventItem {
  return {
    id: '3001',
    ruleId: '1',
    pointId: '100',
    level: 2,
    status: 'ACTIVE_UNACK',
    triggeredAt: '2026-12-24T12:00:00Z',
    ruleName: '送风温度过高',
    pointName: 'SAT-1',
    ...overrides,
  }
}

describe('alarm store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    if (globalThis.localStorage != null) {
      globalThis.localStorage.clear()
    }
    vi.clearAllMocks()
  })

  it('onPushed_whenNewAlarm_shouldInsertAtFront', () => {
    const store = useAlarmStore()
    store.active = [event({ id: '3000', level: 3 })]

    store.onPushed({
      t: 'alarm',
      event: {
        id: '3001',
        projectId: '1',
        ruleId: '1',
        pointId: '100',
        level: 1,
        status: 'ACTIVE_UNACK',
        triggeredAt: '2026-12-24T12:01:00Z',
      },
    })

    expect(store.active[0]?.id).toBe('3001')
    expect(store.unackedCount).toBe(2)
    expect(store.sorted[0]?.level).toBe(1)
  })

  it('ack_whenClearedUnack_shouldRemoveFromActiveList', async () => {
    const store = useAlarmStore()
    store.active = [event()]
    alarmApiMock.ack.mockResolvedValue(event({ status: 'CLOSED' }))

    await store.ack('3001')

    expect(alarmApiMock.ack).toHaveBeenCalledWith('3001', undefined)
    expect(store.active).toHaveLength(0)
  })

  it('batchAck_whenSelected_shouldSendIdsAndReload', async () => {
    const store = useAlarmStore()
    store.active = [event()]
    store.setSelected(['3001', '3002'])
    alarmApiMock.batchAck.mockResolvedValue({ succeeded: 2, failed: 0 })
    alarmApiMock.active.mockResolvedValue([])

    const succeeded = await store.batchAck('批量确认')

    expect(succeeded).toBe(2)
    expect(alarmApiMock.batchAck).toHaveBeenCalledWith(['3001', '3002'], '批量确认')
    expect(store.selectedIds).toEqual([])
    expect(store.active).toEqual([])
  })

  it('setSoundEnabled_shouldPersistPreference', () => {
    const store = useAlarmStore()

    store.setSoundEnabled(false)

    expect(store.soundEnabled).toBe(false)
    if (globalThis.localStorage != null) {
      expect(globalThis.localStorage.getItem('bms.alarm.sound')).toBe('0')
    }
  })
})
