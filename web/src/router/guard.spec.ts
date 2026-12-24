import { describe, expect, it, vi } from 'vitest'
import type { RouteLocationNormalized } from 'vue-router'

import { resolveNavigation, type RouteAuth } from './guard'

function route(overrides: Partial<RouteLocationNormalized> = {}): RouteLocationNormalized {
  return {
    name: 'monitor',
    fullPath: '/monitor',
    path: '/monitor',
    meta: {},
    ...overrides,
  } as unknown as RouteLocationNormalized
}

function auth(overrides: Partial<RouteAuth> = {}): RouteAuth {
  return {
    isAuthenticated: true,
    user: { id: '1' },
    bootstrap: vi.fn(async () => true),
    hasPermission: () => true,
    ...overrides,
  }
}

describe('resolveNavigation', () => {
  it('guard_whenPublicRoute_shouldAllow', async () => {
    const result = await resolveNavigation(
      route({ name: 'login', meta: { public: true } }),
      auth({ isAuthenticated: false, user: null }),
    )

    expect(result).toBe(true)
  })

  it('guard_whenLoginAndAuthenticated_shouldRedirectToMonitor', async () => {
    const result = await resolveNavigation(
      route({ name: 'login', meta: { public: true } }),
      auth(),
    )

    expect(result).toEqual({ name: 'monitor' })
  })

  it('guard_whenUnauthenticatedAndBootstrapFails_shouldRedirectToLogin', async () => {
    const result = await resolveNavigation(
      route(),
      auth({ isAuthenticated: false, user: null, bootstrap: vi.fn(async () => false) }),
    )

    expect(result).toEqual({ name: 'login', query: { redirect: '/monitor' } })
  })

  it('guard_whenUnauthenticatedButBootstrapSucceeds_shouldContinue', async () => {
    const bootstrap = vi.fn(async () => true)
    const result = await resolveNavigation(
      route({ meta: { permission: 'rt:value:read' } }),
      auth({ isAuthenticated: false, user: { id: '1' }, bootstrap }),
    )

    expect(result).toBe(true)
    expect(bootstrap).toHaveBeenCalledTimes(1)
  })

  it('guard_whenPermissionMissing_shouldRedirectToForbidden', async () => {
    const result = await resolveNavigation(
      route({ meta: { permission: 'ctl:command:execute' } }),
      auth({ hasPermission: () => false }),
    )

    expect(result).toEqual({ name: 'forbidden' })
  })
})
