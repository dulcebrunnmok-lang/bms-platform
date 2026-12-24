import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { authApi, type CurrentUser, type Project } from '@/api/auth'
import { registerRefreshHandler, setAccessToken, setProjectId } from '@/api/session'

const TOKEN_KEY = 'bms.accessToken'

const PROJECT_KEY = 'bms.projectId'

function readStoredToken(): string | null {
  try {
    return window.sessionStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

function readStoredProject(): string | null {
  try {
    return window.localStorage.getItem(PROJECT_KEY)
  } catch {
    return null
  }
}

function browserSessionStorage(): Storage | null {
  try {
    return window.sessionStorage
  } catch {
    return null
  }
}

function browserLocalStorage(): Storage | null {
  try {
    return window.localStorage
  } catch {
    return null
  }
}

function writeStorage(storage: Storage | null, key: string, value: string | null): void {
  try {
    if (value == null) {
      storage?.removeItem(key)
    } else {
      storage?.setItem(key, value)
    }
  } catch {
    // 隐私模式下存储不可用时仅保留内存态
  }
}

/**
 * 登录态、权限码与项目上下文（api-design.md 第 2 节）。
 *
 * <p>Access Token 只放内存 + sessionStorage；Refresh Token 由服务端写入 HttpOnly Cookie。
 */
export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(readStoredToken())

  const user = ref<CurrentUser | null>(null)

  const activeProjectId = ref<string | null>(readStoredProject())

  const permissions = computed(() => user.value?.permissions ?? [])

  const projects = computed<Project[]>(() => user.value?.projects ?? [])

  const isAuthenticated = computed(() => accessToken.value != null)

  const activeProject = computed<Project | null>(
    () => projects.value.find((project) => project.id === activeProjectId.value) ?? null,
  )

  let bootstrapPromise: Promise<boolean> | null = null

  let refreshPromise: Promise<boolean> | null = null

  // 初始化请求上下文：页面刷新后 http 层仍需拿到内存中的 Token 与项目
  setAccessToken(accessToken.value)
  setProjectId(activeProjectId.value)

  function applyToken(token: string | null): void {
    accessToken.value = token
    setAccessToken(token)
    writeStorage(browserSessionStorage(), TOKEN_KEY, token)
  }

  function setProject(id: string | null): void {
    activeProjectId.value = id
    setProjectId(id)
    writeStorage(browserLocalStorage(), PROJECT_KEY, id)
  }

  function hasPermission(code: string): boolean {
    return permissions.value.includes(code)
  }

  async function loadMe(): Promise<CurrentUser> {
    const me = await authApi.me()
    user.value = me
    const stillVisible = me.projects.some((project) => project.id === activeProjectId.value)
    if (!stillVisible) {
      setProject(me.projects[0]?.id ?? null)
    }
    return me
  }

  async function login(username: string, password: string): Promise<void> {
    const result = await authApi.login(username, password)
    applyToken(result.accessToken)
    try {
      await loadMe()
    } catch (error) {
      applyToken(null)
      throw error
    }
  }

  /** 刷新 Access Token；并发调用共享同一个请求。 */
  function refreshAccessToken(): Promise<boolean> {
    if (refreshPromise != null) {
      return refreshPromise
    }
    const task = (async () => {
      try {
        const result = await authApi.refresh()
        applyToken(result.accessToken)
        return true
      } catch {
        applyToken(null)
        user.value = null
        return false
      }
    })()
    refreshPromise = task.finally(() => {
      refreshPromise = null
    })
    return refreshPromise
  }

  /** 应用启动 / 路由守卫：恢复登录态并加载用户与可访问项目。 */
  function bootstrap(): Promise<boolean> {
    if (bootstrapPromise != null) {
      return bootstrapPromise
    }
    const task = (async () => {
      if (accessToken.value == null) {
        const refreshed = await refreshAccessToken()
        if (!refreshed) {
          return false
        }
      }
      try {
        await loadMe()
        return true
      } catch {
        applyToken(null)
        user.value = null
        return false
      }
    })()
    bootstrapPromise = task.finally(() => {
      bootstrapPromise = null
    })
    return bootstrapPromise
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } catch {
      // 登出失败也要清理本地登录态
    }
    applyToken(null)
    user.value = null
    setProject(null)
  }

  registerRefreshHandler(refreshAccessToken)

  return {
    accessToken,
    user,
    activeProjectId,
    permissions,
    projects,
    isAuthenticated,
    activeProject,
    hasPermission,
    loadMe,
    login,
    refreshAccessToken,
    bootstrap,
    logout,
    setProject,
  }
})
