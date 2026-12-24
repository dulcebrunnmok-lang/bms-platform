<template>
  <section class="history-view">
    <header class="page-head">
      <h2 class="page-title">历史曲线</h2>
      <span class="panel-hint">最多同时叠加 50 个点位</span>
    </header>

    <div class="history-grid">
      <aside class="panel picker-panel">
        <h3 class="panel-title">空间与点位</h3>
        <ul v-if="tree.length > 0" class="space-tree">
          <SpaceTreeNode
            v-for="node in tree"
            :key="node.id"
            :node="node"
            :selected-id="selectedSpaceId"
            :depth="0"
            @select="selectSpace"
          />
        </ul>
        <p v-else class="empty">暂无空间</p>

        <input v-model.trim="keyword" class="point-search" type="search" placeholder="搜索点位" />
        <ul class="point-list">
          <li v-for="point in filteredPoints" :key="point.id">
            <label class="point-option">
              <input
                type="checkbox"
                :checked="selectedPointIds.includes(point.id)"
                @change="togglePoint(point.id)"
              />
              <span class="point-name">{{ point.name }}</span>
              <span class="point-code">{{ point.code }}</span>
            </label>
          </li>
          <li v-if="filteredPoints.length === 0" class="empty">暂无可选点位</li>
        </ul>
      </aside>

      <section class="panel chart-panel">
        <div class="toolbar">
          <div class="range-buttons">
            <button
              v-for="option in TIME_RANGE_OPTIONS"
              :key="option.key"
              type="button"
              class="range-button"
              :class="{ active: rangeKey === option.key }"
              @click="changeRange(option.key)"
            >
              {{ option.label }}
            </button>
          </div>
          <label class="control">
            <span>精度</span>
            <select v-model="resolution">
              <option v-for="value in resolutions" :key="value" :value="value">{{ value }}</option>
            </select>
          </label>
          <label class="control">
            <span>聚合</span>
            <select v-model="agg">
              <option v-for="value in aggregations" :key="value" :value="value">{{ value }}</option>
            </select>
          </label>
          <button class="query-button" type="button" :disabled="loading" @click="runQuery">
            {{ loading ? '查询中…' : '查询' }}
          </button>
          <span v-if="result != null" class="panel-hint">实际精度 {{ result.resolution }}</span>
        </div>

        <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
        <div ref="chartEl" class="chart"></div>
        <p v-if="result == null" class="chart-empty">选择点位后点击“查询”查看历史曲线</p>
      </section>
    </div>
  </section>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

import { assetApi, type Point, type SpaceNode } from '@/api/assets'
import { ApiError } from '@/api/http'
import {
  realtimeApi,
  type Aggregation,
  type Resolution,
  type TimeSeriesQuery,
  type TimeSeriesResult,
} from '@/api/realtime'
import SpaceTreeNode from '@/components/SpaceTreeNode.vue'
import {
  TIME_RANGE_OPTIONS,
  buildChartOption,
  resolveTimeRange,
  type TimeRangeKey,
} from '@/modules/monitor/history'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

// 按需注册，避免把整个 echarts 打进历史曲线页面
echarts.use([LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const resolutions: Resolution[] = ['AUTO', 'RAW', '1m', '15m', '1h', '1d']

const aggregations: Aggregation[] = ['AVG', 'MIN', 'MAX', 'FIRST', 'LAST']

const tree = ref<SpaceNode[]>([])

const points = ref<Point[]>([])

const selectedSpaceId = ref<string | null>(null)

const selectedPointIds = ref<string[]>([])

const keyword = ref('')

const rangeKey = ref<TimeRangeKey>('24h')

const resolution = ref<Resolution>('AUTO')

const agg = ref<Aggregation>('AVG')

const result = ref<TimeSeriesResult | null>(null)

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const chartEl = ref<HTMLDivElement | null>(null)

let chart: echarts.ECharts | null = null

const filteredPoints = computed(() => {
  const text = keyword.value.toLowerCase()
  if (text === '') {
    return points.value
  }
  return points.value.filter(
    (point) =>
      point.name.toLowerCase().includes(text) || point.code.toLowerCase().includes(text),
  )
})

const pointNames = computed<Record<string, string>>(() =>
  Object.fromEntries(points.value.map((point) => [point.id, point.name])),
)

onMounted(() => {
  window.addEventListener('resize', resizeChart)
  void loadTree()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeChart)
  chart?.dispose()
  chart = null
})

watch(
  () => auth.activeProjectId,
  async () => {
    result.value = null
    selectedPointIds.value = []
    points.value = []
    tree.value = []
    selectedSpaceId.value = null
    chart?.clear()
    await loadTree()
  },
)

async function loadTree(): Promise<void> {
  errorMessage.value = null
  try {
    tree.value = await assetApi.spaceTree()
    selectedSpaceId.value = findFirstSpaceId(tree.value)
    await loadPoints()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function findFirstSpaceId(nodes: SpaceNode[]): string | null {
  return nodes[0]?.id ?? null
}

async function loadPoints(): Promise<void> {
  if (selectedSpaceId.value == null) {
    points.value = []
    return
  }
  const page = await assetApi.listPoints({ spaceId: selectedSpaceId.value, size: 200 })
  points.value = page.items
  selectedPointIds.value = selectedPointIds.value.filter((id) =>
    page.items.some((point) => point.id === id),
  )
}

async function selectSpace(id: string): Promise<void> {
  if (id === selectedSpaceId.value) {
    return
  }
  selectedSpaceId.value = id
  selectedPointIds.value = []
  errorMessage.value = null
  try {
    await loadPoints()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function togglePoint(id: string): void {
  if (selectedPointIds.value.includes(id)) {
    selectedPointIds.value = selectedPointIds.value.filter((selected) => selected !== id)
    return
  }
  if (selectedPointIds.value.length >= 50) {
    errorMessage.value = '一次最多查询 50 个点位'
    return
  }
  errorMessage.value = null
  selectedPointIds.value = [...selectedPointIds.value, id]
}

function changeRange(key: TimeRangeKey): void {
  rangeKey.value = key
  if (selectedPointIds.value.length > 0) {
    void runQuery()
  }
}

async function runQuery(): Promise<void> {
  if (selectedPointIds.value.length === 0) {
    errorMessage.value = '请先选择点位'
    return
  }
  loading.value = true
  errorMessage.value = null
  const range = resolveTimeRange(rangeKey.value)
  const query: TimeSeriesQuery = {
    pointIds: selectedPointIds.value,
    from: new Date(range.from).toISOString(),
    to: new Date(range.to).toISOString(),
    resolution: resolution.value,
    agg: agg.value,
    maxPoints: 2000,
  }
  try {
    result.value = await realtimeApi.query(query)
    await nextTick()
    renderChart()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function renderChart(): void {
  if (chartEl.value == null) {
    return
  }
  chart ??= echarts.init(chartEl.value)
  if (result.value == null || result.value.series.length === 0) {
    chart.clear()
    return
  }
  chart.setOption(buildChartOption(result.value, pointNames.value), true)
}

function resizeChart(): void {
  chart?.resize()
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '查询失败，请稍后重试'
}
</script>

<style scoped>
.history-view {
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

.history-grid {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
}

.panel {
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  padding: 12px;
}

.panel-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.panel-hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.space-tree {
  margin: 0 0 8px;
  padding: 0;
  list-style: none;
  max-height: 220px;
  overflow: auto;
}

.point-search {
  width: 100%;
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  font-size: 13px;
  margin-bottom: 8px;
}

.point-list {
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 300px;
  overflow: auto;
}

.point-option {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 2px;
  font-size: 13px;
  cursor: pointer;
}

.point-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.point-code {
  font-size: 11px;
  color: var(--bms-text-secondary);
}

.chart-panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.range-buttons {
  display: inline-flex;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  overflow: hidden;
}

.range-button {
  padding: 5px 10px;
  border: none;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.range-button + .range-button {
  border-left: 1px solid var(--bms-border);
}

.range-button.active {
  background: #eff6ff;
  color: #1d4ed8;
}

.control {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.control select {
  height: 28px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  font-size: 12px;
}

.query-button {
  height: 28px;
  padding: 0 14px;
  border: none;
  border-radius: 4px;
  background: #2563eb;
  color: #ffffff;
  font-size: 12px;
  cursor: pointer;
}

.query-button:disabled {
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

.chart {
  width: 100%;
  height: 520px;
}

.chart-empty {
  margin: 0;
  text-align: center;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.empty {
  padding: 8px;
  text-align: center;
  font-size: 12px;
  color: var(--bms-text-secondary);
}
</style>
