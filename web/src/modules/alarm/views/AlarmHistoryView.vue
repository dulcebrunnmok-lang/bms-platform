<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">历史告警</h2>
        <p class="page-subtitle">按时间与状态检索已发生的告警，仅用于追溯与分析</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="loading" @click="search">刷新</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">已加载告警</div>
        <div class="stat-value">{{ items.length }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">紧急（1 级）</div>
        <div class="stat-value">{{ urgentCount }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">活动未确认</div>
        <div class="stat-value">{{ unackedCount }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已关闭</div>
        <div class="stat-value">{{ closedCount }}</div>
      </li>
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage ?? ''"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <div class="panel-head">
        <div class="filter-bar">
          <el-date-picker
            v-model="from"
            type="date"
            placeholder="开始日期"
            value-format="YYYY-MM-DD"
            style="width: 160px"
          />
          <el-date-picker
            v-model="to"
            type="date"
            placeholder="结束日期"
            value-format="YYYY-MM-DD"
            style="width: 160px"
          />
          <el-select v-model="status" placeholder="全部状态" style="width: 160px">
            <el-option label="全部状态" value="" />
            <el-option label="活动未确认" value="ACTIVE_UNACK" />
            <el-option label="活动已确认" value="ACTIVE_ACK" />
            <el-option label="已恢复未确认" value="CLEARED_UNACK" />
            <el-option label="已关闭" value="CLOSED" />
          </el-select>
          <el-button type="primary" :disabled="loading" @click="search">查询</el-button>
        </div>
        <span class="hint">已加载 {{ items.length }} 条</span>
      </div>
      <div class="panel-body">
        <el-table
          v-loading="loading"
          :data="items"
          size="small"
          border
          empty-text="没有符合条件的告警"
        >
          <el-table-column label="级别" width="90">
            <template #default="{ row }">
              <el-tag :type="levelTagType(row.level)" size="small">{{ levelLabel(row.level) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="触发时间" width="180">
            <template #default="{ row }">{{ formatTime(row.triggeredAt) }}</template>
          </el-table-column>
          <el-table-column label="规则 / 点位" min-width="220">
            <template #default="{ row }">
              <div class="rule-name">{{ row.ruleName ?? '告警规则' }}</div>
              <div class="point-name">{{ row.pointName ?? row.pointId }}</div>
            </template>
          </el-table-column>
          <el-table-column label="触发值" width="110">
            <template #default="{ row }">{{ row.triggerValue ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="次数" width="80">
            <template #default="{ row }">{{ row.occurrenceCount ?? 1 }}</template>
          </el-table-column>
          <el-table-column label="状态" width="130">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">
                {{ statusLabel(row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="恢复时间" width="180">
            <template #default="{ row }">
              {{ row.clearedAt == null ? '—' : formatTime(row.clearedAt) }}
            </template>
          </el-table-column>
          <el-table-column label="确认时间" width="180">
            <template #default="{ row }">
              {{ row.ackedAt == null ? '—' : formatTime(row.ackedAt) }}
            </template>
          </el-table-column>
        </el-table>
        <div v-if="nextCursor != null" class="pager">
          <el-button :loading="loading" @click="loadMore">加载更多</el-button>
        </div>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'

import { alarmApi, type AlarmEventItem, type AlarmEventStatus } from '@/api/alarm'

const items = ref<AlarmEventItem[]>([])

const nextCursor = ref<string | null>(null)

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const from = ref<string | null>('')

const to = ref<string | null>('')

const status = ref<AlarmEventStatus | ''>('')

const urgentCount = computed(() => items.value.filter((event) => event.level === 1).length)

const unackedCount = computed(
  () => items.value.filter((event) => event.status === 'ACTIVE_UNACK').length,
)

const closedCount = computed(() => items.value.filter((event) => event.status === 'CLOSED').length)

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

function toIso(local: string | null): string | undefined {
  if (local == null || local === '') {
    return undefined
  }
  const date = new Date(local)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

function levelLabel(level: number): string {
  return { 1: '紧急', 2: '重要', 3: '一般', 4: '提示' }[level] ?? String(level)
}

function levelTagType(level: number): 'danger' | 'warning' | 'primary' | 'info' {
  if (level === 1) {
    return 'danger'
  }
  if (level === 2) {
    return 'warning'
  }
  if (level === 3) {
    return 'primary'
  }
  return 'info'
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

function statusTagType(value: string): 'danger' | 'warning' | 'success' | 'info' {
  if (value === 'ACTIVE_UNACK') {
    return 'danger'
  }
  if (value === 'ACTIVE_ACK') {
    return 'warning'
  }
  if (value === 'CLOSED') {
    return 'success'
  }
  return 'info'
}

function formatTime(raw: string): string {
  const date = new Date(raw)
  return Number.isNaN(date.getTime()) ? raw : date.toLocaleString()
}
</script>

<style scoped>
.rule-name {
  font-weight: 500;
}

.point-name {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 12px;
}
</style>
