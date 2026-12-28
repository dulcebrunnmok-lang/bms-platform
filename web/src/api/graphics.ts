import { ApiError, apiRequest } from './http'
import { getAccessToken, getProjectId } from './session'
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

export interface UploadedFile {
  fileId: string
  url?: string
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

function authHeaders(): Record<string, string> {
  const headers: Record<string, string> = {}
  const token = getAccessToken()
  if (token != null) {
    headers.Authorization = `Bearer ${token}`
  }
  const project = getProjectId()
  if (project != null) {
    headers['X-Project-Id'] = project
  }
  return headers
}

/**
 * 以 Blob URL 加载受保护的文件（平面图背景）。
 *
 * <p>文件下载接口要求 Bearer 与 X-Project-Id，{@code <image href>} 无法携带请求头，
 * 因此先用 fetch 取回 Blob 再交给浏览器渲染；调用方负责在卸载时 revoke。
 */
export async function fileObjectUrl(fileId: string): Promise<string | null> {
  const response = await fetch(fileUrl(fileId), {
    headers: authHeaders(),
    credentials: 'include',
  })
  if (!response.ok) {
    return null
  }
  return URL.createObjectURL(await response.blob())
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

  /** 删除画面；引用该画面的导航图元会失效。 */
  remove(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/graphics/${id}`, { method: 'DELETE' })
  },

  /** 导入内置模板画面（空调箱、新风机、冷站总图），已存在时不覆盖。 */
  initBuiltinTemplates(): Promise<Graphic[]> {
    return apiRequest<Graphic[]>('/api/v1/graphics/builtin-templates', { method: 'POST' })
  },

  /** 上传平面图 / 图片，返回文件 ID（files.yaml POST /files）。 */
  async uploadFile(file: File): Promise<UploadedFile> {
    const form = new FormData()
    form.append('file', file)
    const response = await fetch(`${API_BASE}/api/v1/files`, {
      method: 'POST',
      headers: authHeaders(),
      credentials: 'include',
      body: form,
    })
    if (!response.ok) {
      throw await ApiError.fromResponse(response)
    }
    return (await response.json()) as UploadedFile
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
