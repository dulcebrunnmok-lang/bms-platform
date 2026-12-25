import type { components } from './generated/ai'
import { apiRequest } from './http'

export type Anomaly = components['schemas']['Anomaly']

export type AnomalyPage = components['schemas']['AnomalyPage']

export type AnomalyFeedback = 'CONFIRMED' | 'FALSE_POSITIVE'

export const aiApi = {
  listAnomalies(params: {
    from?: string
    to?: string
    feedback?: string
    page?: number
    size?: number
  }): Promise<AnomalyPage> {
    return apiRequest<AnomalyPage>('/api/v1/ai/anomalies', { query: params })
  },

  feedback(id: string, feedback: AnomalyFeedback, note?: string): Promise<Anomaly> {
    return apiRequest<Anomaly>(`/api/v1/ai/anomalies/${id}:feedback`, {
      method: 'POST',
      body: { feedback, note },
    })
  },
}
