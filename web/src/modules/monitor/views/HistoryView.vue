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

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">已选点位</div>
        <div class="stat-value">
          {{ selectedPointIds.length }}<span class="stat-unit">/ 50</span>
        </div>
        <p class="stat-note">{{ selectedSpaceName }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">返回数据点</div>
        <div class="stat-value">{{ resultPointCount }}<span class="stat-unit">个</span></div>
        <p class="stat-note">
          {{ result == null ? '尚未查询' : `${visibleSeriesCount} 条曲线显示中` }}
        </p>
      </li>
      <li class="stat-card">
        <div class="stat-label">精度 / 聚合</div>
        <div class="stat-value">{{ actualResolution }}</div>
        <p class="stat-note">聚合方式 {{ agg }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">质量异常点</div>
        <div class="stat-value">{{ badQualityCount }}<span class="stat-unit">个</span></div>
        <p class="stat-note">
          {{ latestTimeText === '' ? '暂无数据时间' : `最新数据 ${latestTimeText}` }}
        </p>
      </li>
    </ul>

    <div class="history-grid">
      <aside class="panel picker-panel">
        <header class="panel-head">
          <h3 class="panel-title">空间与点位</h3>
          <div class="panel-toolbar">
            <span class="panel-hint">已选 {{ selectedPointIds.length }} / 50</span>
            <el-button link type="primary" size="small" @click="selectVisiblePoints"
              >全选</el-button
            >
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
                <el-option
                  v-for="value in resolutions"
                  :key="value"
                  :label="value"
                  :value="value"
                />
              </el-select>
              <span class="filter-item">聚合</span>
              <el-select v-model="agg" size="small" style="width: 110px">
                <el-option
                  v-for="value in aggregations"
                  :key="value"
                  :label="value"
                  :value="value"
                />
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
              <span class="hint"
                >{{ visibleSeriesCount }} / {{ selectedPointIds.length }} 个点位</span
              >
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
            <el-empty
              v-else-if="visibleSeriesCount === 0"
              :image-size="72"
              description="已隐藏全部曲线，可在下方点位统计中恢复显示"
            />
          </div>
        </section>

        <section v-if="result != null && seriesStats.length > 0" class="panel">
          <header class="panel-head">
            <h3 class="panel-title">点位统计</h3>
            <span class="panel-hint">
              点击行切换曲线显示<template v-if="hiddenPointIds.length > 0">
                （{{ hiddenPointIds.length }} 条已隐藏）</template
              >
            </span>
          </header>
          <div class="panel-body">
            <el-table
              :data="seriesStats"
              size="small"
              border
              :row-class-name="rowClassName"
              @row-click="onRowClick"
            >
              <el-table-column prop="name" label="点位" min-width="160" show-overflow-tooltip />
              <el-table-column prop="unit" label="单位" width="80" />
              <el-table-column prop="count" label="点数" width="80" align="right" />
              <el-table-column label="平均" width="100" align="right">
                <template #default="{ row }">
                  <span class="num">{{ formatStat(row.avg) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="最小" width="100" align="right">
                <template #default="{ row }">
                  <span class="num">{{ formatStat(row.min) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="最大" width="100" align="right">
                <template #default="{ row }">
                  <span class="num">{{ formatStat(row.max) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="最新值" width="120" align="right">
                <template #default="{ row }">
                  <span class="num">{{ formatStat(row.latest) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="质量异常" width="100" align="right">
                <template #default="{ row }">
                  <span :class="row.badCount > 0 ? 'bad-count' : 'empty-inline'">
                    {{ row.badCount }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="显示" width="80" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.hidden ? 'info' : 'success'" size="small" effect="plain">
                    {{ row.hidden ? '已隐藏' : '显示中' }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>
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
    (point) => point.name.toLowerCase().includes(text) || point.code.toLowerCase().includes(text),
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

interface SeriesStat {
  pointId: string
  name: string
  unit: string
  count: number
  avg: number | null
  min: number | null
  max: number | null
  latest: number | null
  latestAt: number | null
  badCount: number
  hidden: boolean
}

/** 被用户隐藏的曲线：与下方统计表联动，避免点位过多时互相遮挡。 */
const hiddenPointIds = ref<string[]>([])

const visibleSeries = computed(() => {
  const series = result.value?.series ?? []
  return series.filter((item) => !hiddenPointIds.value.includes(item.pointId))
})

const visibleSeriesCount = computed(() => visibleSeries.value.length)

const actualResolution = computed(() => result.value?.resolution ?? resolution.value)

const seriesStats = computed<SeriesStat[]>(() =>
  (result.value?.series ?? []).map((item) => {
    const values = item.data
      .map((tuple) => tuple[1])
      .filter((value): value is number => value != null)
    const last = item.data[item.data.length - 1]
    return {
      pointId: item.pointId,
      name: pointNames.value[item.pointId] ?? item.pointId,
      unit: item.unit ?? '',
      count: item.data.length,
      avg:
        values.length === 0 ? null : values.reduce((sum, value) => sum + value, 0) / values.length,
      min: values.length === 0 ? null : Math.min(...values),
      max: values.length === 0 ? null : Math.max(...values),
      latest: last?.[1] ?? null,
      latestAt: last?.[0] ?? null,
      badCount: item.data.filter((tuple) => tuple[2] !== 0).length,
      hidden: hiddenPointIds.value.includes(item.pointId),
    }
  }),
)

const badQualityCount = computed(() =>
  seriesStats.value.reduce((total, row) => total + row.badCount, 0),
)

const latestTimeText = computed(() => {
  const times = seriesStats.value
    .map((row) => row.latestAt)
    .filter((value): value is number => value != null)
  return times.length === 0 ? '' : formatCsvTime(Math.max(...times))
})

const spaceNames = computed(() => {
  const names = new Map<string, string>()
  const walk = (nodes: SpaceNode[]): void => {
    for (const node of nodes) {
      names.set(node.id, node.name)
      walk(node.children ?? [])
    }
  }
  walk(tree.value)
  return names
})

const selectedSpaceName = computed(() => {
  if (selectedSpaceId.value == null) {
    return '未选择空间'
  }
  return `空间：${spaceNames.value.get(selectedSpaceId.value) ?? selectedSpaceId.value}`
})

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
    hiddenPointIds.value = []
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
  const valueMaps = series.map((item) => new Map(item.data.map((tuple) => [tuple[0], tuple[1]])))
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
    hiddenPointIds.value = []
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
  if (result.value == null || visibleSeries.value.length === 0) {
    chart.clear()
    return
  }
  chart.setOption(
    buildChartOption(
      { resolution: result.value.resolution, series: visibleSeries.value },
      pointNames.value,
    ),
    true,
  )
}

function onRowClick(row: SeriesStat): void {
  toggleSeries(row.pointId)
}

/** 切换单条曲线的显示状态，表格与曲线共用同一份可见集合。 */
function toggleSeries(pointId: string): void {
  hiddenPointIds.value = hiddenPointIds.value.includes(pointId)
    ? hiddenPointIds.value.filter((id) => id !== pointId)
    : [...hiddenPointIds.value, pointId]
  void nextTick(() => renderChart())
}

function rowClassName({ row }: { row: SeriesStat }): string {
  return row.hidden ? 'row-hidden' : ''
}

function formatStat(value: number | null): string {
  if (value == null) {
    return '—'
  }
  return (Math.round(value * 100) / 100).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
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

.num {
  font-variant-numeric: tabular-nums;
}

.bad-count {
  color: var(--bms-danger);
  font-variant-numeric: tabular-nums;
}

:deep(.row-hidden) {
  opacity: 0.5;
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
