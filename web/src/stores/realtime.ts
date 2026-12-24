import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { RealtimeClient } from '@/realtime/client'
import { StompTransport } from '@/realtime/stompTransport'
import type {
  AlarmPushMessage,
  CommandStatusMessage,
  ConnectionState,
  RealtimeAckMessage,
  RealtimeValue,
} from '@/realtime/types'

import { useAuthStore } from './auth'

/**
 * 实时值状态（dev-conventions 5：实时值统一通过 realtime 层获取）。
 *
 * <p>连接断开时 {@code connection !== 'connected'}，页面必须显示“通讯中断”而不是旧值；
 * 重连后服务端推送快照覆盖本地值，页面自动恢复。
 */
export const useRealtimeStore = defineStore('realtime', () => {
  const connection = ref<ConnectionState>('idle')

  const connectionReason = ref<string | null>(null)

  const values = ref<Record<string, RealtimeValue>>({})

  const lastMessageAt = ref(0)

  const ack = ref<RealtimeAckMessage | null>(null)

  const lastCommand = ref<CommandStatusMessage | null>(null)

  const lastAlarm = ref<AlarmPushMessage | null>(null)

  const isCommunicationLost = computed(() => connection.value !== 'connected')

  const commandListeners = new Set<(message: CommandStatusMessage) => void>()

  const alarmListeners = new Set<(message: AlarmPushMessage) => void>()

  let client: RealtimeClient | null = null

  function ensureClient(): RealtimeClient {
    if (client != null) {
      return client
    }
    const auth = useAuthStore()
    client = new RealtimeClient({
      transport: new StompTransport(),
      getAccessToken: () => auth.accessToken,
      getProjectId: () => auth.activeProjectId,
      onValues: mergeValues,
      onAck: setAck,
      onStateChange: setConnection,
      onCommand: setCommand,
      onAlarm: setAlarm,
    })
    return client
  }

  function connect(): void {
    ensureClient().connect()
  }

  function disconnect(): void {
    client?.disconnect()
    connection.value = 'idle'
    connectionReason.value = null
  }

  /** 切换项目：清空旧项目的数据并重新建立连接。 */
  function reconnect(): void {
    values.value = {}
    ack.value = null
    client?.disconnect()
    connection.value = 'idle'
    ensureClient().connect()
  }

  function subscribeView(viewId: string, pointIds: string[]): void {
    ensureClient().subscribe(viewId, pointIds)
  }

  function unsubscribeView(viewId: string): void {
    client?.unsubscribe(viewId)
  }

  function mergeValues(items: RealtimeValue[]): void {
    const next = { ...values.value }
    for (const item of items) {
      next[item.pointId] = item
    }
    values.value = next
    lastMessageAt.value = Date.now()
  }

  function setAck(message: RealtimeAckMessage): void {
    ack.value = message
  }

  function setCommand(message: CommandStatusMessage): void {
    lastCommand.value = message
    for (const listener of commandListeners) {
      listener(message)
    }
  }

  /** 注册指令状态推送监听；返回取消函数。 */
  function onCommand(listener: (message: CommandStatusMessage) => void): () => void {
    commandListeners.add(listener)
    return () => commandListeners.delete(listener)
  }

  function setAlarm(message: AlarmPushMessage): void {
    lastAlarm.value = message
    for (const listener of alarmListeners) {
      listener(message)
    }
  }

  /** 注册告警推送监听；返回取消函数。 */
  function onAlarm(listener: (message: AlarmPushMessage) => void): () => void {
    alarmListeners.add(listener)
    return () => alarmListeners.delete(listener)
  }

  function setConnection(state: ConnectionState, reason?: string): void {
    connection.value = state
    connectionReason.value = reason ?? null
  }

  function reset(): void {
    client?.disconnect()
    client = null
    connection.value = 'idle'
    connectionReason.value = null
    values.value = {}
    lastMessageAt.value = 0
    ack.value = null
    lastCommand.value = null
    lastAlarm.value = null
    commandListeners.clear()
    alarmListeners.clear()
  }

  return {
    connection,
    connectionReason,
    values,
    lastMessageAt,
    ack,
    lastCommand,
    lastAlarm,
    isCommunicationLost,
    connect,
    disconnect,
    reconnect,
    subscribeView,
    unsubscribeView,
    mergeValues,
    setAck,
    setCommand,
    onCommand,
    setAlarm,
    onAlarm,
    setConnection,
    reset,
  }
})
