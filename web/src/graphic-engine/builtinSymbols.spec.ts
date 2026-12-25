import { describe, expect, it } from 'vitest'

import { BUILTIN_SYMBOLS, mergeSymbols } from './builtinSymbols'
import { prepareSymbol, prepareSymbols } from './symbols'

describe('builtin symbols', () => {
  it('codes_shouldBeUnique', () => {
    const codes = BUILTIN_SYMBOLS.map((item) => item.code)
    expect(new Set(codes).size).toBe(codes.length)
  })

  it('everySvg_shouldBeRenderableIn100x100', () => {
    const prepared = prepareSymbols(BUILTIN_SYMBOLS)
    expect(Object.keys(prepared)).toHaveLength(BUILTIN_SYMBOLS.length)
    for (const item of BUILTIN_SYMBOLS) {
      const symbol = prepareSymbol(item.svg)
      expect(symbol?.markup.length ?? 0).toBeGreaterThan(0)
      expect(symbol?.width).toBe(100)
      expect(symbol?.height).toBe(100)
    }
  })

  it('mergeSymbols_whenProjectOverridesCode_shouldKeepProjectVersion', () => {
    const project = {
      id: '1',
      code: 'fan',
      name: '项目风机',
      svg: '<svg viewBox="0 0 10 10"><circle cx="5" cy="5" r="4"/></svg>',
    }
    const merged = mergeSymbols([project])
    expect(merged.filter((item) => item.code === 'fan')).toHaveLength(1)
    expect(merged.find((item) => item.code === 'fan')?.name).toBe('项目风机')
    expect(merged.some((item) => item.code === 'pump')).toBe(true)
    expect(merged).toHaveLength(BUILTIN_SYMBOLS.length)
  })
})
