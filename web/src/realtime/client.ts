import { nextReconnectDelay } from './reconnect'
import type { RealtimeTransport, RealtimeTransportHandlers } from './stompTransport'
import {
  SUBSCRIBE_DESTINATION,
  UNSUBSCRIBE_DESTINATION,
  type AlarmEventSnapshot,
  type AlarmPushMessage,
  type CommandStatusMessage,
  type CommandStatusSnapshot,
  type ConnectionState,
  type RealtimeAckMessage,
  type RealtimeValue,
} from './types'

export interface RealtimeClientOptions {
  transport: RealtimeTransport
  getAccessToken(): string | null
  getProjectId(): string | null
  onValues(values: RealtimeValue[]): void
  onAck(ack: RealtimeAckMessage): void
  onStateChange(state: ConnectionState, reason?: string): void
  onCommand?(message: CommandStatusMessage): void
  onAlarm?(message: AlarmPushMessage): void
  random?: () => number
}

/**
 * 订阅管理与重连（api-design.md 5.2、5.4）。
 *
 * <p>按视图维护点位集合：连接建立后统一发送 {@code /app/rt.subscribe}，
 * 断线时保留订阅集合并按指数退避重连；重连成功后服务端会重新推送快照，
 * 由调用方用快照覆盖本地值。
 */
export class RealtimeClient {
  private readonly views = new Map<string, Set<string>>()

  private readonly options: RealtimeClientOptions

  private state: ConnectionState = 'idle'

  private attempt = 0

  private stopped = true

  private reconnectTimer: ReturnType<typeof setTimeout> | null = null

  constructor(options: RealtimeClientOptions) {
    this.options = options
  }

  getState(): ConnectionState {
    return this.state
  }

  connect(): void {
    if (this.state === 'connecting' || this.state === 'connected') {
      return
    }
    this.stopped = false
    const token = this.options.getAccessToken()
    const projectId = this.options.getProjectId()
    if (token == null || projectId == null) {
      this.setState('disconnected', '缺少登录信息或项目上下文')
      return
    }
    this.setState('connecting')
    this.options.transport.start(
      { Authorization: `Bearer ${token}`, 'X-Project-Id': projectId },
      this.handlers,
    )
  }

  /** 主动断开（登出、切换项目）：不再自动重连，并清空订阅集合。 */
  disconnect(): void {
    this.stopped = true
    this.cancelReconnect()
    this.views.clear()
    this.options.transport.stop()
    this.setState('idle')
  }

  subscribe(viewId: string, pointIds: string[]): void {
    this.views.set(viewId, new Set(pointIds))
    if (this.state === 'connected') {
      this.sendSubscribe(viewId)
    }
  }

  unsubscribe(viewId: string): void {
    if (!this.views.delete(viewId)) {
      return
    }
    if (this.state === 'connected') {
      this.options.transport.send(UNSUBSCRIBE_DESTINATION, { viewId })
    }
  }

  private sendSubscribe(viewId: string): void {
    const pointIds = this.views.get(viewId)
    if (pointIds == null) {
      return
    }
    this.options.transport.send(SUBSCRIBE_DESTINATION, { viewId, pointIds: [...pointIds] })
  }

  private readonly handlers: RealtimeTransportHandlers = {
    onConnect: () => {
      this.attempt = 0
      this.setState('connected')
      for (const viewId of this.views.keys()) {
        this.sendSubscribe(viewId)
      }
    },
    onClose: () => {
      if (this.stopped) {
        return
      }
      this.setState('disconnected', '与服务端的连接已断开')
      this.scheduleReconnect()
    },
    onError: (message: string) => {
      this.setState('disconnected', message)
    },
    onMessage: (body: string) => {
      this.handleMessage(body)
    },
  }

  private scheduleReconnect(): void {
    if (this.reconnectTimer != null) {
      return
    }
    const delay = nextReconnectDelay(this.attempt, this.options.random)
    this.attempt += 1
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null
      if (!this.stopped) {
        this.connect()
      }
    }, delay)
  }

  private cancelReconnect(): void {
    if (this.reconnectTimer != null) {
      clearTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }
  }

  private handleMessage(body: string): void {
    let parsed: unknown
    try {
      parsed = JSON.parse(body)
    } catch {
      return
    }
    if (typeof parsed !== 'object' || parsed == null) {
      return
    }
    const message = parsed as Record<string, unknown>
    if (message.t === 'rt' && typeof message.viewId === 'string' && Array.isArray(message.items)) {
      const values = message.items
        .map(toRealtimeValue)
        .filter((value): value is RealtimeValue => value != null)
      if (values.length > 0) {
        this.options.onValues(values)
      }
      return
    }
    if (message.t === 'rt.ack' && typeof message.viewId === 'string') {
      this.options.onAck({
        t: 'rt.ack',
        viewId: message.viewId,
        accepted: typeof message.accepted === 'number' ? message.accepted : 0,
        ignored: Array.isArray(message.ignored)
          ? message.ignored.filter((id): id is string => typeof id === 'string')
          : [],
        reason: typeof message.reason === 'string' ? message.reason : null,
      })
      return
    }
    if (message.t === 'cmd.status' && this.options.onCommand != null) {
      const command = toCommandStatus(message.command)
      if (command != null) {
        this.options.onCommand({ t: 'cmd.status', command })
      }
      return
    }
    if (message.t === 'alarm' && this.options.onAlarm != null) {
      const event = toAlarmEvent(message.event)
      if (event != null) {
        this.options.onAlarm({ t: 'alarm', event })
      }
    }
  }

  private setState(state: ConnectionState, reason?: string): void {
    this.state = state
    this.options.onStateChange(state, reason)
  }
}

function toRealtimeValue(item: unknown): RealtimeValue | null {
  if (!Array.isArray(item) || item.length !== 4) {
    return null
  }
  const [pointId, ts, value, quality] = item as unknown[]
  if (typeof pointId !== 'string' || typeof ts !== 'number' || typeof quality !== 'number') {
    return null
  }
  if (value !== null && typeof value !== 'number') {
    return null
  }
  return { pointId, ts, value: value as number | null, quality }
}

function toCommandStatus(raw: unknown): CommandStatusSnapshot | null {  if (typeof raw !== 'object' || raw == null) {
    return null
  }
  const command = raw as Record<string, unknown>
  if (typeof command.id !== 'string' || typeof command.pointId !== 'string' || typeof command.status !== 'string') {
    return null
  }
  return {
    id: command.id,
    pointId: command.pointId,
    equipId: typeof command.equipId === 'string' ? command.equipId : undefined,
    targetValue:
      command.targetValue === null ||
      typeof command.targetValue === 'number' ||
      typeof command.targetValue === 'boolean'
        ? command.targetValue
        : undefined,
    source: typeof command.source === 'string' ? command.source : undefined,
    requestedBy: typeof command.requestedBy === 'string' ? command.requestedBy : undefined,
    status: command.status,
    rejectReason: typeof command.rejectReason === 'string' ? command.rejectReason : null,
    sentAt: typeof command.sentAt === 'string' ? command.sentAt : undefined,
    ackedAt: typeof command.ackedAt === 'string' ? command.ackedAt : undefined,
    readbackValue: typeof command.readbackValue === 'number' ? command.readbackValue : null,
    expireAt: typeof command.expireAt === 'string' ? command.expireAt : undefined,
  }
}

function toAlarmEvent(raw: unknown): AlarmEventSnapshot | null {
  if (typeof raw !== 'object' || raw == null) {
    return null
  }
  const event = raw as Record<string, unknown>
  if (
    typeof event.id !== 'string' ||
    typeof event.projectId !== 'string' ||
    typeof event.pointId !== 'string' ||
    typeof event.status !== 'string' ||
    typeof event.level !== 'number' ||
    typeof event.triggeredAt !== 'string'
  ) {
    return null
  }
  return {
    id: event.id,
    projectId: event.projectId,
    ruleId: typeof event.ruleId === 'string' ? event.ruleId : '',
    pointId: event.pointId,
    equipId: typeof event.equipId === 'string' ? event.equipId : null,
    spaceId: typeof event.spaceId === 'string' ? event.spaceId : null,
    gatewayId: typeof event.gatewayId === 'string' ? event.gatewayId : null,
    level: event.level,
    status: event.status,
    triggerValue: typeof event.triggerValue === 'number' ? event.triggerValue : null,
    triggeredAt: event.triggeredAt,
    clearedAt: typeof event.clearedAt === 'string' ? event.clearedAt : null,
    ackedAt: typeof event.ackedAt === 'string' ? event.ackedAt : null,
    occurrenceCount:
      typeof event.occurrenceCount === 'number' ? event.occurrenceCount : 1,
    source: typeof event.source === 'string' ? event.source : undefined,
    ruleName: typeof event.ruleName === 'string' ? event.ruleName : null,
    pointName: typeof event.pointName === 'string' ? event.pointName : null,
  }
}
