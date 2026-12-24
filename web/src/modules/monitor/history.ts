import type { EChartsOption } from 'echarts'

import type { TimeSeriesResult } from '@/api/realtime'

export type TimeRangeKey = '1h' | '24h' | '7d' | '30d'

export const TIME_RANGE_OPTIONS: { key: TimeRangeKey; label: string }[] = [
  { key: '1h', label: '近 1 小时' },
  { key: '24h', label: '近 24 小时' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
]

const HOUR_MS = 3_600_000

const RANGE_MS: Record<TimeRangeKey, number> = {
  '1h': HOUR_MS,
  '24h': 24 * HOUR_MS,
  '7d': 7 * 24 * HOUR_MS,
  '30d': 30 * 24 * HOUR_MS,
}

export interface TimeRange {
  from: number
  to: number
}

/** 时间范围切换：以当前时刻为终点。 */
export function resolveTimeRange(key: TimeRangeKey, now: number = Date.now()): TimeRange {
  return { from: now - RANGE_MS[key], to: now }
}

/** 多点叠加曲线：每个点位一条折线，横轴为时间。 */
export function buildChartOption(
  result: TimeSeriesResult,
  pointNames: Record<string, string> = {},
): EChartsOption {
  const series = result.series.map((item) => ({
    name: pointNames[item.pointId] ?? item.pointId,
    type: 'line' as const,
    showSymbol: false,
    connectNulls: false,
    emphasis: { focus: 'series' as const },
    data: item.data.map((point) => [point[0], point[1]]),
  }))
  return {
    tooltip: { trigger: 'axis' },
    legend: { type: 'scroll', top: 0 },
    grid: { left: 56, right: 24, top: 40, bottom: 48 },
    xAxis: { type: 'time' },
    yAxis: { type: 'value', scale: true },
    series,
  }
}
