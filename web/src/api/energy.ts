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

/** 计量表新建/编辑请求（energy.yaml MeterRequest）。 */
export interface EnergyMeterDraft {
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
  version?: number | null
}

/** 倍率历史（CT/PT 变更记录）。 */
export interface EnergyMeterRatio {
  id: string
  meterId: string
  ctRatio?: number | null
  ptRatio?: number | null
  multiplier: number
  effectiveFrom: string
  effectiveTo?: string | null
  reason: string
  operatorId?: string | null
}

export interface EnergyMeterRatioDraft {
  ctRatio?: number | null
  ptRatio?: number | null
  multiplier: number
  effectiveFrom: string
  reason: string
}

/** 能耗费率（按能源类型 + 生效区间）。 */
export interface EnergyTariff {
  id: string
  energyType: EnergyType
  price: number
  currency: string
  effectiveFrom: string
  effectiveTo?: string | null
  note?: string | null
  createdBy?: string | null
}

export interface EnergyTariffDraft {
  energyType: EnergyType
  price: number
  currency?: string
  effectiveFrom: string
  effectiveTo?: string | null
  note?: string | null
}

export interface EnergyBillRow {
  meterId: string
  code: string
  name: string
  energyType: EnergyType
  unit: string
  usage: number
  price?: number | null
  amount?: number | null
}

export interface EnergyBillTotal {
  energyType: EnergyType
  unit: string
  usage: number
  amount: number
}

export interface EnergyBill {
  month: string
  rows: EnergyBillRow[]
  totals: EnergyBillTotal[]
  missingTariffMeters: string[]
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

  /** 建档新计量表：创建类接口必须携带幂等键。 */
  createMeter(draft: EnergyMeterDraft): Promise<EnergyMeter> {
    return apiRequest<EnergyMeter>('/api/v1/meters', {
      method: 'POST',
      body: draft,
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    })
  },

  updateMeter(id: string, draft: EnergyMeterDraft): Promise<EnergyMeter> {
    return apiRequest<EnergyMeter>(`/api/v1/meters/${id}`, { method: 'PUT', body: draft })
  },

  meterRatios(id: string): Promise<EnergyMeterRatio[]> {
    return apiRequest<EnergyMeterRatio[]>(`/api/v1/meters/${id}/ratios`)
  },

  addMeterRatio(id: string, draft: EnergyMeterRatioDraft): Promise<EnergyMeterRatio> {
    return apiRequest<EnergyMeterRatio>(`/api/v1/meters/${id}/ratios`, {
      method: 'POST',
      body: draft,
    })
  },

  tariffs(energyType?: EnergyType): Promise<EnergyTariff[]> {
    return apiRequest<EnergyTariff[]>('/api/v1/tariffs', { query: { energyType } })
  },

  createTariff(draft: EnergyTariffDraft): Promise<EnergyTariff> {
    return apiRequest<EnergyTariff>('/api/v1/tariffs', { method: 'POST', body: draft })
  },

  updateTariff(id: string, draft: EnergyTariffDraft): Promise<EnergyTariff> {
    return apiRequest<EnergyTariff>(`/api/v1/tariffs/${id}`, { method: 'PUT', body: draft })
  },

  bill(month: string): Promise<EnergyBill> {
    return apiRequest<EnergyBill>('/api/v1/bills', { query: { month } })
  },

  categories(): Promise<EnergyCategory[]> {
    return apiRequest<EnergyCategory[]>('/api/v1/energy-categories')
  },

  tenants(): Promise<EnergyTenant[]> {
    return apiRequest<EnergyTenant[]>('/api/v1/tenants')
  },
}

/** 幂等键：优先用浏览器原生 UUID，旧环境退回时间戳 + 随机数。 */
function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`
}
