import { describe, expect, it } from 'vitest'

import { isIncomplete, qualityMeta, qualityPrompt, worstQuality } from './quality'

describe('energy quality', () => {
  it('qualityMeta_whenIncomplete_shouldUseDangerTone', () => {
    expect(qualityMeta('INCOMPLETE')).toMatchObject({ label: '不完整', tone: 'danger' })
  })

  it('qualityMeta_whenNull_shouldFallbackToIncomplete', () => {
    expect(qualityMeta(null).label).toBe('不完整')
  })

  it('worstQuality_shouldPickMostSevere', () => {
    expect(worstQuality(['COMPLETE', 'ESTIMATED'])).toBe('ESTIMATED')
    expect(worstQuality(['MANUAL', 'INCOMPLETE', 'COMPLETE'])).toBe('INCOMPLETE')
    expect(worstQuality([])).toBe('COMPLETE')
  })

  it('isIncomplete_whenIncomplete_shouldBeTrue', () => {
    expect(isIncomplete('INCOMPLETE')).toBe(true)
    expect(isIncomplete('COMPLETE')).toBe(false)
  })

  it('qualityPrompt_whenIncomplete_shouldExplainMissingData', () => {
    expect(qualityPrompt({ quality: 'INCOMPLETE' })).toContain('数据不完整')
  })

  it('qualityPrompt_whenCompareIncomplete_shouldWarn', () => {
    expect(qualityPrompt({ quality: 'COMPLETE', compareIncomplete: true })).toContain(
      '对比周期数据不完整',
    )
  })

  it('qualityPrompt_whenComplete_shouldBeNull', () => {
    expect(qualityPrompt({ quality: 'COMPLETE', compareIncomplete: false })).toBeNull()
  })
})
