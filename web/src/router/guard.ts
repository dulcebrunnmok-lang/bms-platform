import type { RouteLocationNormalized } from 'vue-router'

export interface RouteAuth {
  isAuthenticated: boolean
  user: unknown
  bootstrap(): Promise<boolean>
  hasPermission(code: string): boolean
}

export type GuardResult = true | { name: string; query?: Record<string, string> }

/**
 * 权限路由守卫（dev-conventions 5、api-design 第 2 节）：
 * 未登录先尝试用 Refresh Token 恢复会话；已登录但缺少 meta.permission 时进入 403。
 */
export async function resolveNavigation(
  to: RouteLocationNormalized,
  auth: RouteAuth,
): Promise<GuardResult> {
  if (to.meta.public === true) {
    if (to.name === 'login' && auth.isAuthenticated && auth.user != null) {
      return { name: 'monitor' }
    }
    return true
  }
  if (!auth.isAuthenticated || auth.user == null) {
    const restored = await auth.bootstrap()
    if (!restored) {
      const redirect = to.fullPath === '/' ? undefined : to.fullPath
      return redirect == null ? { name: 'login' } : { name: 'login', query: { redirect } }
    }
  }
  const permission = typeof to.meta.permission === 'string' ? to.meta.permission : null
  if (permission != null && !auth.hasPermission(permission)) {
    return { name: 'forbidden' }
  }
  return true
}
