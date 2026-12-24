import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs'

import { ALARM_QUEUE_DESTINATION, COMMAND_QUEUE_DESTINATION, USER_QUEUE_DESTINATION } from './types'

export interface RealtimeTransportHandlers {
  onConnect(): void
  onClose(): void
  onError(message: string): void
  onMessage(body: string): void
}

/** 传输层接口：生产环境是 STOMP，测试可替换为内存实现。 */
export interface RealtimeTransport {
  start(headers: Record<string, string>, handlers: RealtimeTransportHandlers): void
  stop(): void
  send(destination: string, payload: unknown): void
}

/** 原生 WebSocket + STOMP（api-design.md 5.1）。 */
export class StompTransport implements RealtimeTransport {
  private client: Client | null = null

  private queueSubscription: StompSubscription | null = null

  private commandSubscription: StompSubscription | null = null

  private alarmSubscription: StompSubscription | null = null

  start(headers: Record<string, string>, handlers: RealtimeTransportHandlers): void {
    this.disposeClient()
    const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws'
    const client = new Client({
      brokerURL: `${scheme}://${window.location.host}/ws`,
      connectHeaders: headers,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      // 重连由 RealtimeClient 统一调度，避免双重重连
      reconnectDelay: 0,
      debug: () => {},
    })
    client.onConnect = () => {
      this.queueSubscription = client.subscribe(USER_QUEUE_DESTINATION, (message: IMessage) => {
        handlers.onMessage(message.body)
      })
      this.commandSubscription = client.subscribe(COMMAND_QUEUE_DESTINATION, (message: IMessage) => {
        handlers.onMessage(message.body)
      })
      this.alarmSubscription = client.subscribe(ALARM_QUEUE_DESTINATION, (message: IMessage) => {
        handlers.onMessage(message.body)
      })
      handlers.onConnect()
    }
    client.onWebSocketClose = () => {
      this.queueSubscription = null
      this.commandSubscription = null
      this.alarmSubscription = null
      handlers.onClose()
    }
    client.onStompError = (frame) => {
      handlers.onError(frame.headers['message'] ?? 'STOMP 协议错误')
    }
    this.client = client
    client.activate()
  }

  stop(): void {
    this.disposeClient()
  }

  send(destination: string, payload: unknown): void {
    if (this.client == null || !this.client.connected) {
      return
    }
    this.client.publish({ destination, body: JSON.stringify(payload) })
  }

  /** 拆除旧连接并解绑回调，避免旧连接关闭事件干扰新连接的状态。 */
  private disposeClient(): void {
    this.queueSubscription?.unsubscribe()
    this.queueSubscription = null
    this.commandSubscription?.unsubscribe()
    this.commandSubscription = null
    this.alarmSubscription?.unsubscribe()
    this.alarmSubscription = null
    const client = this.client
    this.client = null
    if (client == null) {
      return
    }
    client.onConnect = () => {}
    client.onWebSocketClose = () => {}
    client.onStompError = () => {}
    void client.deactivate()
  }
}
