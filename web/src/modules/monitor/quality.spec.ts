import { describe, expect, it } from 'vitest'

import { decodeQuality } from './quality'

describe('decodeQuality', () => {
  it('decode_whenZero_shouldBeGood', () => {
    expect(decodeQuality(0)).toEqual({ good: true, label: '正常' })
  })

  it('decode_whenCommFail_shouldReportCommunicationFailure', () => {
    const info = decodeQuality(0x0002)

    expect(info.good).toBe(false)
    expect(info.label).toBe('通讯失败')
  })

  it('decode_whenMultipleFlags_shouldJoinLabels', () => {
    const info = decodeQuality(0x0001 | 0x0004)

    expect(info.label).toContain('数据过期')
    expect(info.label).toContain('超出有效范围')
  })

  it('decode_whenUnknownBits_shouldFallbackToHex', () => {
    expect(decodeQuality(0x0400).label).toBe('异常（0x400）')
  })
})
