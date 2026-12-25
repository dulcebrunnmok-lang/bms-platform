import { apiRequest } from './http'
import type { components as GraphicsComponents } from './generated/graphics'

export type Graphic = GraphicsComponents['schemas']['Graphic']

export type GraphicKind = Graphic['kind']

export type GraphicRuntime = GraphicsComponents['schemas']['GraphicRuntime']

export type SymbolDefinition = GraphicsComponents['schemas']['Symbol']

export interface GraphicPage {
  items: Graphic[]
  total: number
  page: number
  size: number
}

export interface GraphicQuery {
  kind?: GraphicKind | ''
  equipType?: string
  page?: number
  size?: number
}

/** 创建 / 修改画面的请求体（graphics.yaml GraphicUpsert）。 */
export interface GraphicUpsert {
  name: string
  kind: GraphicKind
  equipType?: string | null
  draftContent?: Record<string, unknown>
  version?: number
}

function newIdempotencyKey(): string {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  return `gfx-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

const API_BASE = import.meta.env.VITE_API_BASE ?? ''

/** 画面图片的下载地址（<image> 标签不能走 apiRequest，需要与 API 同源前缀）。 */
export function fileUrl(fileId: string): string {
  return `${API_BASE}/api/v1/files/${fileId}`
}

/** 组态与图元（graphics.yaml M10）：画面列表、运行态解析、图元库。 */
export const graphicApi = {
  list(query: GraphicQuery = {}): Promise<GraphicPage> {
    return apiRequest<GraphicPage>('/api/v1/graphics', {
      query: {
        kind: query.kind,
        equipType: query.equipType,
        page: query.page ?? 1,
        size: query.size ?? 50,
      },
    })
  },

  get(id: string): Promise<Graphic> {
    return apiRequest<Graphic>(`/api/v1/graphics/${id}`)
  },

  create(input: GraphicUpsert): Promise<Graphic> {
    return apiRequest<Graphic>('/api/v1/graphics', {
      method: 'POST',
      body: input,
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    })
  },

  /** 保存草稿；version 用于乐观锁，冲突时服务端返回 422。 */
  update(id: string, input: GraphicUpsert): Promise<Graphic> {
    return apiRequest<Graphic>(`/api/v1/graphics/${id}`, { method: 'PUT', body: input })
  },

  publish(id: string): Promise<Graphic> {
    return apiRequest<Graphic>(`/api/v1/graphics/${id}:publish`, { method: 'POST' })
  },

  /** 运行态只读取已发布内容；模板画面必须传 equipId，由服务端解析语义键。 */
  runtime(id: string, equipId?: string | null): Promise<GraphicRuntime> {
    return apiRequest<GraphicRuntime>(`/api/v1/graphics/${id}/runtime`, {
      query: { equipId },
    })
  },

  symbols(): Promise<SymbolDefinition[]> {
    return apiRequest<SymbolDefinition[]>('/api/v1/symbols')
  },
}
