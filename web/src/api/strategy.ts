import type { components } from './generated/strategy'
import { apiRequest } from './http'

export type Schedule = components['schemas']['Schedule']

export type ScheduleUpsert = components['schemas']['ScheduleUpsert']

export type ScheduleSlot = components['schemas']['ScheduleSlot']

export type ScheduleOccurrence = components['schemas']['ScheduleOccurrence']

export type Calendar = components['schemas']['Calendar']

export type CalendarUpsert = components['schemas']['CalendarUpsert']

export type Scene = components['schemas']['Scene']

export type SceneUpsert = components['schemas']['SceneUpsert']

export type StrategyExecution = components['schemas']['StrategyExecution']

export type SchedulePage = components['schemas']['SchedulePage']

export type ScenePage = components['schemas']['ScenePage']

export type StrategyExecutionPage = components['schemas']['StrategyExecutionPage']

export type ScheduleAction = components['schemas']['ScheduleAction']

function idempotencyKey(prefix: string): string {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return `${prefix}-${globalThis.crypto.randomUUID()}`
  }
  return `${prefix}-${Date.now().toString(36)}`
}

export const strategyApi = {
  listSchedules(page = 1, size = 100): Promise<SchedulePage> {
    return apiRequest<SchedulePage>('/api/v1/schedules', { query: { page, size } })
  },

  createSchedule(input: ScheduleUpsert): Promise<Schedule> {
    return apiRequest<Schedule>('/api/v1/schedules', {
      method: 'POST',
      body: input,
      headers: { 'Idempotency-Key': idempotencyKey('schedule') },
    })
  },

  updateSchedule(id: string, input: ScheduleUpsert): Promise<Schedule> {
    return apiRequest<Schedule>(`/api/v1/schedules/${id}`, { method: 'PUT', body: input })
  },

  deleteSchedule(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/schedules/${id}`, { method: 'DELETE' })
  },

  previewSchedule(id: string, from?: string): Promise<ScheduleOccurrence[]> {
    return apiRequest<ScheduleOccurrence[]>(`/api/v1/schedules/${id}/preview`, {
      query: { from },
    })
  },

  listCalendars(): Promise<Calendar[]> {
    return apiRequest<Calendar[]>('/api/v1/calendars')
  },

  createCalendar(input: CalendarUpsert): Promise<Calendar> {
    return apiRequest<Calendar>('/api/v1/calendars', { method: 'POST', body: input })
  },

  deleteCalendar(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/calendars/${id}`, { method: 'DELETE' })
  },

  listScenes(page = 1, size = 100): Promise<ScenePage> {
    return apiRequest<ScenePage>('/api/v1/scenes', { query: { page, size } })
  },

  createScene(input: SceneUpsert): Promise<Scene> {
    return apiRequest<Scene>('/api/v1/scenes', {
      method: 'POST',
      body: input,
      headers: { 'Idempotency-Key': idempotencyKey('scene') },
    })
  },

  updateScene(id: string, input: SceneUpsert): Promise<Scene> {
    return apiRequest<Scene>(`/api/v1/scenes/${id}`, { method: 'PUT', body: input })
  },

  deleteScene(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/scenes/${id}`, { method: 'DELETE' })
  },

  executeScene(id: string): Promise<{ executionId: number }> {
    return apiRequest<{ executionId: number }>(`/api/v1/scenes/${id}:execute`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey('execute') },
    })
  },

  listExecutions(params: {
    sceneId?: string
    scheduleId?: string
    page?: number
    size?: number
  }): Promise<StrategyExecutionPage> {
    return apiRequest<StrategyExecutionPage>('/api/v1/strategy-executions', { query: params })
  },
}
