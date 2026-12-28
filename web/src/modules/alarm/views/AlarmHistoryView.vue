<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">历史告警</h2>
        <p class="page-subtitle">按时间、状态与级别检索已发生的告警，用于追溯、分析与导出</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="filtered.length === 0" @click="exportCsv">导出 CSV</el-button>
        <el-button :loading="loading" @click="search">刷新</el-button>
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
            style="width: 150px"
          />
          <el-date-picker
            v-model="to"
            type="date"
            placeholder="结束日期"
            value-format="YYYY-MM-DD"
            style="width: 150px"
          />
          <el-button-group>
            <el-button
              v-for="option in QUICK_RANGES"
              :key="option.key"
              size="small"
              :type="quickRange === option.key ? 'primary' : 'default'"
              @click="applyQuickRange(option.key)"
            >
              {{ option.label }}
            </el-button>
          </el-button-group>
          <el-select v-model="status" placeholder="全部状态" style="width: 140px">
            <el-option label="全部状态" value="" />
            <el-option label="活动未确认" value="ACTIVE_UNACK" />
            <el-option label="活动已确认" value="ACTIVE_ACK" />
            <el-option label="已恢复未确认" value="CLEARED_UNACK" />
            <el-option label="已关闭" value="CLOSED" />
          </el-select>
          <el-select v-model="level" placeholder="全部级别" style="width: 120px">
            <el-option label="全部级别" value="" />
            <el-option label="1 紧急" value="1" />
            <el-option label="2 重要" value="2" />
            <el-option label="3 一般" value="3" />
            <el-option label="4 提示" value="4" />
          </el-select>
          <el-input
            v-model.trim="keyword"
            placeholder="搜索规则或点位"
            clearable
            style="width: 180px"
          />
          <el-button type="primary" :disabled="loading" @click="search">查询</el-button>
          <el-button :disabled="loading" @click="resetFilters">重置</el-button>
        </div>
        <span class="hint">已加载 {{ items.length }} 条，当前显示 {{ filtered.length }} 条</span>
      </div>
      <div class="panel-body">
        <el-table
          v-loading="loading"
          :data="filtered"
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
          <el-table-column label="规则 / 点位" min-width="200">
            <template #default="{ row }">
              <div class="rule-name">{{ row.ruleName ?? '告警规则' }}</div>
              <div class="point-name">{{ row.pointName ?? row.pointId }}</div>
            </template>
          </el-table-column>
          <el-table-column label="触发值" width="100">
            <template #default="{ row }">{{ row.triggerValue ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="次数" width="70">
            <template #default="{ row }">{{ row.occurrenceCount ?? 1 }}</template>
          </el-table-column>
          <el-table-column label="来源" width="90">
            <template #default="{ row }">
              <span class="hint">{{ row.source === 'AI' ? 'AI 分析' : '规则触发' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="130">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">
                {{ statusLabel(row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="恢复时间" width="170">
            <template #default="{ row }">
              {{ row.clearedAt == null ? '—' : formatTime(row.clearedAt) }}
            </template>
          </el-table-column>
          <el-table-column label="确认时间" width="170">
            <template #default="{ row }">
              {{ row.ackedAt == null ? '—' : formatTime(row.ackedAt) }}
            </template>
          </el-table-column>
          <el-table-column label="处置备注" min-width="150">
            <template #default="{ row }">
              <span v-if="row.note != null && row.note !== ''" class="note" :title="row.note">
                {{ row.note }}
              </span>
              <span v-else class="empty-inline">—</span>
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

type QuickRangeKey = 'today' | '7d' | '30d'

const QUICK_RANGES: { key: QuickRangeKey; label: string; days: number }[] = [
  { key: 'today', label: '今天', days: 1 },
  { key: '7d', label: '近 7 天', days: 7 },
  { key: '30d', label: '近 30 天', days: 30 },
]

const items = ref<AlarmEventItem[]>([])

const nextCursor = ref<string | null>(null)

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const from = ref<string | null>('')

const to = ref<string | null>('')

const status = ref<AlarmEventStatus | ''>('')

const level = ref('')

const keyword = ref('')

const quickRange = ref<QuickRangeKey | ''>('')

const filtered = computed(() => {
  const text = keyword.value.toLowerCase()
  return items.value.filter((event) => {
    if (level.value !== '' && event.level !== Number(level.value)) {
      return false
    }
    if (text === '') {
      return true
    }
    return (
      (event.ruleName ?? '').toLowerCase().includes(text) ||
      (event.pointName ?? '').toLowerCase().includes(text)
    )
  })
})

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
      to: toIso(to.value, true),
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
      to: toIso(to.value, true),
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

function applyQuickRange(key: QuickRangeKey): void {
  const days = QUICK_RANGES.find((option) => option.key === key)?.days ?? 1
  quickRange.value = key
  const end = new Date()
  const start = new Date(end.getTime() - (days - 1) * 24 * 60 * 60 * 1000)
  from.value = formatDate(start)
  to.value = formatDate(end)
  void search()
}

function resetFilters(): void {
  from.value = ''
  to.value = ''
  status.value = ''
  level.value = ''
  keyword.value = ''
  quickRange.value = ''
  void search()
}

function formatDate(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}

/** 结束日期按当天 23:59:59 处理，避免漏掉当天告警。 */
function toIso(local: string | null, endOfDay = false): string | undefined {
  if (local == null || local === '') {
    return undefined
  }
  const suffix = endOfDay ? 'T23:59:59' : 'T00:00:00'
  const date = new Date(`${local}${suffix}`)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

function exportCsv(): void {
  if (filtered.value.length === 0) {
    return
  }
  const header = [
    '级别',
    '触发时间',
    '规则',
    '点位',
    '触发值',
    '次数',
    '来源',
    '状态',
    '恢复时间',
    '确认时间',
    '关闭时间',
    '处置备注',
  ]
  const rows = filtered.value.map((event) => [
    levelLabel(event.level),
    formatTime(event.triggeredAt),
    event.ruleName ?? '',
    event.pointName ?? event.pointId,
    event.triggerValue ?? '',
    String(event.occurrenceCount ?? 1),
    event.source === 'AI' ? 'AI 分析' : '规则触发',
    statusLabel(event.status),
    event.clearedAt == null ? '' : formatTime(event.clearedAt),
    event.ackedAt == null ? '' : formatTime(event.ackedAt),
    event.closedAt == null ? '' : formatTime(event.closedAt),
    event.note ?? '',
  ])
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `alarm-history-${formatDate(new Date())}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

function levelLabel(value: number): string {
  return { 1: '紧急', 2: '重要', 3: '一般', 4: '提示' }[value] ?? String(value)
}

function levelTagType(value: number): 'danger' | 'warning' | 'primary' | 'info' {
  if (value === 1) {
    return 'danger'
  }
  if (value === 2) {
    return 'warning'
  }
  if (value === 3) {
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
.pager {
  display: flex;
  justify-content: center;
  padding-top: 12px;
}

.rule-name {
  font-weight: 500;
}

.point-name {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.note {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
  color: var(--bms-text-secondary);
}
</style>
