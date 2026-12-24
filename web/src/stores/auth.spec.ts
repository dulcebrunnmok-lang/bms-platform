import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi, type CurrentUser } from '@/api/auth'

import { useAuthStore } from './auth'

vi.mock('@/api/auth', () => ({
  authApi: {
    login: vi.fn(),
    refresh: vi.fn(),
    logout: vi.fn(),
    me: vi.fn(),
  },
}))

const currentUser: CurrentUser = {
  id: '1',
  username: 'operator',
  displayName: '值班员',
  permissions: ['rt:value:read', 'ast:point:read'],
  projects: [
    { id: '9', code: 'P9', name: '一号项目' },
    { id: '10', code: 'P10', name: '二号项目' },
  ],
}

/** Node 26 的实验性 localStorage 会遮蔽 jsdom 实现，这里补一个内存实现。 */
function ensureLocalStorage(): Storage {
  if (window.localStorage != null) {
    return window.localStorage
  }
  const map = new Map<string, string>()
  const storage: Storage = {
    get length() {
      return map.size
    },
    clear: () => map.clear(),
    getItem: (key: string) => map.get(key) ?? null,
    key: (index: number) => [...map.keys()][index] ?? null,
    removeItem: (key: string) => {
      map.delete(key)
    },
    setItem: (key: string, value: string) => {
      map.set(key, value)
    },
  }
  Object.defineProperty(window, 'localStorage', { value: storage, configurable: true })
  return storage
}

describe('useAuthStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    window.sessionStorage.clear()
    ensureLocalStorage().clear()
    vi.clearAllMocks()
  })

  it('login_whenSucceeded_shouldStoreTokenAndFirstProject', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ accessToken: 'token-1', expiresIn: 1800 })
    vi.mocked(authApi.me).mockResolvedValue(currentUser)
    const store = useAuthStore()

    await store.login('operator', 'secret-123456')

    expect(store.isAuthenticated).toBe(true)
    expect(store.activeProjectId).toBe('9')
    expect(store.hasPermission('rt:value:read')).toBe(true)
    expect(window.sessionStorage.getItem('bms.accessToken')).toBe('token-1')
    expect(window.localStorage.getItem('bms.projectId')).toBe('9')
  })

  it('login_whenMeFailed_shouldClearToken', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ accessToken: 'token-1', expiresIn: 1800 })
    vi.mocked(authApi.me).mockRejectedValue(new Error('boom'))
    const store = useAuthStore()

    await expect(store.login('operator', 'secret-123456')).rejects.toThrow('boom')

    expect(store.isAuthenticated).toBe(false)
  })

  it('bootstrap_whenNoToken_shouldRefreshAndLoadUser', async () => {
    vi.mocked(authApi.refresh).mockResolvedValue({ accessToken: 'token-2', expiresIn: 1800 })
    vi.mocked(authApi.me).mockResolvedValue(currentUser)
    const store = useAuthStore()

    const restored = await store.bootstrap()

    expect(restored).toBe(true)
    expect(store.accessToken).toBe('token-2')
    expect(store.user?.username).toBe('operator')
  })

  it('bootstrap_whenRefreshFailed_shouldReturnFalse', async () => {
    vi.mocked(authApi.refresh).mockRejectedValue(new Error('401'))
    const store = useAuthStore()

    const restored = await store.bootstrap()

    expect(restored).toBe(false)
    expect(store.isAuthenticated).toBe(false)
  })

  it('bootstrap_whenCalledConcurrently_shouldShareOneRefresh', async () => {
    vi.mocked(authApi.refresh).mockResolvedValue({ accessToken: 'token-3', expiresIn: 1800 })
    vi.mocked(authApi.me).mockResolvedValue(currentUser)
    const store = useAuthStore()

    await Promise.all([store.bootstrap(), store.bootstrap()])

    expect(vi.mocked(authApi.refresh)).toHaveBeenCalledTimes(1)
  })

  it('setProject_whenIdChanged_shouldPersistLocally', () => {
    const store = useAuthStore()

    store.setProject('10')

    expect(store.activeProjectId).toBe('10')
    expect(window.localStorage.getItem('bms.projectId')).toBe('10')
  })
})
