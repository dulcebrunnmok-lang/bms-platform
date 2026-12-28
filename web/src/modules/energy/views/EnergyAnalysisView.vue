<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">分项与排名</h2>
        <p class="page-subtitle">按分摊规则汇总，没有分摊规则的用量计入“未分配”</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="ranking.length === 0" @click="exportRanking">导出排名</el-button>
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
      <span class="filter-item">排名维度</span>
      <el-select v-model="rankDimension" style="width: 110px">
        <el-option label="按空间" value="SPACE" />
        <el-option label="按租户" value="TENANT" />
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
      <li class="stat-card">
        <div class="stat-label">
          <span>本期总用量</span>
          <QualityTag v-if="categoryRows.length > 0" :quality="totalQuality" />
        </div>
        <div class="stat-value">
          {{ formatValue(totalUsage) }}<span class="stat-unit">{{ unit }}</span>
        </div>
        <p class="stat-note">{{ fromDate }} 至 {{ toDate }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">分项数量</div>
        <div class="stat-value">{{ categoryRows.length }}<span class="stat-unit">项</span></div>
        <p class="stat-note">
          {{ unallocatedRow == null ? '全部用量已按分摊规则归集' : '包含“未分配”用量' }}
        </p>
      </li>
      <li class="stat-card">
        <div class="stat-label">未分配占比</div>
        <div class="stat-value">{{ formatPercent(unallocatedShare) }}</div>
        <p class="stat-note">未分配用量 {{ formatValue(unallocatedUsage) }} {{ unit }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">{{ rankTitle }}首位</div>
        <div class="stat-value">{{ formatPercent(topRow?.share ?? 0) }}</div>
        <p class="stat-note">
          {{ topRow?.name ?? '暂无排名数据' }}
          <template v-if="topRow != null"> · {{ formatValue(topRow.usage) }} {{ unit }} </template>
        </p>
      </li>
    </ul>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">分项分析</h3>
        <div class="panel-toolbar">
          <el-radio-group v-model="categoryView" size="small" @change="onViewChange">
            <el-radio-button value="chart">桑基图</el-radio-button>
            <el-radio-button value="table">明细表</el-radio-button>
          </el-radio-group>
          <el-button
            link
            type="primary"
            :disabled="categoryRows.length === 0"
            @click="exportCategories"
          >
            导出分项
          </el-button>
        </div>
      </header>
      <div class="panel-body">
        <div v-show="categoryView === 'chart'" ref="sankeyEl" class="chart-box"></div>
        <p v-if="categoryView === 'chart' && categoryRows.length === 0" class="empty">
          暂无分项数据
        </p>
        <el-table
          v-if="categoryView === 'table'"
          v-loading="loading"
          :data="categoryRows"
          size="small"
          border
          empty-text="暂无分项数据"
        >
          <el-table-column prop="name" label="分项" min-width="180" />
          <el-table-column :label="`用量（${unit}）`" min-width="140" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.usage) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="占比" min-width="200">
            <template #default="{ row }">
              <div class="bar-cell">
                <span class="bar" :style="{ width: `${row.share}%` }"></span>
                <span class="bar-label">{{ row.share.toFixed(1) }}%</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="质量" width="90">
            <template #default="{ row }">
              <QualityTag :quality="row.quality" />
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">{{ rankTitle }}</h3>
        <span class="panel-hint">
          Top {{ ranking.length }}，占比按本期 {{ dimensionLabel }}合计计算
        </span>
      </header>
      <div class="panel-body">
        <el-table v-loading="loading" :data="ranking" size="small" border empty-text="暂无数据">
          <el-table-column type="index" label="#" width="60" align="center" />
          <el-table-column :label="dimensionLabel" min-width="180">
            <template #default="{ row }">{{ row.name }}</template>
          </el-table-column>
          <el-table-column :label="`用量（${unit}）`" min-width="140" align="right">
            <template #default="{ row }">
              <span class="num">{{ formatValue(row.usage) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="占比" min-width="200">
            <template #default="{ row }">
              <div class="bar-cell">
                <span class="bar" :style="{ width: `${row.share}%` }"></span>
                <span class="bar-label">{{ row.share.toFixed(1) }}%</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="质量" width="90">
            <template #default="{ row }">
              <QualityTag :quality="row.quality" />
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core'
import { SankeyChart } from 'echarts/charts'
import { TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

import type {
  EnergyCategory,
  EnergyQuality,
  EnergyQueryItem,
  EnergyTenant,
  EnergyType,
} from '@/api/energy'
import { energyApi } from '@/api/energy'
import { ApiError } from '@/api/http'
import { assetApi, type SpaceNode } from '@/api/assets'
import { useAuthStore } from '@/stores/auth'

import QualityTag from '../components/QualityTag.vue'
import { qualityMeta, qualityPrompt, worstQuality } from '../quality'

echarts.use([SankeyChart, TooltipComponent, CanvasRenderer])

const ENERGY_TYPES: { value: EnergyType; label: string }[] = [
  { value: 'ELEC', label: '电' },
  { value: 'WATER', label: '水' },
  { value: 'GAS', label: '燃气' },
  { value: 'COOLING', label: '冷量' },
  { value: 'HEATING', label: '热量' },
  { value: 'STEAM', label: '蒸汽' },
]

type RangePresetKey = 'month' | '7d' | '30d'

const RANGE_PRESETS: { key: RangePresetKey; label: string }[] = [
  { key: 'month', label: '本月' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
]

interface DimensionRow {
  dimId: string
  name: string
  usage: number
  share: number
  quality: EnergyQuality
}

const auth = useAuthStore()

const energyType = ref<EnergyType>('ELEC')

const rankDimension = ref<'SPACE' | 'TENANT'>('SPACE')

const categoryView = ref<'chart' | 'table'>('chart')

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

const dimensionLabel = computed(() => (rankDimension.value === 'SPACE' ? '空间' : '租户'))

const rankTitle = computed(() => `${dimensionLabel.value}排名`)

const categoryRows = computed<DimensionRow[]>(() => buildRows(categoryItems.value, categoryName))

const totalUsage = computed(() =>
  round(categoryRows.value.reduce((sum, row) => sum + row.usage, 0)),
)

const totalQuality = computed<EnergyQuality>(() =>
  worstQuality(categoryRows.value.map((row) => row.quality)),
)

const unallocatedRow = computed<DimensionRow | null>(
  () => categoryRows.value.find((row) => row.dimId === 'UNALLOCATED') ?? null,
)

const unallocatedUsage = computed(() => unallocatedRow.value?.usage ?? 0)

const unallocatedShare = computed(() => unallocatedRow.value?.share ?? 0)

const ranking = computed<DimensionRow[]>(() => buildRows(rankItems.value, labelOf).slice(0, 10))

const topRow = computed<DimensionRow | null>(() => ranking.value[0] ?? null)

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
  if (fromDate.value > toDate.value) {
    errorMessage.value = '开始日期不能晚于结束日期'
    return
  }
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
    if (categoryView.value === 'chart') {
      renderSankey()
    }
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

/** 按维度聚合用量并计算占比，占比以当前维度合计为分母。 */
function buildRows(items: EnergyQueryItem[], nameOf: (dimId: string) => string): DimensionRow[] {
  const grouped = new Map<string, { dimId: string; usage: number; quality: string }>()
  for (const item of items) {
    const existing = grouped.get(item.dimId)
    if (existing == null) {
      grouped.set(item.dimId, { dimId: item.dimId, usage: item.usage, quality: item.quality })
      continue
    }
    existing.usage += item.usage
    if (item.quality === 'INCOMPLETE') {
      existing.quality = item.quality
    }
  }
  const sorted = [...grouped.values()].sort((left, right) => right.usage - left.usage)
  const total = sorted.reduce((sum, item) => sum + item.usage, 0)
  return sorted.map((item) => ({
    dimId: item.dimId,
    name: item.dimId === 'UNALLOCATED' ? '未分配' : nameOf(item.dimId),
    usage: round(item.usage),
    share: total === 0 ? 0 : (item.usage / total) * 100,
    quality: item.quality as EnergyQuality,
  }))
}

function categoryName(code: string): string {
  return categories.value.find((item) => item.code === code)?.name ?? code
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
  const links = categoryRows.value
    .filter((row) => row.usage > 0)
    .map((row) => ({ source: '项目总用量', target: row.name, value: row.usage }))
  if (links.length === 0) {
    sankeyChart.clear()
    return
  }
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

function onViewChange(): void {
  if (categoryView.value !== 'chart') {
    return
  }
  void nextTick(() => {
    renderSankey()
    sankeyChart?.resize()
  })
}

function resizeChart(): void {
  sankeyChart?.resize()
}

/** 导出排名明细，占比按当前维度合计计算，便于线下核对分摊结果。 */
function exportRanking(): void {
  if (ranking.value.length === 0) {
    return
  }
  downloadCsv(
    `energy-rank-${rankDimension.value.toLowerCase()}-${fromDate.value}-${toDate.value}.csv`,
    ['排名', dimensionLabel.value, `用量（${unit.value}）`, '占比（%）', '质量'],
    ranking.value.map((row, index) => [
      index + 1,
      row.name,
      formatValue(row.usage),
      row.share.toFixed(2),
      qualityMeta(row.quality).label,
    ]),
  )
}

/** 导出分项明细。 */
function exportCategories(): void {
  if (categoryRows.value.length === 0) {
    return
  }
  downloadCsv(
    `energy-category-${energyType.value}-${fromDate.value}-${toDate.value}.csv`,
    ['分项', `用量（${unit.value}）`, '占比（%）', '质量'],
    categoryRows.value.map((row) => [
      row.name,
      formatValue(row.usage),
      row.share.toFixed(2),
      qualityMeta(row.quality).label,
    ]),
  )
}

function downloadCsv(filename: string, header: string[], rows: (string | number)[][]): void {
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

function applyPreset(key: RangePresetKey): void {
  const end = new Date()
  let start: Date
  if (key === 'month') {
    start = new Date(end.getFullYear(), end.getMonth(), 1)
  } else if (key === '7d') {
    start = new Date(end.getTime() - 6 * 24 * 60 * 60 * 1000)
  } else {
    start = new Date(end.getTime() - 29 * 24 * 60 * 60 * 1000)
  }
  fromDate.value = localDate(start)
  toDate.value = localDate(end)
  void reload()
}

function round(value: number): number {
  return Math.round(value * 100) / 100
}

function formatValue(value: number): string {
  return round(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
}

function formatPercent(value: number): string {
  return `${round(value).toFixed(1)}%`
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
.num {
  font-variant-numeric: tabular-nums;
}

.bar-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.bar {
  display: inline-block;
  height: 8px;
  border-radius: 4px;
  background: var(--bms-primary);
}

.bar-label {
  font-size: 12px;
  color: var(--bms-text-secondary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
