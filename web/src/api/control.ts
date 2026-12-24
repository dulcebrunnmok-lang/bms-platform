import { apiRequest } from './http'
import type { components as ControlComponents } from './generated/control'

export type ControlCommand = ControlComponents['schemas']['ControlCommand']

export type ControlCommandStatus = ControlCommand['status']

export type ControlSettings = ControlComponents['schemas']['ControlSettings']

export type PrepareResult = ControlComponents['schemas']['PrepareResult']

export type CommandIntent = ControlComponents['schemas']['CommandIntent']

export type CommandRequest = ControlComponents['schemas']['CommandRequest']

export interface ControlCommandPage {
  items: ControlCommand[]
  total: number
  page: number
  size: number
}

export interface CommandQuery {
  pointId?: string
  status?: ControlCommandStatus
  from?: string
  to?: string
  page?: number
  size?: number
}

/** 控制（control.yaml）：预校验、下发、指令记录与项目设置。 */
export const controlApi = {
  prepare(intent: CommandIntent): Promise<PrepareResult> {
    return apiRequest<PrepareResult>('/api/v1/control/commands:prepare', {
      method: 'POST',
      body: intent,
    })
  },

  execute(request: CommandRequest, idempotencyKey: string): Promise<ControlCommand> {
    return apiRequest<ControlCommand>('/api/v1/control/commands', {
      method: 'POST',
      body: request,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },

  list(query: CommandQuery = {}): Promise<ControlCommandPage> {
    return apiRequest<ControlCommandPage>('/api/v1/control/commands', {
      query: {
        pointId: query.pointId,
        status: query.status,
        from: query.from,
        to: query.to,
        page: query.page ?? 1,
        size: query.size ?? 20,
      },
    })
  },

  get(id: string): Promise<ControlCommand> {
    return apiRequest<ControlCommand>(`/api/v1/control/commands/${id}`)
  },

  settings(): Promise<ControlSettings> {
    return apiRequest<ControlSettings>('/api/v1/control/settings')
  },

  updateSettings(settings: ControlSettings): Promise<ControlSettings> {
    return apiRequest<ControlSettings>('/api/v1/control/settings', {
      method: 'PUT',
      body: settings,
    })
  },
}
