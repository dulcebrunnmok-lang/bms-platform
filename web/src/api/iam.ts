import { apiRequest } from './http'
import type { PageResult } from './assetAdmin'

export interface User {
  id: string
  username: string
  displayName?: string | null
  email?: string | null
  phone?: string | null
  enabled: boolean
  roleIds?: string[]
  lastLoginAt?: string | null
  createdAt?: string | null
  version?: number
}

export interface UserUpsert {
  username: string
  displayName?: string | null
  email?: string | null
  phone?: string | null
  password?: string | null
  enabled?: boolean
  roleIds?: string[]
  version?: number | null
}

export interface Role {
  id: string
  code: string
  name: string
  description?: string | null
  permissionCodes?: string[]
  dataScopes?: { projectId: string; spaceId?: string | null }[]
  version?: number
}

export interface RoleUpsert {
  code: string
  name: string
  description?: string | null
  version?: number | null
}

export interface AuditLog {
  id: string
  actorId?: string | null
  action: string
  target?: string | null
  detail?: Record<string, unknown> | null
  ip?: string | null
  at: string
}

export interface CursorSlice<T> {
  items: T[]
  nextCursor?: string | null
}

/** IAM 管理（用户/角色/审计）。 */
export const iamApi = {
  listUsers(params: {
    keyword?: string
    enabled?: boolean
    page?: number
    size?: number
  }): Promise<PageResult<User>> {
    return apiRequest<PageResult<User>>('/api/v1/users', {
      query: {
        keyword: params.keyword,
        enabled: params.enabled,
        page: params.page ?? 1,
        size: params.size ?? 20,
      },
    })
  },

  createUser(body: UserUpsert): Promise<User> {
    return apiRequest<User>('/api/v1/users', { method: 'POST', body })
  },

  updateUser(id: string, body: UserUpsert): Promise<User> {
    return apiRequest<User>(`/api/v1/users/${id}`, { method: 'PUT', body })
  },

  deleteUser(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/users/${id}`, { method: 'DELETE' })
  },

  listRoles(params: { page?: number; size?: number } = {}): Promise<PageResult<Role>> {
    return apiRequest<PageResult<Role>>('/api/v1/roles', {
      query: { page: params.page ?? 1, size: params.size ?? 100 },
    })
  },

  createRole(body: RoleUpsert): Promise<Role> {
    return apiRequest<Role>('/api/v1/roles', { method: 'POST', body })
  },

  updateRole(id: string, body: RoleUpsert): Promise<Role> {
    return apiRequest<Role>(`/api/v1/roles/${id}`, { method: 'PUT', body })
  },

  deleteRole(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/roles/${id}`, { method: 'DELETE' })
  },

  setRolePermissions(id: string, permissionCodes: string[]): Promise<Role> {
    return apiRequest<Role>(`/api/v1/roles/${id}/permissions`, {
      method: 'PUT',
      body: { permissionCodes },
    })
  },

  setRoleDataScopes(
    id: string,
    scopes: { projectId: string; spaceId?: string | null }[],
  ): Promise<Role> {
    return apiRequest<Role>(`/api/v1/roles/${id}/data-scopes`, {
      method: 'PUT',
      body: { scopes },
    })
  },

  listAuditLogs(params: {
    cursor?: string
    size?: number
    from?: string
    to?: string
    action?: string
    actorId?: string
  }): Promise<CursorSlice<AuditLog>> {
    return apiRequest<CursorSlice<AuditLog>>('/api/v1/audit-logs', {
      query: {
        cursor: params.cursor,
        size: params.size ?? 20,
        from: params.from,
        to: params.to,
        action: params.action,
        actorId: params.actorId,
      },
    })
  },
}
