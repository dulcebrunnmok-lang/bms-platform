import { describe, expect, it } from 'vitest'

import type { TimeSeriesResult } from '@/api/realtime'

import { buildChartOption, resolveTimeRange } from './history'

describe('resolveTimeRange', () => {
  it('range_whenOneHour_shouldSpanThreeMillionSixHundredThousandMs', () => {
    const range = resolveTimeRange('1h', 10_000_000)

    expect(range.to).toBe(10_000_000)
    expect(range.from).toBe(10_000_000 - 3_600_000)
  })

  it('range_whenThirtyDays_shouldSpanThirtyDays', () => {
    const range = resolveTimeRange('30d', 0)

    expect(range.from).toBe(-30 * 24 * 3_600_000)
  })
})

describe('buildChartOption', () => {
  const result: TimeSeriesResult = {
    resolution: '15m',
    series: [
      {
        pointId: '100',
        unit: 'degC',
        data: [
          [1735689600000, 23.4, 0],
          [1735689700000, null, 2],
        ],
      },
      { pointId: '101', data: [[1735689600000, 45.1, 0]] },
    ],
  }

  it('option_whenMultipleSeries_shouldOverlayLinesWithNames', () => {
    const option = buildChartOption(result, { '100': '送风温度' })

    const series = option.series as { name: string; type: string; data: unknown[] }[]
    expect(series).toHaveLength(2)
    expect(series[0].name).toBe('送风温度')
    expect(series[0].type).toBe('line')
    expect(series[0].data[0]).toEqual([1735689600000, 23.4])
    expect(series[1].name).toBe('101')
  })

  it('option_whenNoSeries_shouldReturnEmptySeries', () => {
    const option = buildChartOption({ resolution: 'RAW', series: [] })

    expect(option.series).toEqual([])
  })
})
