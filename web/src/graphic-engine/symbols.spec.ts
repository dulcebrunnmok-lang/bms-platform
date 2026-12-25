import { describe, expect, it } from 'vitest'

import { prepareSymbol, prepareSymbols } from './symbols'

describe('graphic symbols', () => {
  it('prepareSymbol_whenFullSvg_shouldStripWrapperAndReadViewBox', () => {
    const prepared = prepareSymbol('<svg viewBox="0 0 24 12"><rect width="24" height="12" /></svg>')
    expect(prepared).toEqual({ markup: '<rect width="24" height="12" />', width: 24, height: 12 })
  })

  it('prepareSymbol_whenInnerMarkup_shouldUseDefaultCoordinateSystem', () => {
    expect(prepareSymbol('<circle cx="50" cy="50" r="20" />')).toEqual({
      markup: '<circle cx="50" cy="50" r="20" />',
      width: 100,
      height: 100,
    })
  })

  it('prepareSymbol_whenSvgWithoutViewBox_shouldFallbackToDefaultSize', () => {
    const prepared = prepareSymbol('<svg><path d="M0 0" /></svg>')
    expect(prepared).toMatchObject({ width: 100, height: 100 })
  })

  it('prepareSymbol_whenEmpty_shouldReturnNull', () => {
    expect(prepareSymbol('   ')).toBeNull()
    expect(prepareSymbol(undefined)).toBeNull()
  })

  it('prepareSymbols_shouldIndexByCode', () => {
    const symbols = prepareSymbols([
      { id: '1', code: 'fan', name: '风机', svg: '<svg viewBox="0 0 10 10"><rect /></svg>' },
      { id: '2', code: 'pump', name: '水泵' },
    ])
    expect(Object.keys(symbols)).toEqual(['fan'])
    expect(symbols['fan']?.width).toBe(10)
  })
})
