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

/** 控制指令状态推送目的地（api-design.md 5.3）。 */
export const COMMAND_QUEUE_DESTINATION = '/user/queue/cmd'

/** 指令状态快照（control-safety.md 第 5 节，字段与 ControlCommand 一致）。 */
export interface CommandStatusSnapshot {
  id: string
  pointId: string
  equipId?: string
  targetValue?: number | boolean | null
  source?: string
  requestedBy?: string
  status: string
  rejectReason?: string | null
  sentAt?: string
  ackedAt?: string
  readbackValue?: number | null
  expireAt?: string
}

/** 指令状态推送帧：{"t":"cmd.status","command":{...}}。 */
export interface CommandStatusMessage {
  t: 'cmd.status'
  command: CommandStatusSnapshot
}
