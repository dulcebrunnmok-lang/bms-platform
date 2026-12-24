import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { alarmApi, type AlarmEvent, type AlarmEventItem } from '@/api/alarm'
import type { AlarmPushMessage } from '@/realtime/types'

import { useRealtimeStore } from './realtime'

const SOUND_STORAGE_KEY = 'bms.alarm.sound'

/**
 * 活动告警状态（M07）：列表、确认/关闭、实时推送与声音提示。
 *
 * <p>新告警通过 {@code /user/queue/alarms} 秒级到达，页面无需轮询。
 */
export const useAlarmStore = defineStore('alarms', () => {
  const active = ref<AlarmEventItem[]>([])

  const loading = ref(false)

  const errorMessage = ref<string | null>(null)

  const selectedIds = ref<string[]>([])

  const soundEnabled = ref(readSoundPreference())

  let pushUnsubscribe: (() => void) | null = null

  const sorted = computed(() =>
    [...active.value].sort((left, right) => {
      if (left.level !== right.level) {
        return left.level - right.level
      }
      return right.triggeredAt.localeCompare(left.triggeredAt)
    }),
  )

  const unackedCount = computed(
    () => active.value.filter((event) => event.status === 'ACTIVE_UNACK').length,
  )

  async function loadActive(): Promise<void> {
    loading.value = true
    errorMessage.value = null
    try {
      active.value = await alarmApi.active()
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '加载活动告警失败'
    } finally {
      loading.value = false
    }
  }

  async function ack(id: string, note?: string): Promise<void> {
    const updated = await alarmApi.ack(id, note)
    applyUpdated(updated)
  }

  async function close(id: string, note?: string): Promise<void> {
    const updated = await alarmApi.close(id, note)
    applyUpdated(updated)
  }

  async function batchAck(note?: string): Promise<number> {
    if (selectedIds.value.length === 0) {
      return 0
    }
    const result = await alarmApi.batchAck(selectedIds.value, note)
    selectedIds.value = []
    await loadActive()
    return result.succeeded
  }

  function toggleSelected(id: string): void {
    selectedIds.value = selectedIds.value.includes(id)
      ? selectedIds.value.filter((value) => value !== id)
      : [...selectedIds.value, id]
  }

  function setSelected(ids: string[]): void {
    selectedIds.value = [...ids]
  }

  function setSoundEnabled(enabled: boolean): void {
    soundEnabled.value = enabled
    if (globalThis.localStorage != null) {
      globalThis.localStorage.setItem(SOUND_STORAGE_KEY, enabled ? '1' : '0')
    }
  }

  /** 注册告警推送；重复调用是幂等的。 */
  function ensurePushListener(): void {
    if (pushUnsubscribe != null) {
      return
    }
    pushUnsubscribe = useRealtimeStore().onAlarm(onPushed)
  }

  function onPushed(message: AlarmPushMessage): void {
    const event = toEvent(message.event)
    const index = active.value.findIndex((item) => item.id === event.id)
    if (event.status === 'ACTIVE_UNACK' || event.status === 'ACTIVE_ACK') {
      if (index >= 0) {
        const next = [...active.value]
        next[index] = event
        active.value = next
      } else {
        active.value = [event, ...active.value]
      }
      if (soundEnabled.value) {
        playAlarmSound()
      }
    } else if (index >= 0) {
      active.value = active.value.filter((item) => item.id !== event.id)
    }
  }

  function applyUpdated(updated: AlarmEventItem): void {
    if (updated.status === 'CLOSED' || updated.status === 'CLEARED_UNACK') {
      active.value = active.value.filter((item) => item.id !== updated.id)
      return
    }
    active.value = active.value.map((item) => (item.id === updated.id ? updated : item))
  }

  function reset(): void {
    active.value = []
    loading.value = false
    errorMessage.value = null
    selectedIds.value = []
  }

  return {
    active,
    sorted,
    loading,
    errorMessage,
    selectedIds,
    soundEnabled,
    unackedCount,
    loadActive,
    ack,
    close,
    batchAck,
    toggleSelected,
    setSelected,
    setSoundEnabled,
    ensurePushListener,
    onPushed,
    reset,
  }
})

function readSoundPreference(): boolean {
  if (globalThis.localStorage == null) {
    return true
  }
  return globalThis.localStorage.getItem(SOUND_STORAGE_KEY) !== '0'
}

/** 推送帧只有告警字段的子集，补齐为列表使用的结构。 */
function toEvent(source: AlarmPushMessage['event']): AlarmEventItem {
  return {
    id: source.id,
    ruleId: source.ruleId,
    pointId: source.pointId,
    equipId: source.equipId ?? undefined,
    level: source.level,
    status: source.status as AlarmEvent['status'],
    triggerValue: source.triggerValue ?? null,
    triggeredAt: source.triggeredAt,
    clearedAt: source.clearedAt ?? undefined,
    ackedAt: source.ackedAt ?? undefined,
    occurrenceCount: source.occurrenceCount ?? 1,
    source: source.source as AlarmEvent['source'],
    ruleName: source.ruleName ?? null,
    pointName: source.pointName ?? null,
  }
}

/** 告警声音：用 Web Audio 合成双音，避免依赖音频资源文件。 */
export function playAlarmSound(): void {
  const AudioCtor =
    typeof window === 'undefined'
      ? undefined
      : (window.AudioContext ??
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext)
  if (AudioCtor == null) {
    return
  }
  try {
    const context = new AudioCtor()
    for (let index = 0; index < 2; index += 1) {
      const oscillator = context.createOscillator()
      const gain = context.createGain()
      oscillator.type = 'sine'
      oscillator.frequency.value = index === 0 ? 880 : 660
      gain.gain.setValueAtTime(0.12, context.currentTime + index * 0.22)
      oscillator.connect(gain)
      gain.connect(context.destination)
      oscillator.start(context.currentTime + index * 0.22)
      oscillator.stop(context.currentTime + index * 0.22 + 0.18)
    }
    void context.close()
  } catch {
    // 浏览器未解锁音频时忽略，不影响告警展示
  }
}
