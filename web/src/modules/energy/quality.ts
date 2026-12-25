import type { EnergyQuality } from '@/api/energy'

export interface QualityMeta {
  label: string
  tone: 'ok' | 'info' | 'warn' | 'danger'
  hint: string
}

/**
 * 质量等级文案（energy-calculation.md 第 7 节）：所有能耗数据都必须带质量标识，
 * INCOMPLETE 需要明显提示。
 */
export const QUALITY_META: Record<EnergyQuality, QualityMeta> = {
  COMPLETE: { label: '完整', tone: 'ok', hint: '数据完整' },
  ESTIMATED: { label: '估算', tone: 'info', hint: '包含按历史曲线补齐的估算数据' },
  MANUAL: { label: '人工', tone: 'warn', hint: '包含人工修正的数据' },
  INCOMPLETE: { label: '不完整', tone: 'danger', hint: '存在缺失数据，统计结果只包含有效部分' },
}

export function qualityMeta(quality: string | null | undefined): QualityMeta {
  if (quality == null) {
    return QUALITY_META.INCOMPLETE
  }
  return QUALITY_META[quality as EnergyQuality] ?? QUALITY_META.INCOMPLETE
}

export function isIncomplete(quality: string | null | undefined): boolean {
  return quality === 'INCOMPLETE'
}

const ORDER: EnergyQuality[] = ['COMPLETE', 'ESTIMATED', 'MANUAL', 'INCOMPLETE']

/** 取最差的质量等级（与后端 EnergyQuality.worst 一致）。 */
export function worstQuality(
  qualities: (string | null | undefined)[],
): EnergyQuality {
  let worst = -1
  for (const quality of qualities) {
    const index = ORDER.indexOf((quality ?? 'INCOMPLETE') as EnergyQuality)
    const normalized = index < 0 ? ORDER.length - 1 : index
    if (normalized > worst) {
      worst = normalized
    }
  }
  return ORDER[Math.max(worst, 0)] ?? 'INCOMPLETE'
}

export interface QualityPromptInput {
  quality: string | null | undefined
  compareIncomplete?: boolean
}

/** 数据质量提示：INCOMPLETE 或对比周期不完整时返回提示文案。 */
export function qualityPrompt(input: QualityPromptInput): string | null {
  if (isIncomplete(input.quality)) {
    return '数据不完整：部分时段缺失，统计只包含有效数据'
  }
  if (input.compareIncomplete === true) {
    return '对比周期数据不完整，同比/环比仅供参考'
  }
  return null
}
