<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">能耗总览</h2>
        <p class="page-subtitle">日结算完成后自动更新，所有数据带质量标识</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="trendItems.length === 0" @click="exportCsv">导出明细</el-button>
        <el-button :loading="loading" @click="reload">刷新</el-button>
      </div>
    </header>

    <div class="filter-bar">
      <span class="filter-item">能源类型</span>
      <el-select v-model="energyType" style="width: 110px">
        <el-option
          v-for="option in ENERGY_TYPES"
          :key="option.value"
          :label="option.label"
          :value="option.value"
        />
      </el-select>
      <span class="filter-item">粒度</span>
      <el-select v-model="granularity" style="width: 90px">
        <el-option label="日" value="DAY" />
        <el-option label="月" value="MONTH" />
      </el-select>
      <span class="filter-item">开始</span>
      <el-date-picker
        v-model="fromDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="开始日期"
        :clearable="false"
        style="width: 150px"
      />
      <span class="filter-item">结束</span>
      <el-date-picker
        v-model="toDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="结束日期"
        :clearable="false"
        style="width: 150px"
      />
      <el-button-group>
        <el-button
          v-for="preset in RANGE_PRESETS"
          :key="preset.key"
          size="small"
          @click="applyPreset(preset.key)"
        >
          {{ preset.label }}
        </el-button>
      </el-button-group>
      <el-button type="primary" :loading="loading" @click="reload">查询</el-button>
    </div>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert
      v-if="incompleteHint != null"
      :title="incompleteHint"
      type="warning"
      :closable="false"
      show-icon
    />

    <ul class="stat-grid">
      <li v-for="item in kpi?.items ?? []" :key="item.code" class="stat-card">
        <span class="stat-label">
          {{ item.name }}
          <QualityTag :quality="item.quality" />
        </span>
        <div class="stat-value">
          {{ formatValue(item.value) }}<span class="stat-unit">{{ item.unit }}</span>
        </div>
        <p v-if="item.note != null" class="stat-note">{{ item.note }}</p>
      </li>
      <li v-if="kpi == null && !loading" class="stat-card">
        <span class="stat-label">暂无指标数据</span>
      </li>
    </ul>

    <div class="chart-grid">
      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">用量趋势与同比</h3>
          <span class="panel-hint">对比周期不完整时会单独提示</span>
        </header>
        <div class="panel-body">
          <div ref="trendEl" class="chart-box"></div>
          <p v-if="trendItems.length === 0" class="empty">暂无用量数据</p>
        </div>
      </section>

      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">分项占比</h3>
          <span class="panel-hint">含“未分配”</span>
        </header>
        <div class="panel-body">
          <div ref="shareEl" class="chart-box"></div>
          <p v-if="shareItems.length === 0" class="empty">暂无分项数据</p>
        </div>
      </section>
    </div>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">数据质量明细</h3>
        <span class="panel-hint">单位：{{ resultUnit === '' ? '—' : resultUnit }}</span>
      </header>
      <div class="panel-body">
        <el-table v-loading="loading" :data="trendItems" size="small" border empty-text="暂无数据">
          <el-table-column label="时间" width="120">
            <template #default="{ row }">{{ row.statTime.slice(0, 10) }}</template>
          </el-table-column>
          <el-table-column :label="`用量（${resultUnit}）`" min-width="140" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.usage) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="碳排放（kgCO₂）" min-width="150" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.carbonKg) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="质量" width="90">
            <template #default="{ row }">
              <QualityTag :quality="row.quality" />
            </template>
          </el-table-column>
          <el-table-column label="同比值" min-width="120" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.compareValue) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="同比" min-width="160" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatPercent(row.compareRatio) }}</span>
              <el-tag
                v-if="row.compareIncomplete"
                class="inline-tag"
                size="small"
                type="warning"
                effect="plain"
              >
                对比不完整
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section v-if="canReadAi" class="panel">
      <header class="panel-head">
        <h3 class="panel-title">AI 能耗异常（近 7 天）</h3>
        <el-button link type="primary" @click="loadAiAnomalies">刷新</el-button>
      </header>
      <div class="panel-body ai-body">
        <el-alert
          v-if="aiHint != null"
          :title="aiHint"
          type="warning"
          :closable="false"
          show-icon
        />
        <el-table :data="aiAnomalies" size="small" border empty-text="近 7 天未发现能耗异常">
          <el-table-column label="时间" width="170">
            <template #default="{ row }">{{ formatAiTime(row.at) }}</template>
          </el-table-column>
          <el-table-column label="表 / 区域" min-width="140">
            <template #default="{ row }">
              <span class="mono">{{ row.meterId }}</span>
            </template>
          </el-table-column>
          <el-table-column label="实际用量" width="110" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.actualUsage) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="基线" width="110" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.expectedUsage) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="分数" width="90" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.score) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="原因" width="120">
            <template #default="{ row }">{{ anomalyReason(row.reason) }}</template>
          </el-table-column>
          <el-table-column label="反馈" min-width="150">
            <template #default="{ row }">
              <div class="ai-feedback">
                <el-tag
                  v-if="row.feedback === 'CONFIRMED'"
                  size="small"
                  type="success"
                  effect="plain"
                >
                  已确认
                </el-tag>
                <el-tag
                  v-else-if="row.feedback === 'FALSE_POSITIVE'"
                  size="small"
                  type="info"
                  effect="plain"
                >
                  误报
                </el-tag>
                <template v-else>
                  <el-button
                    v-if="canFeedbackAi"
                    link
                    size="small"
                    type="primary"
                    @click="feedback(row.id, 'CONFIRMED')"
                  >
                    确认
                  </el-button>
                  <el-button
                    v-if="canFeedbackAi"
                    link
                    size="small"
                    type="danger"
                    @click="feedback(row.id, 'FALSE_POSITIVE')"
                  >
                    误报
                  </el-button>
                </template>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

import {
  energyApi,
  type EnergyCategory,
  type EnergyKpi,
  type EnergyQueryItem,
  type EnergyQueryResult,
  type EnergyType,
} from '@/api/energy'
import { aiApi, type Anomaly } from '@/api/ai'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

import QualityTag from '../components/QualityTag.vue'
import { qualityMeta, qualityPrompt } from '../quality'

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
])

const ENERGY_TYPES: { value: EnergyType; label: string }[] = [
  { value: 'ELEC', label: '电' },
  { value: 'WATER', label: '水' },
  { value: 'GAS', label: '燃气' },
  { value: 'COOLING', label: '冷量' },
  { value: 'HEATING', label: '热量' },
  { value: 'STEAM', label: '蒸汽' },
]

type RangePresetKey = 'month' | '7d' | '30d' | 'year'

const RANGE_PRESETS: { key: RangePresetKey; label: string }[] = [
  { key: 'month', label: '本月' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
  { key: 'year', label: '今年' },
]

const auth = useAuthStore()

const canReadAi = computed(() => auth.hasPermission('ai:anomaly:read'))

const canFeedbackAi = computed(() => auth.hasPermission('ai:anomaly:feedback'))

const energyType = ref<EnergyType>('ELEC')

const granularity = ref<'DAY' | 'MONTH'>('DAY')

const fromDate = ref(defaultFrom())

const toDate = ref(today())

const kpi = ref<EnergyKpi | null>(null)

const result = ref<EnergyQueryResult | null>(null)

const categories = ref<EnergyCategory[]>([])

const shareItems = ref<{ dimId: string; usage: number; quality: string }[]>([])

const loading = ref(false)

const aiAnomalies = ref<Anomaly[]>([])

const aiHint = ref<string | null>(null)

const errorMessage = ref<string | null>(null)

const trendEl = ref<HTMLDivElement | null>(null)

const shareEl = ref<HTMLDivElement | null>(null)

let trendChart: echarts.ECharts | null = null

let shareChart: echarts.ECharts | null = null

const trendItems = computed<EnergyQueryItem[]>(() =>
  [...(result.value?.items ?? [])].sort((left, right) =>
    left.statTime.localeCompare(right.statTime),
  ),
)

const resultUnit = computed(() => result.value?.unit ?? '')

const incompleteHint = computed(() => {
  const broken = trendItems.value.find((item) => qualityPrompt(item) != null)
  if (broken != null) {
    return `${broken.statTime.slice(0, 10)}：${qualityPrompt(broken)}`
  }
  const kpiBroken = (kpi.value?.items ?? []).find((item) => item.quality === 'INCOMPLETE')
  if (kpiBroken != null) {
    return `${kpiBroken.name} 数据不完整，统计只包含有效部分`
  }
  return null
})

onMounted(() => {
  window.addEventListener('resize', resizeCharts)
  void reload()
  void loadAiAnomalies()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeCharts)
  trendChart?.dispose()
  shareChart?.dispose()
  trendChart = null
  shareChart = null
})

watch(
  () => auth.activeProjectId,
  () => {
    kpi.value = null
    result.value = null
    shareItems.value = []
    trendChart?.clear()
    shareChart?.clear()
    void reload()
  },
)

async function reload(): Promise<void> {
  if (fromDate.value > toDate.value) {
    errorMessage.value = '开始日期不能晚于结束日期'
    return
  }
  loading.value = true
  errorMessage.value = null
  const from = toIso(fromDate.value)
  const to = toIso(toDate.value, true)
  try {
    const [kpiResult, trend, categoriesResult, share] = await Promise.all([
      energyApi.kpi(fromDate.value, toDate.value),
      energyApi.query({
        dimension: 'PROJECT',
        energyType: energyType.value,
        granularity: granularity.value,
        from,
        to,
        compare: 'YOY',
      }),
      energyApi.categories(),
      energyApi.query({
        dimension: 'CATEGORY',
        energyType: energyType.value,
        granularity: 'DAY',
        from,
        to,
        compare: 'NONE',
      }),
    ])
    kpi.value = kpiResult
    result.value = trend
    categories.value = categoriesResult
    shareItems.value = aggregate(share.items)
    await nextTick()
    renderTrend()
    renderShare()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function aggregate(items: EnergyQueryItem[]): { dimId: string; usage: number; quality: string }[] {
  const grouped = new Map<string, { dimId: string; usage: number; quality: string }>()
  for (const item of items) {
    const existing = grouped.get(item.dimId)
    if (existing == null) {
      grouped.set(item.dimId, {
        dimId: item.dimId,
        usage: item.usage,
        quality: item.quality,
      })
      continue
    }
    existing.usage += item.usage
    if (item.quality === 'INCOMPLETE') {
      existing.quality = item.quality
    }
  }
  return [...grouped.values()].sort((left, right) => right.usage - left.usage)
}

function renderTrend(): void {
  if (trendEl.value == null) {
    return
  }
  trendChart ??= echarts.init(trendEl.value)
  const items = trendItems.value
  if (items.length === 0) {
    trendChart.clear()
    return
  }
  const labels = items.map((item) => item.statTime.slice(0, 10))
  trendChart.setOption(
    {
      tooltip: { trigger: 'axis' },
      legend: { data: ['本期', '去年同期'] },
      grid: { left: 48, right: 24, top: 36, bottom: 48 },
      xAxis: { type: 'category', data: labels, axisLabel: { fontSize: 11 } },
      yAxis: { type: 'value', name: resultUnit.value },
      series: [
        {
          name: '本期',
          type: 'bar',
          data: items.map((item) => item.usage),
          itemStyle: { color: '#2563eb' },
        },
        {
          name: '去年同期',
          type: 'line',
          smooth: true,
          data: items.map((item) => item.compareValue ?? null),
          itemStyle: { color: '#94a3b8' },
        },
      ],
    },
    true,
  )
}

function renderShare(): void {
  if (shareEl.value == null) {
    return
  }
  shareChart ??= echarts.init(shareEl.value)
  if (shareItems.value.length === 0) {
    shareChart.clear()
    return
  }
  const names = new Map(categories.value.map((item) => [item.code, item.name]))
  shareChart.setOption(
    {
      tooltip: { trigger: 'item', formatter: '{b}：{c}（{d}%）' },
      legend: { bottom: 0, type: 'scroll' },
      series: [
        {
          name: '分项用量',
          type: 'pie',
          radius: ['40%', '68%'],
          center: ['50%', '44%'],
          data: shareItems.value.map((item) => ({
            name: item.dimId === 'UNALLOCATED' ? '未分配' : (names.get(item.dimId) ?? item.dimId),
            value: round(item.usage),
          })),
        },
      ],
    },
    true,
  )
}

function resizeCharts(): void {
  trendChart?.resize()
  shareChart?.resize()
}

function round(value: number): number {
  return Math.round(value * 100) / 100
}

async function loadAiAnomalies(): Promise<void> {
  if (!canReadAi.value) {
    return
  }
  const to = new Date()
  const from = new Date(to.getTime() - 7 * 24 * 60 * 60 * 1000)
  try {
    aiAnomalies.value = (
      await aiApi.listAnomalies({ from: from.toISOString(), to: to.toISOString(), size: 20 })
    ).items
    aiHint.value = null
  } catch {
    aiAnomalies.value = []
    aiHint.value = 'AI 分析服务暂不可用，不影响其他能耗功能'
  }
}

async function feedback(id: string, value: 'CONFIRMED' | 'FALSE_POSITIVE'): Promise<void> {
  try {
    const updated = await aiApi.feedback(id, value)
    aiAnomalies.value = aiAnomalies.value.map((item) => (item.id === updated.id ? updated : item))
    ElMessage.success(value === 'CONFIRMED' ? '已确认该异常' : '已标记为误报')
  } catch (error) {
    aiHint.value = error instanceof ApiError ? error.message : '反馈失败，请稍后重试'
  }
}

function applyPreset(key: RangePresetKey): void {
  const end = new Date()
  let start: Date
  if (key === 'month') {
    start = new Date(end.getFullYear(), end.getMonth(), 1)
  } else if (key === '7d') {
    start = new Date(end.getTime() - 6 * 24 * 60 * 60 * 1000)
  } else if (key === '30d') {
    start = new Date(end.getTime() - 29 * 24 * 60 * 60 * 1000)
  } else {
    start = new Date(end.getFullYear(), 0, 1)
  }
  fromDate.value = localDate(start)
  toDate.value = localDate(end)
  void reload()
}

/** 导出当前查询的能耗明细，便于线下核算。 */
function exportCsv(): void {
  if (trendItems.value.length === 0) {
    return
  }
  const unit = resultUnit.value
  const header = ['时间', `用量（${unit}）`, '碳排放（kgCO₂）', '质量', '同比值', '同比（%）']
  const rows = trendItems.value.map((item) => [
    item.statTime.slice(0, 10),
    formatValue(item.usage),
    formatValue(item.carbonKg),
    qualityMeta(item.quality).label,
    formatValue(item.compareValue),
    formatPercent(item.compareRatio),
  ])
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `energy-${energyType.value}-${fromDate.value}-${toDate.value}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

function anomalyReason(reason: string | undefined): string {
  if (reason === 'NIGHT_NOT_OFF') {
    return '夜间未关闭'
  }
  if (reason === 'USAGE_SPIKE') {
    return '用量突增'
  }
  return '用量异常'
}

function formatAiTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function formatValue(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return round(value).toString()
}

function formatPercent(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return `${value > 0 ? '+' : ''}${round(value)}%`
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载失败，请稍后重试'
}

function today(): string {
  return localDate(new Date())
}

function defaultFrom(): string {
  const date = new Date()
  date.setDate(date.getDate() - 29)
  return localDate(date)
}

function localDate(date: Date): string {
  const year = date.getFullYear()
  const month = `${date.getMonth() + 1}`.padStart(2, '0')
  const day = `${date.getDate()}`.padStart(2, '0')
  return `${year}-${month}-${day}`
}

function toIso(value: string, endOfDay = false): string {
  const suffix = endOfDay ? 'T23:59:59' : 'T00:00:00'
  return new Date(`${value}${suffix}`).toISOString()
}
</script>

<style scoped>
.chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(280px, 1fr);
  gap: 16px;
}

.ai-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.num {
  font-variant-numeric: tabular-nums;
}

.inline-tag {
  margin-left: 6px;
}

.ai-feedback {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
