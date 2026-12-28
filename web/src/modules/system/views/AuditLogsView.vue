<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">审计日志</h2>
        <p class="page-subtitle">
          所有写操作留痕且只读不可修改；按时间倒序加载，可导出当前查询结果用于回溯
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button :disabled="logs.length === 0" @click="exportCsv">导出 CSV</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">已加载记录</div>
        <div class="stat-value">{{ logs.length }}<span class="stat-unit">条</span></div>
        <p class="stat-note">{{ nextCursor == null ? '已到查询结果末尾' : '可继续加载更多' }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">涉及操作人</div>
        <div class="stat-value">{{ actorCount }}<span class="stat-unit">人</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">涉及动作</div>
        <div class="stat-value">{{ actionCount }}<span class="stat-unit">种</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">时间范围</div>
        <div class="stat-value stat-value-sm">{{ rangeText }}</div>
        <p class="stat-note">按当前已加载记录统计</p>
      </li>
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-select
          v-model="actionFilter"
          placeholder="动作（可输入完整动作码）"
          clearable
          filterable
          allow-create
          default-first-option
          style="width: 260px"
          @change="reload"
        >
          <el-option v-for="code in actionOptions" :key="code" :label="code" :value="code" />
        </el-select>
        <el-select
          v-model="actorFilter"
          placeholder="操作人"
          clearable
          filterable
          style="width: 180px"
          @change="reload"
        >
          <el-option
            v-for="user in users"
            :key="user.id"
            :label="`${user.displayName ?? user.username}（${user.username}）`"
            :value="user.id"
          />
        </el-select>
        <el-date-picker
          v-model="range"
          type="datetimerange"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="width: 380px"
          @change="reload"
        />
        <el-button :loading="loading" @click="reload">查询</el-button>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">单次加载 50 条</span>
      </div>
    </section>

    <section class="panel">
      <el-table
        v-loading="loading"
        :data="logs"
        size="small"
        border
        empty-text="没有符合条件的审计记录"
      >
        <el-table-column label="时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ formatTime(row.at) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.actorId == null" class="empty-inline">系统</span>
            <span v-else>{{ actorLabel(row.actorId) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="动作" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.action }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="对象" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.target">{{ row.target }}</span>
            <span v-else class="empty-inline">—</span>
          </template>
        </el-table-column>
        <el-table-column label="来源 IP" width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.ip ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="详情" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ detailPreview(row.detail) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-foot">
        <span class="hint">
          {{ nextCursor == null ? '已到末尾' : `已加载 ${logs.length} 条，还有更多记录` }}
        </span>
        <el-button :disabled="nextCursor == null" :loading="loading" @click="loadMore">
          加载更多
        </el-button>
      </div>
    </section>

    <el-drawer v-model="detailVisible" title="审计详情" size="480px">
      <template v-if="detail != null">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="记录 ID">
            <span class="mono">{{ detail.id }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="时间">{{ formatTime(detail.at) }}</el-descriptions-item>
          <el-descriptions-item label="操作人">
            {{ detail.actorId == null ? '系统' : actorLabel(detail.actorId) }}
          </el-descriptions-item>
          <el-descriptions-item label="动作">
            <el-tag size="small" effect="plain">{{ detail.action }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="对象">
            <span class="mono">{{ detail.target ?? '—' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="来源 IP">
            <span class="mono">{{ detail.ip ?? '—' }}</span>
          </el-descriptions-item>
        </el-descriptions>
        <h4 class="detail-title">请求详情</h4>
        <pre class="detail-json">{{ prettyDetail }}</pre>
      </template>
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'

import { iamApi, type AuditLog, type User } from '@/api/iam'
import { ApiError } from '@/api/http'

const logs = ref<AuditLog[]>([])
const users = ref<User[]>([])
const actors = ref<Record<string, string>>({})
const loading = ref(false)
const errorMessage = ref<string | null>(null)

const actionFilter = ref('')
const actorFilter = ref('')
const range = ref<[Date, Date] | null>(null)
const nextCursor = ref<string | null>(null)

const detailVisible = ref(false)
const detail = ref<AuditLog | null>(null)

/** 动作下拉建议：来自当前已加载记录，仍支持直接输入完整动作码。 */
const actionOptions = computed(() => [...new Set(logs.value.map((log) => log.action))].sort())

const actorCount = computed(
  () => new Set(logs.value.map((log) => log.actorId ?? 'system')).size,
)

const actionCount = computed(() => new Set(logs.value.map((log) => log.action)).size)

const rangeText = computed(() => {
  if (logs.value.length === 0) {
    return '—'
  }
  const times = logs.value
    .map((log) => new Date(log.at).getTime())
    .filter((value) => !Number.isNaN(value))
  if (times.length === 0) {
    return '—'
  }
  const newest = new Date(Math.max(...times))
  const oldest = new Date(Math.min(...times))
  return `${shortDate(oldest)} → ${shortDate(newest)}`
})

const hasFilter = computed(
  () => actionFilter.value.trim() !== '' || actorFilter.value !== '' || range.value != null,
)

const prettyDetail = computed(() =>
  detail.value?.detail == null ? '—' : JSON.stringify(detail.value.detail, null, 2),
)

onMounted(() => {
  void loadUsers()
  void reload()
})

async function loadUsers(): Promise<void> {
  try {
    users.value = (await iamApi.listUsers({ page: 1, size: 200 })).items
    const map: Record<string, string> = {}
    for (const user of users.value) {
      map[user.id] = user.displayName == null ? user.username : `${user.displayName}（${user.username}）`
    }
    actors.value = map
  } catch {
    users.value = []
    actors.value = {}
  }
}

async function fetchPage(cursor?: string): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const slice = await iamApi.listAuditLogs({
      cursor,
      size: 50,
      action: actionFilter.value.trim() === '' ? undefined : actionFilter.value.trim(),
      actorId: actorFilter.value === '' ? undefined : actorFilter.value,
      from: range.value?.[0]?.toISOString(),
      to: range.value?.[1]?.toISOString(),
    })
    logs.value = cursor == null ? slice.items : [...logs.value, ...slice.items]
    nextCursor.value = slice.nextCursor ?? null
  } catch (error) {
    if (cursor == null) {
      logs.value = []
      nextCursor.value = null
    }
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function reload(): Promise<void> {
  nextCursor.value = null
  await fetchPage()
}

async function loadMore(): Promise<void> {
  if (nextCursor.value == null) {
    return
  }
  await fetchPage(nextCursor.value)
}

function resetFilters(): void {
  actionFilter.value = ''
  actorFilter.value = ''
  range.value = null
  void reload()
}

function openDetail(log: AuditLog): void {
  detail.value = log
  detailVisible.value = true
}

function actorLabel(id: string): string {
  return actors.value[id] ?? id
}

function detailPreview(value: Record<string, unknown> | null | undefined): string {
  if (value == null) {
    return '—'
  }
  const parts = Object.entries(value)
    .slice(0, 2)
    .map(([key, item]) => `${key}=${typeof item === 'string' ? item : JSON.stringify(item)}`)
  const suffix = Object.keys(value).length > 2 ? ' …' : ''
  return `${parts.join(' · ')}${suffix}`
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('zh-CN', { hour12: false })
}

function shortDate(value: Date): string {
  const month = String(value.getMonth() + 1).padStart(2, '0')
  const day = String(value.getDate()).padStart(2, '0')
  const hour = String(value.getHours()).padStart(2, '0')
  const minute = String(value.getMinutes()).padStart(2, '0')
  return `${month}-${day} ${hour}:${minute}`
}

function formatDate(value: Date): string {
  const month = String(value.getMonth() + 1).padStart(2, '0')
  const day = String(value.getDate()).padStart(2, '0')
  return `${value.getFullYear()}-${month}-${day}`
}

function exportCsv(): void {
  if (logs.value.length === 0) {
    return
  }
  const header = ['时间', '操作人', '动作', '对象', '来源 IP', '详情']
  const rows = logs.value.map((log) => [
    formatTime(log.at),
    log.actorId == null ? '系统' : actorLabel(log.actorId),
    log.action,
    log.target ?? '',
    log.ip ?? '',
    log.detail == null ? '' : JSON.stringify(log.detail),
  ])
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `audit-logs-${formatDate(new Date())}.csv`
  link.click()
  URL.revokeObjectURL(url)
  ElMessage.success(`已导出 ${logs.value.length} 条记录`)
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.stat-value-sm {
  font-size: 16px;
  line-height: 1.6;
}

.table-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 12px;
}

.detail-title {
  margin: 20px 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.detail-json {
  margin: 0;
  padding: 12px;
  max-height: 420px;
  overflow: auto;
  background: var(--bms-bg-muted);
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  font-family: 'JetBrains Mono', Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
