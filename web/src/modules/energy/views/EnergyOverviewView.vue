<template>
  <section class="energy-overview">
    <header class="page-head">
      <h2 class="page-title">能耗总览</h2>
      <span class="panel-hint">日结算完成后自动更新，所有数据带质量标识</span>
    </header>

    <div class="toolbar">
      <label class="control">
        <span>能源类型</span>
        <select v-model="energyType">
          <option v-for="option in ENERGY_TYPES" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
      </label>
      <label class="control">
        <span>粒度</span>
        <select v-model="granularity">
          <option value="DAY">日</option>
          <option value="MONTH">月</option>
        </select>
      </label>
      <label class="control">
        <span>开始</span>
        <input v-model="fromDate" type="date" />
      </label>
      <label class="control">
        <span>结束</span>
        <input v-model="toDate" type="date" />
      </label>
      <button class="primary" type="button" :disabled="loading" @click="reload">
        {{ loading ? '加载中…' : '查询' }}
      </button>
    </div>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="incompleteHint != null" class="quality-banner" role="status">
      {{ incompleteHint }}
    </p>

    <ul class="kpi-grid">
      <li v-for="item in kpi?.items ?? []" :key="item.code" class="kpi-card">
        <div class="kpi-head">
          <span class="kpi-name">{{ item.name }}</span>
          <QualityTag :quality="item.quality" />
        </div>
        <div class="kpi-value">
          {{ formatValue(item.value) }}
          <span class="kpi-unit">{{ item.unit }}</span>
        </div>
        <p v-if="item.note != null" class="kpi-note">{{ item.note }}</p>
      </li>
      <li v-if="kpi == null && !loading" class="kpi-card empty">暂无指标数据</li>
    </ul>

    <div class="chart-grid">
      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">用量趋势与同比</h3>
          <span class="panel-hint">对比周期不完整时会单独提示</span>
        </header>
        <div ref="trendEl" class="chart"></div>
        <p v-if="trendItems.length === 0" class="chart-empty">暂无用量数据</p>
      </section>

      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">分项占比</h3>
          <span class="panel-hint">含“未分配”</span>
        </header>
        <div ref="shareEl" class="chart"></div>
        <p v-if="shareItems.length === 0" class="chart-empty">暂无分项数据</p>
      </section>
    </div>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">数据质量明细</h3>
      </header>
      <table class="data-table">
        <thead>
          <tr>
            <th>时间</th>
            <th>用量（{{ resultUnit }}）</th>
            <th>碳排放（kgCO₂）</th>
            <th>质量</th>
            <th>同比值</th>
            <th>同比</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in trendItems" :key="item.statTime">
            <td>{{ item.statTime.slice(0, 10) }}</td>
            <td>{{ formatValue(item.usage) }}</td>
            <td>{{ formatValue(item.carbonKg) }}</td>
            <td><QualityTag :quality="item.quality" /></td>
            <td>{{ formatValue(item.compareValue) }}</td>
            <td>
              {{ formatPercent(item.compareRatio) }}
              <span v-if="item.compareIncomplete" class="compare-warning">对比不完整</span>
            </td>
          </tr>
          <tr v-if="trendItems.length === 0">
            <td colspan="6" class="empty">暂无数据</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="canReadAi" class="panel">
      <div class="panel-head">
        <h3 class="panel-title">AI 能耗异常（近 7 天）</h3>
        <button type="button" class="tool-button" @click="loadAiAnomalies">刷新</button>
      </div>
      <p v-if="aiHint != null" class="panel-hint">{{ aiHint }}</p>
      <table class="data-table">
        <thead>
          <tr>
            <th>时间</th>
            <th>表 / 区域</th>
            <th>实际用量</th>
            <th>基线</th>
            <th>分数</th>
            <th>原因</th>
            <th>反馈</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="anomaly in aiAnomalies" :key="anomaly.id">
            <td>{{ formatAiTime(anomaly.at) }}</td>
            <td>{{ anomaly.meterId }}</td>
            <td>{{ formatValue(anomaly.actualUsage) }}</td>
            <td>{{ formatValue(anomaly.expectedUsage) }}</td>
            <td>{{ formatValue(anomaly.score) }}</td>
            <td>{{ anomalyReason(anomaly.reason) }}</td>
            <td class="ai-feedback">
              <span v-if="anomaly.feedback === 'CONFIRMED'" class="ai-tag ok">已确认</span>
              <span v-else-if="anomaly.feedback === 'FALSE_POSITIVE'" class="ai-tag muted">
                误报
              </span>
              <template v-else>
                <button
                  v-if="canFeedbackAi"
                  type="button"
                  class="link-button"
                  @click="feedback(anomaly.id, 'CONFIRMED')"
                >
                  确认
                </button>
                <button
                  v-if="canFeedbackAi"
                  type="button"
                  class="link-button danger-text"
                  @click="feedback(anomaly.id, 'FALSE_POSITIVE')"
                >
                  误报
                </button>
              </template>
            </td>
          </tr>
          <tr v-if="aiAnomalies.length === 0">
            <td colspan="7" class="empty">近 7 天未发现能耗异常</td>
          </tr>
        </tbody>
      </table>
    </section>
  </section>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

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
import { qualityPrompt } from '../quality'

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
  loading.value = true
  errorMessage.value = null
  const from = toIso(fromDate.value)
  const to = toIso(toDate.value, true)
  try {
    const [kpiResult, trend, categoriesResult, share] = await Promise.all([
      energyApi.kpi(from, to),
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
  } catch (error) {
    aiHint.value = error instanceof ApiError ? error.message : '反馈失败，请稍后重试'
  }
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
.energy-overview {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.panel-hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.control {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.control select,
.control input {
  height: 28px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.primary {
  height: 28px;
  padding: 0 14px;
  border: none;
  border-radius: 4px;
  background: #2563eb;
  color: #ffffff;
  font-size: 12px;
  cursor: pointer;
}

.primary:disabled {
  opacity: 0.6;
  cursor: default;
}

.page-error {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 13px;
}

.quality-banner {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid #fde68a;
  border-radius: 4px;
  background: #fffbeb;
  color: #92400e;
  font-size: 13px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.kpi-card {
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  padding: 12px;
}

.kpi-card.empty {
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-align: center;
}

.kpi-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.kpi-name {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.kpi-value {
  margin-top: 6px;
  font-size: 22px;
  font-weight: 600;
}

.kpi-unit {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 400;
  color: var(--bms-text-secondary);
}

.kpi-note {
  margin: 4px 0 0;
  font-size: 11px;
  color: #b45309;
}

.chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(280px, 1fr);
  gap: 12px;
}

.panel {
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  padding: 12px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 8px;
}

.panel-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.chart {
  width: 100%;
  height: 300px;
}

.chart-empty {
  margin: 0;
  text-align: center;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--bms-border);
  text-align: left;
}

.data-table th {
  font-weight: 600;
  color: var(--bms-text-secondary);
  font-size: 12px;
}

.data-table td.empty {
  text-align: center;
  color: var(--bms-text-secondary);
}

.compare-warning {
  margin-left: 6px;
  font-size: 11px;
  color: #b45309;
}
.tool-button {
  height: 24px;
  padding: 0 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
}

.ai-feedback {
  display: flex;
  gap: 8px;
  align-items: center;
}

.link-button {
  padding: 0;
  border: none;
  background: none;
  color: #2563eb;
  font-size: 12px;
  cursor: pointer;
}

.danger-text {
  color: #b91c1c;
}

.ai-tag {
  padding: 1px 6px;
  border-radius: 3px;
  background: #f1f5f9;
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.ai-tag.ok {
  background: #f0fdf4;
  color: #15803d;
}

.ai-tag.muted {
  background: #f1f5f9;
  color: var(--bms-text-secondary);
}
</style>
