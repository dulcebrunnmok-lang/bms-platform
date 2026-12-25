import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'

import LoginView from './LoginView.vue'

const routerMocks = vi.hoisted(() => ({
  push: vi.fn(),
  query: {} as Record<string, string>,
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: routerMocks.push }),
  useRoute: () => ({ query: routerMocks.query }),
}))

vi.mock('@/api/auth', () => ({
  authApi: {
    login: vi.fn(),
    refresh: vi.fn(),
    logout: vi.fn(),
    me: vi.fn(),
  },
}))

const currentUser = {
  id: '1',
  username: 'operator',
  displayName: '值班员',
  permissions: ['rt:value:read'],
  projects: [{ id: '9', code: 'P9', name: '一号项目' }],
}

describe('LoginView', () => {
  let pinia: ReturnType<typeof createPinia>

  beforeEach(() => {
    pinia = createPinia()
    setActivePinia(pinia)
    vi.clearAllMocks()
  })

  it('submit_whenCredentialsValid_shouldLoginAndRedirect', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ accessToken: 'token-1', expiresIn: 1800 })
    vi.mocked(authApi.me).mockResolvedValue(currentUser)
    const wrapper = mount(LoginView, { global: { plugins: [pinia, ElementPlus] } })

    await wrapper.find('input[name="username"]').setValue('operator')
    await wrapper.find('input[name="password"]').setValue('secret-123456')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(authApi.login).toHaveBeenCalledWith('operator', 'secret-123456')
    expect(routerMocks.push).toHaveBeenCalledWith('/monitor')
  })

  it('submit_whenLoginFailed_shouldShowErrorMessage', async () => {
    vi.mocked(authApi.login).mockRejectedValue(
      new ApiError(401, { detail: '用户名或密码错误' }),
    )
    const wrapper = mount(LoginView, { global: { plugins: [pinia, ElementPlus] } })

    await wrapper.find('input[name="username"]').setValue('operator')
    await wrapper.find('input[name="password"]').setValue('wrong-password')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('用户名或密码错误')
    expect(routerMocks.push).not.toHaveBeenCalled()
  })

  it('submit_whenFieldsEmpty_shouldNotCallLogin', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [pinia, ElementPlus] } })

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('请输入用户名和密码')
    expect(authApi.login).not.toHaveBeenCalled()
  })
})
