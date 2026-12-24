import { getAccessToken, getProjectId, tryRefreshToken } from './session'

/** RFC 9457 Problem Details（api-design.md 1.2）。 */
export interface ApiProblem {
  type?: string
  title?: string
  status?: number
  code?: string
  detail?: string
  traceId?: string
  errors?: { field?: string; message?: string }[]
}

export class ApiError extends Error {
  readonly status: number

  readonly code?: string

  readonly traceId?: string

  readonly errors: { field?: string; message?: string }[]

  constructor(status: number, problem: ApiProblem) {
    super(problem.detail ?? problem.title ?? `请求失败（HTTP ${status}）`)
    this.name = 'ApiError'
    this.status = status
    this.code = problem.code
    this.traceId = problem.traceId
    this.errors = problem.errors ?? []
  }

  static async fromResponse(response: Response): Promise<ApiError> {
    let problem: ApiProblem = {}
    try {
      problem = (await response.json()) as ApiProblem
    } catch {
      problem = { title: response.statusText }
    }
    return new ApiError(response.status, problem)
  }
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE'

export interface RequestOptions {
  method?: HttpMethod
  body?: unknown
  query?: Record<string, string | number | boolean | null | undefined>
  /** 额外请求头（如控制接口要求的 Idempotency-Key）。 */
  headers?: Record<string, string>
  /** 401 时是否尝试刷新 Token 并重放请求；默认 true。 */
  retryOn401?: boolean
}

const API_BASE = import.meta.env.VITE_API_BASE ?? ''

function buildUrl(path: string, query?: RequestOptions['query']): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value))
    }
  }
  const suffix = search.toString()
  return `${API_BASE}${path}${suffix ? `?${suffix}` : ''}`
}

/**
 * 统一的 JSON 请求：自动携带 Authorization 与 X-Project-Id，
 * 收到 401 时先用 Refresh Token 换新 Access Token 再重放一次。
 */
export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, query, headers: extraHeaders, retryOn401 = true } = options
  const headers: Record<string, string> = { ...(extraHeaders ?? {}) }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const token = getAccessToken()
  if (token != null) {
    headers.Authorization = `Bearer ${token}`
  }
  const project = getProjectId()
  if (project != null) {
    headers['X-Project-Id'] = project
  }
  const response = await fetch(buildUrl(path, query), {
    method,
    headers,
    credentials: 'include',
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (response.status === 401 && retryOn401) {
    const refreshed = await tryRefreshToken()
    if (refreshed) {
      return apiRequest<T>(path, { ...options, retryOn401: false })
    }
  }
  if (!response.ok) {
    throw await ApiError.fromResponse(response)
  }
  if (response.status === 204) {
    return undefined as T
  }
  const text = await response.text()
  return (text === '' ? undefined : JSON.parse(text)) as T
}
