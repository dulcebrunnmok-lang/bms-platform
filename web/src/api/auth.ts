import { apiRequest } from './http'
import type { components as IamComponents } from './generated/iam'

export type TokenResponse = IamComponents['schemas']['TokenResponse']

export type CurrentUser = IamComponents['schemas']['CurrentUser']

export type Project = CurrentUser['projects'][number]

/** 认证与当前用户（iam.yaml）。 */
export const authApi = {
  login(username: string, password: string): Promise<TokenResponse> {
    return apiRequest<TokenResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: { username, password },
      retryOn401: false,
    })
  },

  refresh(): Promise<TokenResponse> {
    return apiRequest<TokenResponse>('/api/v1/auth/refresh', { method: 'POST', retryOn401: false })
  },

  logout(): Promise<void> {
    return apiRequest<void>('/api/v1/auth/logout', { method: 'POST', retryOn401: false })
  },

  me(): Promise<CurrentUser> {
    return apiRequest<CurrentUser>('/api/v1/me')
  },
}
