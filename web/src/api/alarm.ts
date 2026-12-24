import { apiRequest } from './http'
import type { components as AlarmComponents } from './generated/alarm'

export type AlarmRule = AlarmComponents['schemas']['AlarmRule']

export type AlarmRuleUpsert = AlarmComponents['schemas']['AlarmRuleUpsert']

export type AlarmRuleType = AlarmRule['ruleType']

export type AlarmEvent = AlarmComponents['schemas']['AlarmEvent']

export type AlarmEventStatus = AlarmEvent['status']

/**
 * 告警列表项：契约字段 + 服务端补充的展示字段（规则/点位名称、空间与网关）。
 */
export type AlarmEventItem = AlarmEvent & {
  projectId?: string
  spaceId?: string | null
  gatewayId?: string | null
  ruleName?: string | null
  pointName?: string | null
}

export type NotifyPolicy = AlarmComponents['schemas']['NotifyPolicy']

export type NotifyPolicyUpsert = AlarmComponents['schemas']['NotifyPolicyUpsert']

export type AlarmShelf = AlarmComponents['schemas']['AlarmShelf']

export type AlarmShelfUpsert = AlarmComponents['schemas']['AlarmShelfUpsert']

export type RulePreview = AlarmComponents['schemas']['RulePreview']

export interface PageOf<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface AlarmHistoryPage {
  items: AlarmEventItem[]
  nextCursor: string | null
}

export interface AlarmRuleQuery {
  enabled?: boolean
  ruleType?: AlarmRuleType
  page?: number
  size?: number
}

export interface ActiveAlarmQuery {
  level?: number
  equipId?: string
  spaceId?: string
}

export interface AlarmHistoryQuery {
  cursor?: string
  size?: number
  from?: string
  to?: string
  status?: AlarmEventStatus
  pointId?: string
}

export interface BatchAckResult {
  succeeded: number
  failed: number
}

/** 告警（alarm.yaml）：规则、活动/历史告警、确认与屏蔽、通知策略。 */
export const alarmApi = {
  listRules(query: AlarmRuleQuery = {}): Promise<PageOf<AlarmRule>> {
    return apiRequest<PageOf<AlarmRule>>('/api/v1/alarm-rules', {
      query: {
        enabled: query.enabled,
        ruleType: query.ruleType,
        page: query.page ?? 1,
        size: query.size ?? 20,
      },
    })
  },

  createRule(rule: AlarmRuleUpsert, idempotencyKey: string): Promise<AlarmRule> {
    return apiRequest<AlarmRule>('/api/v1/alarm-rules', {
      method: 'POST',
      body: rule,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },

  updateRule(id: string, rule: AlarmRuleUpsert): Promise<AlarmRule> {
    return apiRequest<AlarmRule>(`/api/v1/alarm-rules/${id}`, { method: 'PUT', body: rule })
  },

  deleteRule(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/alarm-rules/${id}`, { method: 'DELETE' })
  },

  previewRule(id: string): Promise<RulePreview> {
    return apiRequest<RulePreview>(`/api/v1/alarm-rules/${id}:preview`, { method: 'POST' })
  },

  active(query: ActiveAlarmQuery = {}): Promise<AlarmEventItem[]> {
    return apiRequest<AlarmEventItem[]>('/api/v1/alarms/active', {
      query: { level: query.level, equipId: query.equipId, spaceId: query.spaceId },
    })
  },

  history(query: AlarmHistoryQuery = {}): Promise<AlarmHistoryPage> {
    return apiRequest<AlarmHistoryPage>('/api/v1/alarms', {
      query: {
        cursor: query.cursor,
        size: query.size ?? 20,
        from: query.from,
        to: query.to,
        status: query.status,
        pointId: query.pointId,
      },
    })
  },

  ack(id: string, note?: string): Promise<AlarmEventItem> {
    return apiRequest<AlarmEventItem>(`/api/v1/alarms/${id}:ack`, {
      method: 'POST',
      body: { note },
    })
  },

  close(id: string, note?: string): Promise<AlarmEventItem> {
    return apiRequest<AlarmEventItem>(`/api/v1/alarms/${id}:close`, {
      method: 'POST',
      body: { note },
    })
  },

  batchAck(ids: string[], note?: string): Promise<BatchAckResult> {
    return apiRequest<BatchAckResult>('/api/v1/alarms/batch-ack', {
      method: 'POST',
      body: { ids, note },
    })
  },

  notifyPolicies(): Promise<NotifyPolicy[]> {
    return apiRequest<NotifyPolicy[]>('/api/v1/notify-policies')
  },

  createNotifyPolicy(policy: NotifyPolicyUpsert): Promise<NotifyPolicy> {
    return apiRequest<NotifyPolicy>('/api/v1/notify-policies', { method: 'POST', body: policy })
  },

  updateNotifyPolicy(id: string, policy: NotifyPolicyUpsert): Promise<NotifyPolicy> {
    return apiRequest<NotifyPolicy>(`/api/v1/notify-policies/${id}`, { method: 'PUT', body: policy })
  },

  deleteNotifyPolicy(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/notify-policies/${id}`, { method: 'DELETE' })
  },

  shelves(active?: boolean): Promise<AlarmShelf[]> {
    return apiRequest<AlarmShelf[]>('/api/v1/alarm-shelves', { query: { active } })
  },

  createShelf(shelf: AlarmShelfUpsert): Promise<AlarmShelf> {
    return apiRequest<AlarmShelf>('/api/v1/alarm-shelves', { method: 'POST', body: shelf })
  },

  deleteShelf(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/alarm-shelves/${id}`, { method: 'DELETE' })
  },
}
