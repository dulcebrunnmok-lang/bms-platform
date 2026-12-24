<template>
  <section class="alarm-history">
    <header class="toolbar">
      <h2>历史告警</h2>
      <label>
        <span>开始</span>
        <input v-model="from" type="datetime-local" />
      </label>
      <label>
        <span>结束</span>
        <input v-model="to" type="datetime-local" />
      </label>
      <label>
        <span>状态</span>
        <select v-model="status">
          <option value="">全部</option>
          <option value="ACTIVE_UNACK">活动未确认</option>
          <option value="ACTIVE_ACK">活动已确认</option>
          <option value="CLEARED_UNACK">已恢复未确认</option>
          <option value="CLOSED">已关闭</option>
        </select>
      </label>
      <button class="primary" type="button" :disabled="loading" @click="search">查询</button>
    </header>

    <p v-if="errorMessage != null" class="error">{{ errorMessage }}</p>
    <p v-if="loading && items.length === 0" class="hint">加载中…</p>
    <p v-else-if="items.length === 0" class="hint">没有符合条件的告警。</p>

    <table v-else class="history-table">
      <thead>
        <tr>
          <th>级别</th>
          <th>触发时间</th>
          <th>规则 / 点位</th>
          <th>触发值</th>
          <th>次数</th>
          <th>状态</th>
          <th>恢复时间</th>
          <th>确认时间</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="event in items" :key="event.id">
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
          <td class="time">{{ event.clearedAt == null ? '—' : formatTime(event.clearedAt) }}</td>
          <td class="time">{{ event.ackedAt == null ? '—' : formatTime(event.ackedAt) }}</td>
        </tr>
      </tbody>
    </table>

    <div v-if="nextCursor != null" class="more">
      <button class="ghost" type="button" :disabled="loading" @click="loadMore">加载更多</button>
    </div>
  </section>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'

import { alarmApi, type AlarmEventItem, type AlarmEventStatus } from '@/api/alarm'

const items = ref<AlarmEventItem[]>([])

const nextCursor = ref<string | null>(null)

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const from = ref('')

const to = ref('')

const status = ref<AlarmEventStatus | ''>('')

onMounted(() => {
  void search()
})

async function search(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const page = await alarmApi.history({
      size: 30,
      from: toIso(from.value),
      to: toIso(to.value),
      status: status.value === '' ? undefined : status.value,
    })
    items.value = page.items
    nextCursor.value = page.nextCursor ?? null
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '查询历史告警失败'
  } finally {
    loading.value = false
  }
}

async function loadMore(): Promise<void> {
  if (nextCursor.value == null) {
    return
  }
  loading.value = true
  try {
    const page = await alarmApi.history({
      cursor: nextCursor.value,
      size: 30,
      from: toIso(from.value),
      to: toIso(to.value),
      status: status.value === '' ? undefined : status.value,
    })
    items.value = [...items.value, ...page.items]
    nextCursor.value = page.nextCursor ?? null
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载更多失败'
  } finally {
    loading.value = false
  }
}

function toIso(local: string): string | undefined {
  if (local === '') {
    return undefined
  }
  const date = new Date(local)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

function levelLabel(level: number): string {
  return { 1: '紧急', 2: '重要', 3: '一般', 4: '提示' }[level] ?? String(level)
}

function statusLabel(value: string): string {
  const labels: Record<string, string> = {
    ACTIVE_UNACK: '活动未确认',
    ACTIVE_ACK: '活动已确认',
    CLEARED_UNACK: '已恢复未确认',
    CLOSED: '已关闭',
  }
  return labels[value] ?? value
}

function formatTime(raw: string): string {
  const date = new Date(raw)
  return Number.isNaN(date.getTime()) ? raw : date.toLocaleString()
}
</script>

<style scoped>
.alarm-history {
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

.toolbar label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

input,
select {
  height: 28px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 13px;
  padding: 0 6px;
}

.primary,
.ghost {
  height: 28px;
  padding: 0 12px;
  border-radius: 4px;
  font-size: 13px;
  cursor: pointer;
}

.primary {
  border: 1px solid #2563eb;
  background: #2563eb;
  color: #fff;
}

.ghost {
  border: 1px solid var(--bms-border);
  background: var(--bms-bg);
  color: var(--bms-text);
}

.history-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.history-table th,
.history-table td {
  border-bottom: 1px solid var(--bms-border);
  padding: 7px 8px;
  text-align: left;
  vertical-align: top;
}

.history-table th {
  color: var(--bms-text-secondary);
  font-weight: 500;
  background: var(--bms-bg-muted);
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

.more {
  margin-top: 12px;
  text-align: center;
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
