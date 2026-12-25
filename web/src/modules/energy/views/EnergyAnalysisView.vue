<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">分项与排名</h2>
        <p class="page-subtitle">按分摊规则汇总，没有分摊规则的用量计入“未分配”</p>
      </div>
      <div class="toolbar">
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

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">分项分析</h3>
        <span class="panel-hint">项目总用量 → 分项（桑基图）</span>
      </header>
      <div class="panel-body">
        <div ref="sankeyEl" class="chart-box"></div>
        <p v-if="categoryItems.length === 0" class="empty">暂无分项数据</p>
      </div>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">{{ rankTitle }}</h3>
        <span class="panel-hint">Top 10，占比按本期合计计算</span>
      </header>
      <div class="panel-body">
        <el-table v-loading="loading" :data="ranking" size="small" border empty-text="暂无数据">
          <el-table-column type="index" label="#" width="60" align="center" />
          <el-table-column :label="rankDimension === 'SPACE' ? '空间' : '租户'" min-width="180">
            <template #default="{ row }">
              {{ row.dimId === 'UNALLOCATED' ? '未分配' : labelOf(row.dimId) }}
            </template>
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
