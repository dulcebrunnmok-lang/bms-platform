import { apiRequest } from './http'

export type EnergyType = 'ELEC' | 'WATER' | 'GAS' | 'COOLING' | 'HEATING' | 'STEAM'

export type EnergyDimension = 'PROJECT' | 'SPACE' | 'CATEGORY' | 'TENANT'

export type EnergyGranularity = 'HOUR' | 'DAY' | 'MONTH' | 'YEAR'

export type EnergyQuality = 'COMPLETE' | 'ESTIMATED' | 'MANUAL' | 'INCOMPLETE'

export type EnergyCompare = 'NONE' | 'YOY' | 'MOM'

export interface EnergyQueryRequest {
  dimension: EnergyDimension
  dimensionIds?: string[]
  energyType: EnergyType
  granularity: EnergyGranularity
  from: string
  to: string
  compare?: EnergyCompare
}

export interface EnergyQueryItem {
  dimId: string
  statTime: string
  usage: number
  carbonKg: number
  quality: EnergyQuality
  compareValue?: number | null
  compareRatio?: number | null
  compareIncomplete: boolean
}

export interface EnergyQueryResult {
  unit: string
  items: EnergyQueryItem[]
}

export interface EnergySettlement {
  id: string
  meterId: string
  statDate: string
  usage: number
  quality: EnergyQuality
  validRatio: number
  trace?: Record<string, unknown> | null
  calcVersion: number
  adjusted: boolean
  adjustReason?: string | null
}

export interface EnergySettlementPage {
  items: EnergySettlement[]
  total: number
  page: number
  size: number
}

export interface EnergySettlementQuery {
  meterId?: string
  from?: string
  to?: string
  quality?: EnergyQuality | ''
  page?: number
  size?: number
}

export interface EnergyBalanceItem {
  energyType: EnergyType
  totalUsage: number
  sumOfChildren: number
  lossUsage: number
  lossRate: number
  quality: EnergyQuality
  anomaly: boolean
}

export interface EnergyBalance {
  items: EnergyBalanceItem[]
}

export interface EnergyKpiItem {
  code: string
  name: string
  value: number | null
  unit: string
  quality: EnergyQuality
  note?: string | null
}

export interface EnergyKpi {
  items: EnergyKpiItem[]
}

export interface EnergyCategory {
  code: string
  parentCode?: string | null
  name: string
  energyType?: EnergyType | null
  projectId?: string | null
}

export interface EnergyMeter {
  id: string
  projectId: string
  code: string
  name: string
  meterKind: 'PHYSICAL' | 'VIRTUAL'
  pointId?: string | null
  formula?: string | null
  energyType: EnergyType
  unit: string
  parentId?: string | null
  categoryCode?: string | null
  isBilling: boolean
  rolloverValue?: number | null
  maxHourlyUsage?: number | null
  lossThresholdPct?: number | null
  enabled: boolean
  version: number
}

export interface EnergyMeterNode {
  meter: EnergyMeter
  children: EnergyMeterNode[]
}

export interface EnergyTenant {
  id: string
  code: string
  name: string
  contact?: string | null
  areaM2?: number | null
  spaceIds: string[]
}

/** 能耗（energy.yaml）：查询、日结算、平衡、指标、计量拓扑。 */
export const energyApi = {
  query(request: EnergyQueryRequest): Promise<EnergyQueryResult> {
    return apiRequest<EnergyQueryResult>('/api/v1/energy/query', {
      method: 'POST',
      body: request,
    })
  },

  settlements(query: EnergySettlementQuery = {}): Promise<EnergySettlementPage> {
    return apiRequest<EnergySettlementPage>('/api/v1/energy/settlements', {
      query: {
        meterId: query.meterId,
        from: query.from,
        to: query.to,
        quality: query.quality,
        page: query.page ?? 1,
        size: query.size ?? 20,
      },
    })
  },

  adjustSettlement(id: string, usage: number, reason: string): Promise<EnergySettlement> {
    return apiRequest<EnergySettlement>(`/api/v1/energy/settlements/${id}:adjust`, {
      method: 'POST',
      body: { usage, reason },
    })
  },

  recalculate(body: {
    meterIds?: string[]
    from: string
    to: string
  }): Promise<{ taskId: string }> {
    return apiRequest<{ taskId: string }>('/api/v1/energy/recalc', {
      method: 'POST',
      body,
    })
  },

  balance(from: string, to: string, energyType?: EnergyType): Promise<EnergyBalance> {
    return apiRequest<EnergyBalance>('/api/v1/energy/balance', {
      query: { from, to, energyType },
    })
  },

  kpi(from: string, to: string): Promise<EnergyKpi> {
    return apiRequest<EnergyKpi>('/api/v1/energy/kpi', { query: { from, to } })
  },

  meterTree(): Promise<EnergyMeterNode[]> {
    return apiRequest<EnergyMeterNode[]>('/api/v1/meters/tree')
  },

  categories(): Promise<EnergyCategory[]> {
    return apiRequest<EnergyCategory[]>('/api/v1/energy-categories')
  },

  tenants(): Promise<EnergyTenant[]> {
    return apiRequest<EnergyTenant[]>('/api/v1/tenants')
  },
}
