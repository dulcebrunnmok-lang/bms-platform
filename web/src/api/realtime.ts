import { apiRequest } from './http'
import type { components as RealtimeComponents } from './generated/realtime'

export type PointValueTuple = RealtimeComponents['schemas']['PointValueTuple']

export type TimeSeriesQuery = RealtimeComponents['schemas']['TimeSeriesQuery']

export type TimeSeriesResult = RealtimeComponents['schemas']['TimeSeriesResult']

export type TimeSeriesSeries = RealtimeComponents['schemas']['TimeSeriesSeries']

export type Resolution = NonNullable<TimeSeriesQuery['resolution']>

export type Aggregation = NonNullable<TimeSeriesQuery['agg']>

/** 实时值与历史曲线（realtime.yaml）。 */
export const realtimeApi = {
  values(pointIds: string[]): Promise<PointValueTuple[]> {
    return apiRequest<PointValueTuple[]>('/api/v1/rt/values', {
      method: 'POST',
      body: { pointIds },
    })
  },

  query(query: TimeSeriesQuery): Promise<TimeSeriesResult> {
    return apiRequest<TimeSeriesResult>('/api/v1/ts/query', { method: 'POST', body: query })
  },
}
