<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">历史曲线</h2>
        <p class="page-subtitle">按空间选取点位叠加查询历史趋势，一次最多 50 个点位</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="!hasResult" @click="exportCsv">导出 CSV</el-button>
        <el-button :disabled="loading" @click="loadTree">刷新</el-button>
      </div>
    </header>

    <div class="history-grid">
      <aside class="panel picker-panel">
        <header class="panel-head">
          <h3 class="panel-title">空间与点位</h3>
          <div class="panel-toolbar">
            <span class="panel-hint">已选 {{ selectedPointIds.length }} / 50</span>
            <el-button link type="primary" size="small" @click="selectVisiblePoints">全选</el-button>
            <el-button
              link
              type="primary"
              size="small"
              :disabled="selectedPointIds.length === 0"
              @click="clearSelection"
            >
              清空
            </el-button>
          </div>
        </header>
        <div class="panel-body picker-body">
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

          <el-input v-model.trim="keyword" placeholder="搜索点位名称或编码" clearable />
          <ul class="point-list">
            <li v-for="point in filteredPoints" :key="point.id">
              <el-checkbox
                class="point-option"
                :model-value="selectedPointIds.includes(point.id)"
                @change="togglePoint(point.id)"
              >
                <span class="point-line">
                  <span class="point-name">{{ point.name }}</span>
                  <span class="hint">{{ point.code }}</span>
                </span>
              </el-checkbox>
            </li>
            <li v-if="filteredPoints.length === 0" class="empty">暂无可选点位</li>
          </ul>
        </div>
      </aside>

      <div class="chart-column">
        <section class="panel">
          <div class="panel-body">
            <div class="filter-bar">
              <el-button-group>
                <el-button
                  v-for="option in TIME_RANGE_OPTIONS"
                  :key="option.key"
                  size="small"
                  :type="rangeKey === option.key ? 'primary' : 'default'"
                  @click="changeRange(option.key)"
                >
                  {{ option.label }}
                </el-button>
              </el-button-group>
              <span class="filter-item">精度</span>
              <el-select v-model="resolution" size="small" style="width: 110px">
                <el-option v-for="value in resolutions" :key="value" :label="value" :value="value" />
              </el-select>
              <span class="filter-item">聚合</span>
              <el-select v-model="agg" size="small" style="width: 110px">
                <el-option v-for="value in aggregations" :key="value" :label="value" :value="value" />
              </el-select>
              <span v-if="result != null" class="hint">实际精度 {{ result.resolution }}</span>
              <span class="spacer" />
              <el-button
                type="primary"
                :loading="loading"
                :disabled="selectedPointIds.length === 0"
                @click="runQuery"
              >
                查询
              </el-button>
            </div>
          </div>
        </section>

        <section class="panel">
          <header class="panel-head">
            <h3 class="panel-title">历史曲线</h3>
            <div class="panel-toolbar">
              <span class="hint">{{ selectedPointIds.length }} 个点位</span>
              <span v-if="result != null" class="hint">· {{ resultPointCount }} 个数据点</span>
            </div>
          </header>
          <div class="panel-body chart-body">
            <el-alert
              v-if="errorMessage != null"
              :title="errorMessage"
              type="error"
              :closable="false"
              show-icon
            />
            <el-alert
              v-if="result != null && resultPointCount === 0"
              title="所选时间范围内没有历史数据，可尝试扩大时间范围或调整精度/聚合方式。"
              type="info"
              :closable="false"
              show-icon
            />
            <div v-show="result != null" ref="chartEl" class="chart-box chart"></div>
            <el-empty
              v-if="result == null"
              :image-size="72"
              description="选择左侧点位后点击“查询”查看历史曲线"
            />
          </div>
        </section>
      </div>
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

const resultPointCount = computed(() => {
  if (result.value == null) {
    return 0
  }
  return result.value.series.reduce((total, series) => total + series.data.length, 0)
})

const hasResult = computed(() => result.value != null && resultPointCount.value > 0)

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

/** 全选当前搜索结果的点位（最多 50 个，超出时给出提示）。 */
function selectVisiblePoints(): void {
  const merged = [...selectedPointIds.value]
  let truncated = false
  for (const point of filteredPoints.value) {
    if (merged.includes(point.id)) {
      continue
    }
    if (merged.length >= 50) {
      truncated = true
      break
    }
    merged.push(point.id)
  }
  selectedPointIds.value = merged
  errorMessage.value = truncated ? '一次最多查询 50 个点位，已选前 50 个' : null
}

function clearSelection(): void {
  selectedPointIds.value = []
  errorMessage.value = null
}

/** 导出当前曲线为 CSV：按时间轴对齐多条序列。 */
function exportCsv(): void {
  if (result.value == null || result.value.series.length === 0) {
    return
  }
  const series = result.value.series
  const timeSet = new Set<number>()
  for (const item of series) {
    for (const tuple of item.data) {
      timeSet.add(tuple[0])
    }
  }
  const times = [...timeSet].sort((left, right) => left - right)
  const valueMaps = series.map(
    (item) => new Map(item.data.map((tuple) => [tuple[0], tuple[1]])),
  )
  const header = ['时间', ...series.map((item) => pointNames.value[item.pointId] ?? item.pointId)]
  const rows = times.map((ts) => [
    formatCsvTime(ts),
    ...valueMaps.map((map) => {
      const value = map.get(ts)
      return value == null ? '' : String(value)
    }),
  ])
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `history-${rangeKey.value}-${Date.now()}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

function formatCsvTime(ts: number): string {
  return new Date(ts).toLocaleString('zh-CN', { hour12: false })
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
.history-grid {
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.picker-panel {
  min-height: 520px;
}

.picker-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.space-tree {
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 220px;
  overflow: auto;
}

.point-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 320px;
  overflow: auto;
}

.point-option {
  display: flex;
  width: 100%;
}

.point-line {
  display: flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
}

.point-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chart-column {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.chart-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.chart-body .chart {
  height: 480px;
}

@media (max-width: 1080px) {
  .history-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .space-tree,
  .point-list {
    max-height: 240px;
  }
}
</style>
