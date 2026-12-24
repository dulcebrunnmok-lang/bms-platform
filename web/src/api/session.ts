/**
 * 请求上下文：Access Token 与当前项目。
 *
 * <p>单独放在 api 目录，避免 http 与 Pinia store 相互依赖：
 * store 写入这里，http 读取这里。
 */

let accessToken: string | null = null

let projectId: string | null = null

let refreshHandler: (() => Promise<boolean>) | null = null

export function getAccessToken(): string | null {
  return accessToken
}

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function getProjectId(): string | null {
  return projectId
}

export function setProjectId(id: string | null): void {
  projectId = id
}

/** 由 auth store 注册：收到 401 时尝试刷新 Access Token。 */
export function registerRefreshHandler(handler: (() => Promise<boolean>) | null): void {
  refreshHandler = handler
}

export async function tryRefreshToken(): Promise<boolean> {
  return refreshHandler == null ? false : refreshHandler()
}
