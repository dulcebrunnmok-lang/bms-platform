import { describe, expect, it } from 'vitest'

import { nextReconnectDelay, RECONNECT_MAX_MS } from './reconnect'

describe('nextReconnectDelay', () => {
  it('delay_whenFirstAttempt_shouldBeAroundOneSecond', () => {
    expect(nextReconnectDelay(0, () => 0.5)).toBe(1000)
  })

  it('delay_whenAttemptGrows_shouldDouble', () => {
    expect(nextReconnectDelay(1, () => 0.5)).toBe(2000)
    expect(nextReconnectDelay(3, () => 0.5)).toBe(8000)
  })

  it('delay_whenExceedsMax_shouldCapAtThirtySeconds', () => {
    expect(nextReconnectDelay(10, () => 1)).toBe(RECONNECT_MAX_MS)
    expect(nextReconnectDelay(20, () => 1)).toBe(RECONNECT_MAX_MS)
  })

  it('delay_withJitter_shouldStayWithinTwentyPercent', () => {
    const low = nextReconnectDelay(2, () => 0)
    const high = nextReconnectDelay(2, () => 1)
    expect(low).toBe(3200)
    expect(high).toBe(4800)
  })
})
