import type { SymbolDefinition } from '@/api/graphics'

/** 预处理后的图元：内联标记 + 原始坐标系尺寸（用于缩放到位）。 */
export interface PreparedSymbol {
  markup: string
  width: number
  height: number
}

const DEFAULT_SIZE = 100

/**
 * 图元库的 svg 允许两种写法：完整 {@code <svg viewBox="…">…</svg>} 或内联标记。
 *
 * <p>渲染时统一取内部标记，按 viewBox（缺省 0 0 100 100）缩放到图元的
 * width/height，因此图元作者只需要在 100×100 的画布里作画。
 */
export function prepareSymbol(svg: string | undefined): PreparedSymbol | null {
  if (svg == null || svg.trim() === '') {
    return null
  }
  const trimmed = svg.trim()
  const full = /^<svg\b([^>]*)>([\s\S]*)<\/svg>$/i.exec(trimmed)
  if (full == null) {
    return { markup: trimmed, width: DEFAULT_SIZE, height: DEFAULT_SIZE }
  }
  const viewBox = /viewBox\s*=\s*["']([^"']+)["']/i.exec(full[1] ?? '')
  const size = parseViewBox(viewBox?.[1])
  return { markup: (full[2] ?? '').trim(), width: size.width, height: size.height }
}

function parseViewBox(raw: string | undefined): { width: number; height: number } {
  if (raw == null) {
    return { width: DEFAULT_SIZE, height: DEFAULT_SIZE }
  }
  const parts = raw
    .trim()
    .split(/[\s,]+/)
    .map((item) => Number(item))
  const width = parts[2]
  const height = parts[3]
  if (
    parts.length !== 4 ||
    !Number.isFinite(width) ||
    !Number.isFinite(height) ||
    width <= 0 ||
    height <= 0
  ) {
    return { width: DEFAULT_SIZE, height: DEFAULT_SIZE }
  }
  return { width, height }
}

/** 图元库列表 → 按 code 索引的渲染素材。 */
export function prepareSymbols(list: SymbolDefinition[]): Record<string, PreparedSymbol> {
  const result: Record<string, PreparedSymbol> = {}
  for (const item of list) {
    const prepared = prepareSymbol(item.svg)
    if (prepared != null) {
      result[item.code] = prepared
    }
  }
  return result
}
