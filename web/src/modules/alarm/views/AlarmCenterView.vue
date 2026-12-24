<template>
  <section class="alarm-center">
    <header class="toolbar">
      <h2>活动告警</h2>
      <span class="count" :class="{ danger: alarm.unackedCount > 0 }">
        未确认 {{ alarm.unackedCount }} / 活动 {{ alarm.active.length }}
      </span>
      <label class="level-filter">
        <span>级别</span>
        <select v-model="levelFilter">
          <option value="">全部</option>
          <option value="1">1 紧急</option>
          <option value="2">2 重要</option>
          <option value="3">3 一般</option>
          <option value="4">4 提示</option>
        </select>
      </label>
      <label class="sound-toggle">
        <input
          type="checkbox"
          :checked="alarm.soundEnabled"
          @change="onSoundChange"
        />
        <span>告警声音</span>
      </label>
      <button class="ghost" type="button" :disabled="alarm.loading" @click="reload">
        刷新
      </button>
      <button
        class="primary"
        type="button"
        :disabled="alarm.selectedIds.length === 0"
        @click="onBatchAck"
      >
        批量确认（{{ alarm.selectedIds.length }}）
      </button>
    </header>

    <p v-if="alarm.errorMessage != null" class="error">{{ alarm.errorMessage }}</p>
    <p v-if="alarm.loading" class="hint">加载中…</p>
    <p v-else-if="filtered.length === 0" class="hint">当前没有活动告警。</p>

    <table v-else class="alarm-table">
      <thead>
        <tr>
          <th class="col-check">
            <input
              type="checkbox"
              :checked="allSelected"
              aria-label="全选"
              @change="toggleAll"
            />
          </th>
          <th>级别</th>
          <th>触发时间</th>
          <th>规则 / 点位</th>
          <th>触发值</th>
          <th>次数</th>
          <th>状态</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="event in filtered" :key="event.id">
          <td class="col-check">
            <input
              type="checkbox"
              :checked="alarm.selectedIds.includes(event.id)"
              :aria-label="`选择告警 ${event.id}`"
              @change="alarm.toggleSelected(event.id)"
            />
          </td>
          <td>
            <span class="level" :class="`level-${event.level}`">{{ levelLabel(event.level) }}</span>
          </td>
          <td class="time">{{ formatTime(event.triggeredAt) }}</td>
          <td>
            <div class="rule-name">{{ event.ruleName ?? '告警规则' }}</div>
            <div class="point-name">{{ event.pointName ?? event.pointId }}</div>
          </td>
          <td>{{ event.triggerValue ?? '—' }}</td>
          <td>{{ event.occurrenceCount ?? 1 }}</td>
          <td>{{ statusLabel(event.status) }}</td>
          <td class="actions">
            <button
              v-if="event.status === 'ACTIVE_UNACK'"
              class="link"
              type="button"
              @click="onAck(event)"
            >
              确认
            </button>
            <button class="link muted" type="button" @click="onClose(event)">关闭</button>
          </td>
        </tr>
      </tbody>
    </table>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'

import type { AlarmEventItem } from '@/api/alarm'
import { useAlarmStore } from '@/stores/alarms'
import { useAuthStore } from '@/stores/auth'

const alarm = useAlarmStore()
const auth = useAuthStore()

const levelFilter = ref('')

const filtered = computed(() =>
  levelFilter.value === ''
    ? alarm.sorted
    : alarm.sorted.filter((event) => event.level === Number(levelFilter.value)),
)

const allSelected = computed(
  () =>
    filtered.value.length > 0 &&
    filtered.value.every((event) => alarm.selectedIds.includes(event.id)),
)

onMounted(async () => {
  alarm.ensurePushListener()
  await alarm.loadActive()
})

onBeforeUnmount(() => {
  alarm.setSelected([])
})

watch(
  () => auth.activeProjectId,
  () => {
    alarm.setSelected([])
    void alarm.loadActive()
  },
)

async function reload(): Promise<void> {
  await alarm.loadActive()
}

function toggleAll(): void {
  alarm.setSelected(allSelected.value ? [] : filtered.value.map((event) => event.id))
}

function onSoundChange(event: Event): void {
  alarm.setSoundEnabled((event.target as HTMLInputElement).checked)
}

async function onAck(event: AlarmEventItem): Promise<void> {
  try {
    await alarm.ack(event.id)
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '确认告警失败')
  }
}

async function onClose(event: AlarmEventItem): Promise<void> {
  if (!window.confirm(`确认关闭“${event.ruleName ?? '该告警'}”吗？关闭后不再参与活动告警统计。`)) {
    return
  }
  try {
    await alarm.close(event.id, '人工关闭')
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '关闭告警失败')
  }
}

async function onBatchAck(): Promise<void> {
  try {
    const succeeded = await alarm.batchAck('批量确认')
    if (succeeded > 0) {
      window.alert(`已确认 ${succeeded} 条告警`)
    }
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '批量确认失败')
  }
}

function levelLabel(level: number): string {
  return { 1: '紧急', 2: '重要', 3: '一般', 4: '提示' }[level] ?? String(level)
}

function statusLabel(status: string): string {
  const labels: Record<string, string> = {
    ACTIVE_UNACK: '活动未确认',
    ACTIVE_ACK: '活动已确认',
    CLEARED_UNACK: '已恢复未确认',
    CLOSED: '已关闭',
  }
  return labels[status] ?? status
}

function formatTime(raw: string): string {
  const date = new Date(raw)
  return Number.isNaN(date.getTime()) ? raw : date.toLocaleString()
}
</script>

<style scoped>
.alarm-center {
  background: var(--bms-bg);
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  padding: 14px 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.toolbar h2 {
  margin: 0;
  font-size: 15px;
}

.count {
  color: var(--bms-text-secondary);
  font-size: 13px;
}

.count.danger {
  color: #dc2626;
  font-weight: 600;
}

.level-filter,
.sound-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

select {
  height: 28px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
}

.ghost,
.primary {
  height: 28px;
  padding: 0 12px;
  border-radius: 4px;
  font-size: 13px;
  cursor: pointer;
}

.ghost {
  border: 1px solid var(--bms-border);
  background: var(--bms-bg);
  color: var(--bms-text);
}

.primary {
  border: 1px solid #2563eb;
  background: #2563eb;
  color: #fff;
}

.primary:disabled,
.ghost:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.alarm-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.alarm-table th,
.alarm-table td {
  border-bottom: 1px solid var(--bms-border);
  padding: 7px 8px;
  text-align: left;
  vertical-align: top;
}

.alarm-table th {
  color: var(--bms-text-secondary);
  font-weight: 500;
  background: var(--bms-bg-muted);
}

.col-check {
  width: 30px;
}

.time {
  white-space: nowrap;
  color: var(--bms-text-secondary);
}

.rule-name {
  font-weight: 500;
}

.point-name {
  color: var(--bms-text-secondary);
}

.level {
  display: inline-block;
  min-width: 34px;
  padding: 1px 6px;
  border-radius: 10px;
  font-size: 12px;
  text-align: center;
}

.level-1 {
  background: #fee2e2;
  color: #b91c1c;
}

.level-2 {
  background: #ffedd5;
  color: #c2410c;
}

.level-3 {
  background: #fef9c3;
  color: #a16207;
}

.level-4 {
  background: #e0f2fe;
  color: #0369a1;
}

.actions {
  white-space: nowrap;
}

.link {
  border: none;
  background: none;
  color: #2563eb;
  cursor: pointer;
  font-size: 13px;
  padding: 0 4px 0 0;
}

.link.muted {
  color: var(--bms-text-secondary);
}

.hint,
.error {
  margin: 8px 0;
  font-size: 13px;
}

.hint {
  color: var(--bms-text-secondary);
}

.error {
  color: #dc2626;
}
</style>
