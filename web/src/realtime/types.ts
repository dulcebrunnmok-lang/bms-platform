/** 实时值（api-design.md 5.2 推送项 [pointId, ts, value, quality]）。 */
export interface RealtimeValue {
  pointId: string
  ts: number
  value: number | null
  quality: number
}

/** 推送帧：{"t":"rt","viewId":"...","items":[[pointId,ts,value,quality]]}。 */
export interface RealtimePushMessage {
  t: string
  viewId: string
  items: [string, number, number | null, number][]
}

/** 订阅回执：{"t":"rt.ack","viewId":"...","accepted":1,"ignored":[]}。 */
export interface RealtimeAckMessage {
  t: string
  viewId: string
  accepted: number
  ignored: string[]
  reason?: string | null
}

export type ConnectionState = 'idle' | 'connecting' | 'connected' | 'disconnected'

export const SUBSCRIBE_DESTINATION = '/app/rt.subscribe'

export const UNSUBSCRIBE_DESTINATION = '/app/rt.unsubscribe'

export const USER_QUEUE_DESTINATION = '/user/queue/rt'
