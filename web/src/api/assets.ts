import { apiRequest } from './http'
import type { components as AssetsComponents } from './generated/assets'

export type SpaceNode = AssetsComponents['schemas']['SpaceNode']

export type Equipment = AssetsComponents['schemas']['Equipment']

export type Point = AssetsComponents['schemas']['Point']

export interface DiscoveryResult {
  id: string
  reqId: string
  deviceInstance: number
  deviceName?: string
  objects?: Record<string, unknown>[]
  adopted: boolean
  discoveredAt?: string
}

export type Gateway = AssetsComponents['schemas']['Gateway']

export type Channel = AssetsComponents['schemas']['Channel']

export type FieldDevice = AssetsComponents['schemas']['FieldDevice']

/** 网关配置版本与已生效版本（领域不变量 9）。 */
export interface GatewayConfigStatus {
  gatewayId: string
  configVersion: number
  /** 网关尚未确认过任何配置时为空。 */
  appliedConfigVersion: number | null
  consistent: boolean
  lastAppliedAt?: string | null
}

export type EquipTemplate = AssetsComponents['schemas']['EquipTemplate']

export type TagDef = AssetsComponents['schemas']['TagDef']

export type UnitDef = AssetsComponents['schemas']['UnitDef']

export interface Page<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface PointQuery {
  keyword?: string
  spaceId?: string
  equipType?: string
  markers?: string
  semanticKey?: string
  gatewayId?: string
  writable?: boolean
  page?: number
  size?: number
}

/** 资产与语义（assets.yaml）。 */
export const assetApi = {
  spaceTree(spaceId?: string): Promise<SpaceNode[]> {
    return apiRequest<SpaceNode[]>('/api/v1/spaces/tree', { query: { spaceId } })
  },

  listEquipments(params: {
    keyword?: string
    spaceId?: string
    equipType?: string
    page?: number
    size?: number
  }): Promise<Page<Equipment>> {
    return apiRequest<Page<Equipment>>('/api/v1/equipments', {
      query: {
        keyword: params.keyword,
        spaceId: params.spaceId,
        equipType: params.equipType,
        page: params.page ?? 1,
        size: params.size ?? 200,
      },
    })
  },

  listPoints(params: PointQuery): Promise<Page<Point>> {
    return apiRequest<Page<Point>>('/api/v1/points', {
      query: {
        keyword: params.keyword,
        spaceId: params.spaceId,
        equipType: params.equipType,
        markers: params.markers,
        semanticKey: params.semanticKey,
        gatewayId: params.gatewayId,
        writable: params.writable,
        page: params.page ?? 1,
        size: params.size ?? 200,
      },
    })
  },

  getEquipment(id: string): Promise<Equipment> {
    return apiRequest<Equipment>(`/api/v1/equipments/${id}`)
  },

  getPoint(id: string): Promise<Point> {
    return apiRequest<Point>(`/api/v1/points/${id}`)
  },

  listTagDefs(appliesTo = 'POINT'): Promise<TagDef[]> {
    return apiRequest<TagDef[]>('/api/v1/tag-defs', { query: { appliesTo } })
  },

  listUnits(): Promise<UnitDef[]> {
    return apiRequest<UnitDef[]>('/api/v1/units')
  },

  /** 设备模板字典（用于模板画面的语义键提示）。 */
  listEquipTemplates(equipType?: string): Promise<EquipTemplate[]> {
    return apiRequest<EquipTemplate[]>('/api/v1/equip-templates', { query: { equipType } })
  },

  async listGateways(): Promise<Gateway[]> {
    const page = await apiRequest<Page<Gateway>>('/api/v1/gateways', {
      query: { page: 1, size: 200 },
    })
    return page.items
  },

  listChannels(gatewayId: string): Promise<Channel[]> {
    return apiRequest<Channel[]>('/api/v1/channels', { query: { gatewayId } })
  },

  /** 配置版本 vs 网关已生效版本，用于提示“配置待生效”。 */
  getGatewayConfigStatus(gatewayId: string): Promise<GatewayConfigStatus> {
    return apiRequest<GatewayConfigStatus>(`/api/v1/gateways/${gatewayId}/config-status`)
  },

  listFieldDevices(channelId?: string): Promise<FieldDevice[]> {
    return apiRequest<FieldDevice[]>('/api/v1/field-devices', { query: { channelId } })
  },

  /** 设备自动发现结果（暂存区）。 */
  listDiscoveryResults(gatewayId?: string): Promise<DiscoveryResult[]> {
    return apiRequest<DiscoveryResult[]>('/api/v1/discovery-results', { query: { gatewayId } })
  },

  /** 人工采纳发现结果：生成通信设备与点位。 */
  adoptDiscoveryResults(
    resultIds: string[],
    channelId: string,
  ): Promise<{ fieldDeviceIds: string[]; pointIds: string[] }> {
    return apiRequest<{ fieldDeviceIds: string[]; pointIds: string[] }>(
      '/api/v1/discovery-results:adopt',
      {
        method: 'POST',
        body: { resultIds, channelId },
        headers: { 'Idempotency-Key': `adopt-${Date.now().toString(36)}` },
      },
    )
  },
}
