import { ApiError, apiRequest } from './http'
import { getAccessToken, getProjectId } from './session'

/** 分页响应（PageResult）。 */
export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface SpaceNode {
  id: string
  parentId?: string | null
  type: string
  code: string
  name: string
  path?: string
  depth?: number
  sortNo?: number
  areaM2?: number | null
  usageType?: string | null
  floorNo?: string | null
  markers?: string[]
  tagValues?: Record<string, unknown>
  version?: number
  children?: SpaceNode[]
}

export interface SpaceUpsert {
  type: string
  code: string
  name: string
  parentId?: string | null
  sortNo?: number | null
  areaM2?: number | null
  usageType?: string | null
  floorNo?: string | null
  markers?: string[]
  tagValues?: Record<string, unknown>
  version?: number | null
}

export interface Equipment {
  id: string
  code: string
  name: string
  equipType: string
  templateId?: string | null
  spaceId?: string | null
  parentId?: string | null
  vendor?: string | null
  model?: string | null
  serialNo?: string | null
  ratedPowerKw?: number | null
  installDate?: string | null
  planX?: number | null
  planY?: number | null
  markers?: string[]
  tagValues?: Record<string, unknown> | null
  brickClass?: string | null
  version?: number
}

export interface EquipmentUpsert {
  code: string
  name: string
  equipType: string
  templateId?: string | null
  spaceId: string
  parentId?: string | null
  vendor?: string | null
  model?: string | null
  serialNo?: string | null
  ratedPowerKw?: number | null
  installDate?: string | null
  markers?: string[]
  tagValues?: Record<string, unknown> | null
  version?: number | null
}

export interface Point {
  id: string
  code: string
  name: string
  semanticKey?: string | null
  brickClass?: string | null
  equipId?: string | null
  spaceId?: string | null
  sourceType: string
  valueType: string
  fieldDeviceId?: string | null
  address?: Record<string, unknown> | null
  expression?: string | null
  transform?: Record<string, unknown> | null
  unit?: string | null
  precision?: number | null
  validMin?: number | null
  validMax?: number | null
  enumMap?: Record<string, unknown> | null
  acquireMode?: string | null
  pollS?: number | null
  storeDeadband?: number | null
  heartbeatS?: number | null
  writable?: boolean
  writePolicy?: Record<string, unknown> | null
  markers?: string[]
  tagValues?: Record<string, unknown> | null
  enabled?: boolean
  version?: number | null
}

export type PointUpsert = Omit<Point, 'id'>

export interface EquipTemplate {
  id: string
  equipType: string
  name: string
  markers?: string[]
  pointSpecs?: Record<string, unknown>[]
  version?: number
}

export interface Gateway {
  id: string
  code: string
  name: string
  spaceId?: string | null
  certFingerprint?: string | null
  configVersion?: number
  appliedConfigVersion?: number | null
  swVersion?: string | null
  status?: string | null
  enabled?: boolean
  lastSeenAt?: string | null
  version?: number
}

export interface Channel {
  id: string
  gatewayId: string
  name: string
  protocol: string
  params: Record<string, unknown>
  enabled: boolean
}

export interface FieldDevice {
  id: string
  channelId: string
  name: string
  address: Record<string, unknown>
  vendor?: string | null
  model?: string | null
  defaultPollS?: number | null
  enabled: boolean
}

export interface DiscoveryResult {
  id: string
  reqId: string
  deviceInstance?: number | null
  deviceName?: string | null
  objects?: Record<string, unknown>[]
  adopted: boolean
  discoveredAt?: string | null
}

export interface ImportError {
  row: number
  field: string
  message: string
}

export interface ImportReport {
  importToken: string
  total: number
  validCount: number
  invalidCount: number
  errors: ImportError[]
}

/** 资产配置写操作（space/equipment/point/gateway/channel/field-device）。 */
export const assetAdminApi = {
  // ---- 空间 ----
  createSpace(body: SpaceUpsert): Promise<SpaceNode> {
    return apiRequest<SpaceNode>('/api/v1/spaces', { method: 'POST', body })
  },

  updateSpace(id: string, body: SpaceUpsert): Promise<SpaceNode> {
    return apiRequest<SpaceNode>(`/api/v1/spaces/${id}`, { method: 'PUT', body })
  },

  deleteSpace(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/spaces/${id}`, { method: 'DELETE' })
  },

  // ---- 设备 ----
  createEquipment(body: EquipmentUpsert): Promise<Equipment> {
    return apiRequest<Equipment>('/api/v1/equipments', { method: 'POST', body })
  },

  updateEquipment(id: string, body: EquipmentUpsert): Promise<Equipment> {
    return apiRequest<Equipment>(`/api/v1/equipments/${id}`, { method: 'PUT', body })
  },

  deleteEquipment(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/equipments/${id}`, { method: 'DELETE' })
  },

  createEquipmentFromTemplate(body: {
    templateId: string
    code: string
    name: string
    spaceId: string
    parentId?: string | null
  }): Promise<Equipment> {
    return apiRequest<Equipment>('/api/v1/equipments:from-template', { method: 'POST', body })
  },

  // ---- 点位 ----
  createPoint(body: Partial<PointUpsert>): Promise<Point> {
    return apiRequest<Point>('/api/v1/points', { method: 'POST', body })
  },

  updatePoint(id: string, body: Partial<PointUpsert>): Promise<Point> {
    return apiRequest<Point>(`/api/v1/points/${id}`, { method: 'PUT', body })
  },

  deletePoint(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/points/${id}`, { method: 'DELETE' })
  },

  /** 两阶段导入第一步：上传文件校验。 */
  async validateImport(file: File): Promise<ImportReport> {
    const form = new FormData()
    form.append('file', file)
    const headers: Record<string, string> = {}
    const token = getAccessToken()
    if (token != null) {
      headers.Authorization = `Bearer ${token}`
    }
    const projectId = getProjectId()
    if (projectId != null) {
      headers['X-Project-Id'] = projectId
    }
    const response = await fetch('/api/v1/points:batch-import', {
      method: 'POST',
      headers,
      body: form,
      credentials: 'include',
    })
    if (!response.ok) {
      throw await ApiError.fromResponse(response)
    }
    return (await response.json()) as ImportReport
  },

  /** 两阶段导入第二步：确认提交。 */
  commitImport(importToken: string): Promise<{ taskId: string }> {
    return apiRequest<{ taskId: string }>('/api/v1/points:batch-import-commit', {
      method: 'POST',
      body: { importToken },
    })
  },

  // ---- 网关 / 通道 / 通信设备 ----
  createGateway(body: {
    code: string
    name: string
    spaceId?: string | null
    certFingerprint?: string | null
    enabled?: boolean
    version?: number | null
  }): Promise<Gateway> {
    return apiRequest<Gateway>('/api/v1/gateways', { method: 'POST', body })
  },

  updateGateway(
    id: string,
    body: {
      code: string
      name: string
      spaceId?: string | null
      certFingerprint?: string | null
      enabled?: boolean
      version?: number | null
    },
  ): Promise<Gateway> {
    return apiRequest<Gateway>(`/api/v1/gateways/${id}`, { method: 'PUT', body })
  },

  deleteGateway(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/gateways/${id}`, { method: 'DELETE' })
  },

  createChannel(body: {
    gatewayId: string
    name: string
    protocol: string
    params: Record<string, unknown>
    enabled?: boolean
  }): Promise<Channel> {
    return apiRequest<Channel>('/api/v1/channels', { method: 'POST', body })
  },

  updateChannel(
    id: string,
    body: {
      gatewayId: string
      name: string
      protocol: string
      params: Record<string, unknown>
      enabled?: boolean
    },
  ): Promise<Channel> {
    return apiRequest<Channel>(`/api/v1/channels/${id}`, { method: 'PUT', body })
  },

  deleteChannel(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/channels/${id}`, { method: 'DELETE' })
  },

  createFieldDevice(body: {
    channelId: string
    name: string
    address: Record<string, unknown>
    vendor?: string | null
    model?: string | null
    defaultPollS?: number | null
    enabled?: boolean
  }): Promise<FieldDevice> {
    return apiRequest<FieldDevice>('/api/v1/field-devices', { method: 'POST', body })
  },

  updateFieldDevice(
    id: string,
    body: {
      channelId: string
      name: string
      address: Record<string, unknown>
      vendor?: string | null
      model?: string | null
      defaultPollS?: number | null
      enabled?: boolean
    },
  ): Promise<FieldDevice> {
    return apiRequest<FieldDevice>(`/api/v1/field-devices/${id}`, { method: 'PUT', body })
  },

  deleteFieldDevice(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/field-devices/${id}`, { method: 'DELETE' })
  },

  adoptDiscovery(resultIds: string[], channelId: string): Promise<void> {
    return apiRequest<void>('/api/v1/discovery-results:adopt', {
      method: 'POST',
      body: { resultIds, channelId },
      headers: { 'Idempotency-Key': `adopt-${Date.now().toString(36)}` },
    })
  },
}
