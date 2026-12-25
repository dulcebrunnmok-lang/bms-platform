<template>
  <section class="energy-analysis">
    <header class="page-head">
      <h2 class="page-title">分项与排名</h2>
      <span class="panel-hint">按分摊规则汇总；没有分摊规则的用量计入“未分配”</span>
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
        <span>排名维度</span>
        <select v-model="rankDimension">
          <option value="SPACE">按空间</option>
          <option value="TENANT">按租户</option>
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
    <p v-if="incompleteHint != null" class="quality-banner" role="status">{{ incompleteHint }}</p>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">分项分析（桑基图）</h3>
        <span class="panel-hint">项目总用量 → 分项</span>
      </header>
      <div ref="sankeyEl" class="chart chart-sankey"></div>
      <p v-if="categoryItems.length === 0" class="chart-empty">暂无分项数据</p>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">{{ rankTitle }}</h3>
        <span class="panel-hint">Top 10，占比按本期合计计算</span>
      </header>
      <table class="data-table">
        <thead>
          <tr>
            <th>#</th>
            <th>{{ rankDimension === 'SPACE' ? '空间' : '租户' }}</th>
            <th>用量（{{ unit }}）</th>
            <th>占比</th>
            <th>质量</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(item, index) in ranking" :key="item.dimId">
            <td>{{ index + 1 }}</td>
            <td>{{ item.dimId === 'UNALLOCATED' ? '未分配' : labelOf(item.dimId) }}</td>
            <td>{{ formatValue(item.usage) }}</td>
            <td>
              <div class="bar-cell">
                <span class="bar" :style="{ width: `${item.share}%` }"></span>
                <span class="bar-label">{{ item.share.toFixed(1) }}%</span>
              </div>
            </td>
            <td><QualityTag :quality="item.quality" /></td>
          </tr>
          <tr v-if="ranking.length === 0">
            <td colspan="5" class="empty">暂无数据</td>
          </tr>
        </tbody>
      </table>
    </section>
  </section>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core'
import { SankeyChart } from 'echarts/charts'
import { TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

import type { EnergyCategory, EnergyQueryItem, EnergyTenant, EnergyType } from '@/api/energy'
import { energyApi } from '@/api/energy'
import { ApiError } from '@/api/http'
import { assetApi, type SpaceNode } from '@/api/assets'
import { useAuthStore } from '@/stores/auth'

import QualityTag from '../components/QualityTag.vue'
import { qualityPrompt } from '../quality'

echarts.use([SankeyChart, TooltipComponent, CanvasRenderer])

const ENERGY_TYPES: { value: EnergyType; label: string }[] = [
  { value: 'ELEC', label: '电' },
  { value: 'WATER', label: '水' },
  { value: 'GAS', label: '燃气' },
  { value: 'COOLING', label: '冷量' },
  { value: 'HEATING', label: '热量' },
  { value: 'STEAM', label: '蒸汽' },
]

const auth = useAuthStore()

const energyType = ref<EnergyType>('ELEC')

const rankDimension = ref<'SPACE' | 'TENANT'>('SPACE')

const fromDate = ref(defaultFrom())

const toDate = ref(today())

const categoryItems = ref<EnergyQueryItem[]>([])

const categories = ref<EnergyCategory[]>([])

const rankItems = ref<EnergyQueryItem[]>([])

const spaceNames = ref<Map<string, string>>(new Map())

const tenantNames = ref<Map<string, string>>(new Map())

const unit = ref('')

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const sankeyEl = ref<HTMLDivElement | null>(null)

let sankeyChart: echarts.ECharts | null = null

const rankTitle = computed(() => (rankDimension.value === 'SPACE' ? '空间排名' : '租户排名'))

const ranking = computed(() => {
  const grouped = new Map<string, { dimId: string; usage: number; quality: string }>()
  for (const item of rankItems.value) {
    const existing = grouped.get(item.dimId)
    if (existing == null) {
      grouped.set(item.dimId, { dimId: item.dimId, usage: item.usage, quality: item.quality })
    } else {
      existing.usage += item.usage
      if (item.quality === 'INCOMPLETE') {
        existing.quality = item.quality
      }
    }
  }
  const sorted = [...grouped.values()].sort((left, right) => right.usage - left.usage)
  const total = sorted.reduce((sum, item) => sum + item.usage, 0)
  return sorted.slice(0, 10).map((item) => ({
    ...item,
    share: total === 0 ? 0 : (item.usage / total) * 100,
  }))
})

const incompleteHint = computed(() => {
  const broken = [...categoryItems.value, ...rankItems.value].find(
    (item) => qualityPrompt(item) != null,
  )
  return broken == null ? null : qualityPrompt(broken)
})

onMounted(() => {
  window.addEventListener('resize', resizeChart)
  void reload()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeChart)
  sankeyChart?.dispose()
  sankeyChart = null
})

watch(
  () => auth.activeProjectId,
  () => {
    categoryItems.value = []
    rankItems.value = []
    sankeyChart?.clear()
    void reload()
  },
)

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  const from = toIso(fromDate.value)
  const to = toIso(toDate.value, true)
  try {
    const [categoryResult, categoriesResult, rankResult, spaceTree, tenants] = await Promise.all([
      energyApi.query({
        dimension: 'CATEGORY',
        energyType: energyType.value,
        granularity: 'DAY',
        from,
        to,
        compare: 'NONE',
      }),
      energyApi.categories(),
      energyApi.query({
        dimension: rankDimension.value,
        energyType: energyType.value,
        granularity: 'DAY',
        from,
        to,
        compare: 'NONE',
      }),
      assetApi.spaceTree(),
      energyApi.tenants(),
    ])
    categoryItems.value = categoryResult.items
    categories.value = categoriesResult
    rankItems.value = rankResult.items
    unit.value = rankResult.unit
    spaceNames.value = flattenSpaces(spaceTree)
    tenantNames.value = new Map<string, string>(
      (tenants as EnergyTenant[]).map((tenant) => [tenant.id, tenant.name]),
    )
    await nextTick()
    renderSankey()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function flattenSpaces(nodes: SpaceNode[]): Map<string, string> {
  const names = new Map<string, string>()
  const walk = (list: SpaceNode[]): void => {
    for (const node of list) {
      names.set(node.id, node.name)
      walk(node.children ?? [])
    }
  }
  walk(nodes)
  return names
}

function labelOf(dimId: string): string {
  if (rankDimension.value === 'SPACE') {
    return spaceNames.value.get(dimId) ?? dimId
  }
  return tenantNames.value.get(dimId) ?? dimId
}

function renderSankey(): void {
  if (sankeyEl.value == null) {
    return
  }
  sankeyChart ??= echarts.init(sankeyEl.value)
  const grouped = new Map<string, number>()
  for (const item of categoryItems.value) {
    grouped.set(item.dimId, (grouped.get(item.dimId) ?? 0) + item.usage)
  }
  if (grouped.size === 0) {
    sankeyChart.clear()
    return
  }
  const names = new Map(categories.value.map((item) => [item.code, item.name]))
  const links = [...grouped.entries()]
    .filter(([, usage]) => usage > 0)
    .sort((left, right) => right[1] - left[1])
    .map(([dimId, usage]) => ({
      source: '项目总用量',
      target: dimId === 'UNALLOCATED' ? '未分配' : (names.get(dimId) ?? dimId),
      value: round(usage),
    }))
  const nodes = [{ name: '项目总用量' }, ...links.map((link) => ({ name: link.target }))]
  sankeyChart.setOption(
    {
      tooltip: { trigger: 'item' },
      series: [
        {
          type: 'sankey',
          left: 16,
          right: 120,
          top: 16,
          bottom: 16,
          nodeWidth: 16,
          nodeGap: 10,
          data: nodes,
          links,
          lineStyle: { color: 'gradient', curveness: 0.5 },
          label: { fontSize: 11 },
        },
      ],
    },
    true,
  )
}

function resizeChart(): void {
  sankeyChart?.resize()
}

function round(value: number): number {
  return Math.round(value * 100) / 100
}

function formatValue(value: number): string {
  return round(value).toString()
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
.energy-analysis {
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
}

.chart-sankey {
  height: 340px;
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

.bar-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 160px;
}

.bar {
  display: inline-block;
  height: 8px;
  border-radius: 4px;
  background: #93c5fd;
}

.bar-label {
  font-size: 11px;
  color: var(--bms-text-secondary);
  white-space: nowrap;
}
</style>
