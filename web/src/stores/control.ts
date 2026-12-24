import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import {
  controlApi,
  type CommandIntent,
  type CommandRequest,
  type ControlCommand,
  type ControlCommandStatus,
  type ControlSettings,
  type PrepareResult,
} from '@/api/control'
import type { CommandStatusSnapshot } from '@/realtime/types'

import { useRealtimeStore } from './realtime'

/**
 * 控制指令状态（M06、api-design.md 5.3）。
 *
 * <p>本地保留最近处理的指令；网关回执通过 {@code /user/queue/cmd} 推送后覆盖状态，
 * 页面无需轮询。
 */
export const useControlStore = defineStore('control', () => {
  const commands = ref<Record<string, ControlCommand>>({})

  const latestIdByPoint = ref<Record<string, string>>({})

  const settings = ref<ControlSettings | null>(null)

  const lastError = ref<string | null>(null)

  let listening = false

  function ensurePushListener(): void {
    if (listening) {
      return
    }
    listening = true
    useRealtimeStore().onCommand((message) => applyStatus(message.command))
  }

  async function prepare(intent: CommandIntent): Promise<PrepareResult> {
    ensurePushListener()
    return controlApi.prepare(intent)
  }

  async function submit(request: CommandRequest, idempotencyKey: string): Promise<ControlCommand> {
    ensurePushListener()
    const command = await controlApi.execute(request, idempotencyKey)
    track(command)
    return command
  }

  async function refresh(id: string): Promise<ControlCommand> {
    const command = await controlApi.get(id)
    track(command)
    return command
  }

  async function loadSettings(): Promise<ControlSettings> {
    settings.value = await controlApi.settings()
    return settings.value
  }

  function track(command: ControlCommand): void {
    commands.value = { ...commands.value, [command.id]: command }
    const current = latestIdByPoint.value[command.pointId]
    if (current == null || compareId(command.id, current) >= 0) {
      latestIdByPoint.value = { ...latestIdByPoint.value, [command.pointId]: command.id }
    }
  }

  function applyStatus(snapshot: CommandStatusSnapshot): void {
    const existing = commands.value[snapshot.id]
    track({
      id: snapshot.id,
      pointId: snapshot.pointId,
      equipId: snapshot.equipId ?? existing?.equipId,
      targetValue: snapshot.targetValue ?? existing?.targetValue ?? null,
      source: (snapshot.source ?? existing?.source ?? 'UI') as ControlCommand['source'],
      requestedBy: snapshot.requestedBy ?? existing?.requestedBy ?? '',
      status: snapshot.status as ControlCommandStatus,
      rejectReason: snapshot.rejectReason ?? existing?.rejectReason ?? null,
      sentAt: snapshot.sentAt ?? existing?.sentAt,
      ackedAt: snapshot.ackedAt ?? existing?.ackedAt,
      readbackValue: snapshot.readbackValue ?? existing?.readbackValue ?? null,
      expireAt: snapshot.expireAt ?? existing?.expireAt,
      traceId: existing?.traceId,
      reason: existing?.reason,
    })
  }

  function latestForPoint(pointId: string): ControlCommand | null {
    const id = latestIdByPoint.value[pointId]
    return id == null ? null : (commands.value[id] ?? null)
  }

  const isAnyPending = computed(() =>
    Object.values(commands.value).some(
      (command) => command.status === 'PENDING' || command.status === 'SENT',
    ),
  )

  function reset(): void {
    commands.value = {}
    latestIdByPoint.value = {}
    settings.value = null
    lastError.value = null
    listening = false
  }

  return {
    commands,
    latestIdByPoint,
    settings,
    lastError,
    isAnyPending,
    ensurePushListener,
    prepare,
    submit,
    refresh,
    loadSettings,
    track,
    applyStatus,
    latestForPoint,
    reset,
  }
})

/** 雪花 ID 以字符串传输，按大小判断“更新的一条”。 */
function compareId(candidate: string, current: string): number {
  try {
    const left = BigInt(candidate)
    const right = BigInt(current)
    return left === right ? 0 : left > right ? 1 : -1
  } catch {
    return 1
  }
}
