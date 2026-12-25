<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">AI 能耗异常</h2>
        <p class="page-subtitle">
          查看 AI 模型识别的能耗异常，反馈结果会回流用于修正基线，误报不会影响告警与结算
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="search">刷新</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">范围内异常</div>
        <div class="stat-value">{{ total }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">待反馈</div>
        <div class="stat-value">{{ pendingCount }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已确认真实异常</div>
        <div class="stat-value">{{ confirmedCount }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已标记误报</div>
        <div class="stat-value">{{ falsePositiveCount }}<span class="stat-unit">条</span></div>
      </li>
    </ul>

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-date-picker
          v-model="range"
          type="daterange"
          unlink-panels
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 260px"
        />
        <el-select v-model="feedbackFilter" clearable placeholder="反馈状态" style="width: 150px">
          <el-option label="待反馈" value="NONE" />
          <el-option label="已确认" value="CONFIRMED" />
          <el-option label="误报" value="FALSE_POSITIVE" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <span class="spacer" />
        <span class="hint">默认近 7 天，最多按页展示 100 条</span>
      </div>
    </section>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <el-table
        v-loading="loading"
        :data="anomalies"
        size="small"
        border
        empty-text="所选范围内没有能耗异常"
      >
        <el-table-column label="发生时间" width="180">
          <template #default="{ row }">{{ formatTime(row.at) }}</template>
        </el-table-column>
        <el-table-column label="计量表" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ meterLabel(row.meterId) }}</template>
        </el-table-column>
        <el-table-column label="实际用量" width="110" align="right">
          <template #default="{ row }">
            <span class="num">{{ formatNumber(row.actualUsage) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="AI 基线" width="110" align="right">
          <template #default="{ row }">
            <span class="num">{{ formatNumber(row.expectedUsage) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="偏差" width="110" align="right">
          <template #default="{ row }">
            <span class="num" :class="deviationTone(row)">{{ formatDeviation(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="异常分" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="scoreTone(row.score)">{{ formatScore(row.score) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="原因" min-width="140">
          <template #default="{ row }">{{ reasonLabel(row.reason) }}</template>
        </el-table-column>
        <el-table-column label="反馈" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="feedbackTone(row.feedback)">
              {{ feedbackLabel(row.feedback) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <template v-if="canFeedback && (row.feedback ?? 'NONE') === 'NONE'">
              <el-button link type="primary" @click="submitFeedback(row, 'CONFIRMED')">
                确认异常
              </el-button>
              <el-button link type="danger" @click="submitFeedback(row, 'FALSE_POSITIVE')">
                标记误报
              </el-button>
            </template>
            <span v-else class="hint">已处理</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="loadAnomalies"
          @size-change="onPageSizeChange"
        />
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'

import { aiApi, type Anomaly, type AnomalyFeedback } from '@/api/ai'
import { energyApi, type EnergyMeterNode } from '@/api/energy'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const canFeedback = computed(() => auth.hasPermission('ai:anomaly:feedback'))

const anomalies = ref<Anomaly[]>([])
const loading = ref(false)
const errorMessage = ref<string | null>(null)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const pendingCount = ref(0)
const confirmedCount = ref(0)
const falsePositiveCount = ref(0)
const feedbackFilter = ref<'' | AnomalyFeedback | 'NONE' | undefined>('')
const range = ref<[string, string] | null>(defaultRange())
const meterNames = ref<Record<string, string>>({})

onMounted(() => {
  void loadAnomalies()
  void loadMeters()
})

watch(
  () => auth.activeProjectId,
  () => {
    page.value = 1
    void loadAnomalies()
    void loadMeters()
  },
)

watch(feedbackFilter, () => {
  page.value = 1
  void loadAnomalies()
})

function search(): void {
  page.value = 1
  void loadAnomalies()
}

async function loadAnomalies(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  const fromRange = range.value ?? defaultRange()
  const from = toIso(fromRange[0], false)
  const to = toIso(fromRange[1], true)
  const feedback =
    feedbackFilter.value == null || feedbackFilter.value === '' ? undefined : feedbackFilter.value
  try {
    const [result, pending, confirmed, falsePositive] = await Promise.all([
      aiApi.listAnomalies({
        from,
        to,
        feedback,
        page: page.value,
        size: pageSize.value,
      }),
      aiApi.listAnomalies({ from, to, feedback: 'NONE', page: 1, size: 1 }),
      aiApi.listAnomalies({ from, to, feedback: 'CONFIRMED', page: 1, size: 1 }),
      aiApi.listAnomalies({ from, to, feedback: 'FALSE_POSITIVE', page: 1, size: 1 }),
    ])
    anomalies.value = result.items
    total.value = result.total
    pendingCount.value = pending.total
    confirmedCount.value = confirmed.total
    falsePositiveCount.value = falsePositive.total
  } catch (error) {
    anomalies.value = []
    total.value = 0
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function onPageSizeChange(): void {
  page.value = 1
  void loadAnomalies()
}

async function loadMeters(): Promise<void> {
  try {
    const tree = await energyApi.meterTree()
    const map: Record<string, string> = {}
    flatten(tree, map)
    meterNames.value = map
  } catch {
    meterNames.value = {}
  }
}

function flatten(nodes: EnergyMeterNode[], target: Record<string, string>): void {
  for (const node of nodes) {
    target[node.meter.id] = `${node.meter.name}（${node.meter.code}）`
    flatten(node.children ?? [], target)
  }
}

async function submitFeedback(anomaly: Anomaly, feedback: AnomalyFeedback): Promise<void> {
  try {
    const updated = await aiApi.feedback(anomaly.id, feedback)
    anomalies.value = anomalies.value.map((item) => (item.id === updated.id ? updated : item))
    ElMessage.success(feedback === 'CONFIRMED' ? '已确认为真实异常' : '已标记为误报')
    await loadAnomalies()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function meterLabel(id: string): string {
  return meterNames.value[id] ?? id
}

function reasonLabel(reason: string | undefined): string {
  if (reason == null || reason === '') {
    return '用量异常'
  }
  const labels: Record<string, string> = {
    NIGHT_NOT_OFF: '夜间未关闭',
    USAGE_SPIKE: '用量突增',
  }
  return labels[reason] ?? reason
}

function feedbackLabel(feedback: string | undefined): string {
  if (feedback === 'CONFIRMED') {
    return '已确认'
  }
  if (feedback === 'FALSE_POSITIVE') {
    return '误报'
  }
  return '待反馈'
}

function feedbackTone(
  feedback: string | undefined,
): 'success' | 'info' | 'danger' | 'warning' {
  if (feedback === 'CONFIRMED') {
    return 'success'
  }
  if (feedback === 'FALSE_POSITIVE') {
    return 'info'
  }
  return 'warning'
}

function scoreTone(score: number): 'danger' | 'warning' | 'info' {
  if (score >= 0.8) {
    return 'danger'
  }
  return score >= 0.5 ? 'warning' : 'info'
}

function formatScore(score: number): string {
  return score.toFixed(2)
}

function formatNumber(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return String(Math.round(value * 100) / 100)
}

function formatDeviation(anomaly: Anomaly): string {
  if (anomaly.expectedUsage === 0) {
    return '—'
  }
  const ratio = ((anomaly.actualUsage - anomaly.expectedUsage) / anomaly.expectedUsage) * 100
  return `${ratio > 0 ? '+' : ''}${Math.round(ratio * 10) / 10}%`
}

function deviationTone(anomaly: Anomaly): string {
  return anomaly.actualUsage > anomaly.expectedUsage ? 'deviation-up' : 'deviation-down'
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function defaultRange(): [string, string] {
  const to = new Date()
  const from = new Date(to.getTime() - 6 * 24 * 60 * 60 * 1000)
  return [localDate(from), localDate(to)]
}

function localDate(date: Date): string {
  const year = date.getFullYear()
  const month = `${date.getMonth() + 1}`.padStart(2, '0')
  const day = `${date.getDate()}`.padStart(2, '0')
  return `${year}-${month}-${day}`
}

function toIso(value: string, endOfDay: boolean): string {
  const suffix = endOfDay ? 'T23:59:59' : 'T00:00:00'
  return new Date(`${value}${suffix}`).toISOString()
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载失败，请稍后重试'
}
</script>

<style scoped>
.num {
  font-variant-numeric: tabular-nums;
}

.deviation-up {
  color: var(--bms-danger);
}

.deviation-down {
  color: var(--bms-success);
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 16px;
  border-top: 1px solid var(--bms-border);
}
</style>
