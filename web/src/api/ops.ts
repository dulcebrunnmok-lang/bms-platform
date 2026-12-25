import { apiRequest } from './http'
import { getAccessToken, getProjectId } from './session'

export interface GatewayStatus {
  gatewayId: string
  code: string
  name: string
  online: boolean
  lastSeenAt?: string
  appliedConfigVersion?: number
  configVersion?: number
  clockOffsetMs?: number
  backlog?: number
  channels: Record<string, unknown>[]
}

export interface DataQuality {
  totalPoints: number
  stalePoints: number
  commFailPoints: number
  outOfRangePoints?: number
  onlineRate: number
}

export interface ServiceHealth {
  service: string
  status: 'UP' | 'DEGRADED' | 'DOWN'
  version?: string | null
  checkedAt?: string
}

export const opsApi = {
  gateways(online?: boolean): Promise<GatewayStatus[]> {
    return apiRequest<GatewayStatus[]>('/api/v1/ops/gateways', { query: { online } })
  },

  dataQuality(params: { from: string; to: string; gatewayId?: string }): Promise<DataQuality> {
    return apiRequest<DataQuality>('/api/v1/ops/data-quality', { query: params })
  },

  health(): Promise<ServiceHealth[]> {
    return apiRequest<ServiceHealth[]>('/api/v1/ops/health')
  },

  /** 下载 Grafana 看板 JSON（需要 Bearer Token）。 */
  async downloadGrafanaDashboard(): Promise<void> {
    const headers: Record<string, string> = {}
    const token = getAccessToken()
    if (token != null) {
      headers.Authorization = `Bearer ${token}`
    }
    const projectId = getProjectId()
    if (projectId != null) {
      headers['X-Project-Id'] = projectId
    }
    const response = await fetch('/api/v1/ops/grafana-dashboard', { headers })
    if (!response.ok) {
      throw new Error(`下载失败（HTTP ${response.status}）`)
    }
    const blob = await response.blob()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'bms-overview.json'
    link.click()
    URL.revokeObjectURL(url)
  },
}
