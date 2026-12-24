import { afterEach, describe, expect, it, vi } from 'vitest'

import { ApiError, apiRequest } from './http'
import {
  registerRefreshHandler,
  setAccessToken,
  setProjectId,
} from './session'

function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: '',
    json: async () => body,
    text: async () => JSON.stringify(body),
  } as unknown as Response
}

afterEach(() => {
  vi.unstubAllGlobals()
  registerRefreshHandler(null)
  setAccessToken(null)
  setProjectId(null)
})

describe('apiRequest', () => {
  it('request_whenLoggedIn_shouldAttachTokenAndProjectHeaders', async () => {
    setAccessToken('token-1')
    setProjectId('9')
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ id: '1' }))
    vi.stubGlobal('fetch', fetchMock)

    await apiRequest('/api/v1/me')

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/me')
    expect(init.headers).toMatchObject({
      Authorization: 'Bearer token-1',
      'X-Project-Id': '9',
    })
  })

  it('request_whenQueryProvided_shouldSkipEmptyValues', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ items: [] }))
    vi.stubGlobal('fetch', fetchMock)

    await apiRequest('/api/v1/points', {
      query: { spaceId: '1', size: 200, markers: undefined, writable: null },
    })

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/points?spaceId=1&size=200')
  })

  it('request_whenUnauthorized_shouldRefreshOnceAndReplay', async () => {
    setAccessToken('expired')
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(jsonResponse({}, 401))
      .mockResolvedValueOnce(jsonResponse({ id: '1' }))
    vi.stubGlobal('fetch', fetchMock)
    const refresh = vi.fn().mockResolvedValue(true)
    registerRefreshHandler(refresh)

    const result = await apiRequest<{ id: string }>('/api/v1/me')

    expect(result).toEqual({ id: '1' })
    expect(refresh).toHaveBeenCalledTimes(1)
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('request_whenRefreshRejected_shouldThrowOriginalApiError', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ title: '未登录' }, 401))
    vi.stubGlobal('fetch', fetchMock)
    registerRefreshHandler(async () => false)

    await expect(apiRequest('/api/v1/me')).rejects.toBeInstanceOf(ApiError)
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('request_whenProblemDetails_shouldCarryCodeAndTraceId', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      jsonResponse(
        {
          title: '控制请求被拒绝',
          status: 422,
          code: 'CTL-004',
          detail: '目标值 35 超出允许范围 [16, 30]',
          traceId: 'trace-1',
        },
        422,
      ),
    )
    vi.stubGlobal('fetch', fetchMock)

    try {
      await apiRequest('/api/v1/control/commands', { method: 'POST', body: {} })
      expect.unreachable('应该抛出 ApiError')
    } catch (error) {
      expect(error).toBeInstanceOf(ApiError)
      const apiError = error as ApiError
      expect(apiError.status).toBe(422)
      expect(apiError.code).toBe('CTL-004')
      expect(apiError.traceId).toBe('trace-1')
      expect(apiError.message).toContain('超出允许范围')
    }
  })
})
