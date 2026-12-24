import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it } from 'vitest'

import type { ControlCommand } from '@/api/control'

import { useControlStore } from './control'

function command(id: string, pointId: string, status: ControlCommand['status']): ControlCommand {
  return {
    id,
    pointId,
    targetValue: 22.5,
    source: 'UI',
    requestedBy: '1001',
    status,
  }
}

describe('control store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('track_whenNewerCommandArrives_shouldUpdateLatestForPoint', () => {
    const store = useControlStore()

    store.track(command('100', '9001', 'SENT'))
    store.track(command('101', '9001', 'SUCCESS'))

    expect(store.latestForPoint('9001')?.id).toBe('101')
    expect(store.latestForPoint('9001')?.status).toBe('SUCCESS')
  })

  it('applyStatus_whenPushArrives_shouldOverwriteCommandStatus', () => {
    const store = useControlStore()
    store.track(command('200', '9001', 'SENT'))

    store.applyStatus({ id: '200', pointId: '9001', status: 'TIMEOUT' })

    expect(store.latestForPoint('9001')?.status).toBe('TIMEOUT')
    expect(store.latestForPoint('9001')?.targetValue).toBe(22.5)
  })
})
