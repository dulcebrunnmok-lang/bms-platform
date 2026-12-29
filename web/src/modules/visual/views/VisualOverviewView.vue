<template>
  <section class="page visual-page">
    <header class="page-head">
      <div>
        <h2 class="page-title">可视化总览</h2>
        <p class="page-subtitle">
          3D 楼栋与 2.5D 等距场景联动展示；场景内容取自已发布的组态画面，实时值由推送驱动
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading || runtimeLoading" @click="reloadAll()">刷新</el-button>
        <el-button @click="toggleFullscreen">{{ isFullscreen ? '退出全屏' : '全屏' }}</el-button>
      </div>
    </header>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <div ref="boardEl" class="board">
      <div class="board-kpis">
        <article v-for="card in cards" :key="card.label" class="kpi">
          <p class="kpi-label">{{ card.label }}</p>
          <p class="kpi-value" :class="card.tone">
            {{ card.value }}<span v-if="card.unit" class="kpi-unit">{{ card.unit }}</span>
          </p>
          <p class="kpi-note">{{ card.note }}</p>
        </article>
      </div>

      <div class="board-main">
        <section class="board-card board-card--building">
          <header class="card-head">
            <h3>3D 楼栋</h3>
            <label class="card-switch">
              <el-switch v-model="autoRotate" size="small" />
              <span>自动旋转</span>
            </label>
          </header>
          <Building3D
            v-model="selectedFloorId"
            :floors="floors"
            :auto-rotate="autoRotate"
          />
          <p class="card-foot">
            {{
              selectedFloor == null
                ? '点击楼层查看详情'
                : `${selectedFloor.name}：下级节点 ${selectedFloor.deviceCount} 个`
            }}
          </p>
        </section>

        <section class="board-card board-card--scene">
          <header class="card-head">
            <h3>2.5D 等距场景</h3>
            <div class="card-tools">
              <el-select
                v-model="selectedGraphicId"
                size="small"
                placeholder="选择已发布画面"
                style="width: 190px"
                @change="onGraphicChange"
              >
                <el-option
                  v-for="item in publishedGraphics"
                  :key="item.id"
                  :label="`${item.name}（v${item.publishedVersion}）`"
                  :value="item.id"
                />
              </el-select>
              <el-radio-group v-model="mode" size="small">
                <el-radio-button value="iso">2.5D</el-radio-button>
                <el-radio-button value="flat">平面</el-radio-button>
              </el-radio-group>
            </div>
          </header>

          <IsoStage :mode="mode" class="scene-stage">
            <div v-if="content != null" class="scene-canvas" v-loading="runtimeLoading">
              <GraphicCanvas
                :content="content"
                :bound="bound"
                :states="states"
                :symbols="symbols"
              />
            </div>
            <div v-else class="scene-empty">
              <p>暂无可用画面</p>
              <p class="scene-empty-hint">
                先到「组态画面」导入内置模板或新建画面并发布，然后回到本页选择
              </p>
              <el-button size="small" @click="goGraphics">前往组态画面</el-button>
            </div>
          </IsoStage>

          <p class="card-foot">
            <template v-if="content != null">
              点位 {{ pointCount }} 个 · 发布版本 v{{ publishedVersion }} ·
              <span :class="realtime.isCommunicationLost ? 'text-warn' : 'text-ok'">
                {{ realtime.isCommunicationLost ? '通讯中断，显示最后值' : '实时通讯正常' }}
              </span>
            </template>
            <template v-else>选择画面后可查看等距场景</template>
          </p>
        </section>

        <aside class="board-card board-card--alarms">
          <header class="card-head">
            <h3>活动告警</h3>
            <span class="card-badge">{{ alarms.length }}</span>
          </header>
          <ul v-if="alarms.length > 0" class="alarm-list">
            <li v-for="alarm in displayedAlarms" :key="alarm.id" class="alarm-item">
              <span class="alarm-level" :class="levelClass(alarm.level)">
                {{ levelLabel(alarm.level) }}
              </span>
              <div class="alarm-body">
                <p class="alarm-title">点位 {{ shortId(alarm.pointId) }}</p>
                <p class="alarm-meta">
                  {{ formatTime(alarm.triggeredAt) }}
                  <span v-if="(alarm.occurrenceCount ?? 1) > 1">× {{ alarm.occurrenceCount }}</span>
                </p>
              </div>
            </li>
          </ul>
          <p v-else class="alarm-empty">当前没有活动告警</p>
          <p v-if="alarms.length > displayedAlarms.length" class="card-foot">
            仅显示最近 {{ displayedAlarms.length }} 条，共 {{ alarms.length }} 条
          </p>
        </aside>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'

import { alarmApi } from '@/api/alarm'
import { assetApi, type SpaceNode } from '@/api/assets'
import { energyApi, type EnergyKpiItem } from '@/api/energy'
import { graphicApi, type Graphic } from '@/api/graphics'
import { ApiError } from '@/api/http'
import GraphicCanvas from '@/graphic-engine/GraphicCanvas.vue'
import { useGraphicRuntime } from '@/graphic-engine/useGraphicRuntime'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

import Building3D from '../components/Building3D.vue'
import IsoStage from '../components/IsoStage.vue'

type ActiveAlarm = Awaited<ReturnType<typeof alarmApi.active>>[number]

interface FloorItem {
  id: string
  name: string
  deviceCount: number
}

const LEVEL_LABELS: Record<number, string> = { 1: '紧急', 2: '重要', 3: '次要', 4: '提示' }

const REFRESH_INTERVAL = 30_000

const auth = useAuthStore()

const realtime = useRealtimeStore()

const router = useRouter()

const {
  content,
  bound,
  states,
  symbols,
  loading: runtimeLoading,
  errorMessage: runtimeError,
  pointCount,
  publishedVersion,
  load,
  clear,
} = useGraphicRuntime()

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const graphics = ref<Graphic[]>([])

const selectedGraphicId = ref<string | null>(null)

const floors = ref<FloorItem[]>([])

const selectedFloorId = ref<string | null>(null)

const alarms = ref<ActiveAlarm[]>([])

const kpiItems = ref<EnergyKpiItem[]>([])

const mode = ref<'iso' | 'flat'>('iso')

const autoRotate = ref(false)

const isFullscreen = ref(false)

const boardEl = ref<HTMLDivElement | null>(null)

let timer: ReturnType<typeof setInterval> | null = null

const publishedGraphics = computed(() =>
  graphics.value.filter((item) => item.publishedVersion > 0),
)

const selectedFloor = computed(
  () => floors.value.find((item) => item.id === selectedFloorId.value) ?? null,
)

const displayedAlarms = computed(() =>
  [...alarms.value]
    .sort((left, right) => left.level - right.level || right.triggeredAt.localeCompare(left.triggeredAt))
    .slice(0, 12),
)

const cards = computed(() => {
  const primary = kpiItems.value[0]
  const maxLevel = alarms.value.reduce((level, item) => Math.min(level, item.level), 4)
  return [
    {
      label: '通讯状态',
      value: realtime.isCommunicationLost ? '中断' : '正常',
      unit: '',
      tone: realtime.isCommunicationLost ? 'tone-alarm' : 'tone-ok',
      note: realtime.isCommunicationLost ? '请检查实时通道' : '实时推送已连接',
    },
    {
      label: '实时点位',
      value: String(Object.keys(realtime.values).length),
      unit: '个',
      tone: '',
      note: `当前场景订阅 ${pointCount.value} 个`,
    },
    {
      label: '活动告警',
      value: String(alarms.value.length),
      unit: '条',
      tone: alarms.value.length > 0 ? 'tone-warn' : '',
      note: alarms.value.length > 0 ? `最高级别 ${levelLabel(maxLevel)}` : '暂无告警',
    },
    {
      label: '今日能耗',
      value: primary == null || primary.value == null ? '—' : formatValue(primary.value),
      unit: primary?.unit ?? '',
      tone: '',
      note: primary?.name ?? '暂无能耗数据',
    },
  ]
})

onMounted(() => {
  void reloadAll()
  timer = setInterval(() => {
    void refreshIndicators()
  }, REFRESH_INTERVAL)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  if (timer != null) {
    clearInterval(timer)
    timer = null
  }
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  clear()
})

watch(
  () => auth.activeProjectId,
  () => {
    selectedGraphicId.value = null
    selectedFloorId.value = null
    clear()
    void reloadAll()
  },
)

watch(runtimeError, (value) => {
  if (value != null) {
    errorMessage.value = value
  }
})

async function reloadAll(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  await Promise.all([loadGraphics(), loadSpaces(), refreshIndicators()])
  loading.value = false
}

async function refreshIndicators(): Promise<void> {
  await Promise.all([loadAlarms(), loadKpi()])
}

async function loadGraphics(): Promise<void> {
  try {
    const page = await graphicApi.list({ page: 1, size: 100 })
    graphics.value = page.items
    const published = page.items.filter((item) => item.publishedVersion > 0)
    const current = selectedGraphicId.value
    if (current != null && published.some((item) => item.id === current)) {
      await loadScene(current)
      return
    }
    selectedGraphicId.value = published[0]?.id ?? null
    await loadScene(selectedGraphicId.value)
  } catch (error) {
    errorMessage.value = toMessage(error, '加载画面列表失败')
  }
}

async function loadScene(id: string | null): Promise<void> {
  if (id == null) {
    clear()
    return
  }
  await load(id)
}

function onGraphicChange(value: string | null): void {
  void loadScene(value)
}

async function loadSpaces(): Promise<void> {
  try {
    const tree = await assetApi.spaceTree()
    floors.value = collectFloors(tree)
    if (selectedFloorId.value == null || !floors.value.some((item) => item.id === selectedFloorId.value)) {
      selectedFloorId.value = floors.value[0]?.id ?? null
    }
  } catch (error) {
    errorMessage.value = toMessage(error, '加载空间树失败')
  }
}

function collectFloors(nodes: SpaceNode[]): FloorItem[] {
  const result: FloorItem[] = []
  const walk = (list: SpaceNode[]): void => {
    for (const node of list) {
      if (node.type === 'FLOOR') {
        result.push({ id: node.id, name: node.name, deviceCount: countDescendants(node) })
      }
      if (node.children != null && node.children.length > 0) {
        walk(node.children)
      }
    }
  }
  walk(nodes)
  return result
}

function countDescendants(node: SpaceNode): number {
  const children = node.children ?? []
  return children.reduce((sum, child) => sum + 1 + countDescendants(child), 0)
}

async function loadAlarms(): Promise<void> {
  try {
    alarms.value = await alarmApi.active()
  } catch (error) {
    errorMessage.value = toMessage(error, '加载活动告警失败')
  }
}

async function loadKpi(): Promise<void> {
  try {
    const date = today()
    const result = await energyApi.kpi(date, date)
    kpiItems.value = result.items
  } catch {
    kpiItems.value = []
  }
}

function toggleFullscreen(): void {
  if (document.fullscreenElement == null) {
    void boardEl.value?.requestFullscreen()
    return
  }
  void document.exitFullscreen()
}

function onFullscreenChange(): void {
  isFullscreen.value = document.fullscreenElement != null
}

function goGraphics(): void {
  void router.push('/graphics')
}

function levelLabel(level: number): string {
  return LEVEL_LABELS[level] ?? `级别 ${level}`
}

function levelClass(level: number): string {
  return `level-${Math.min(4, Math.max(1, level))}`
}

function shortId(id: string): string {
  return id.length > 8 ? `…${id.slice(-6)}` : id
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('zh-CN', { hour12: false, month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

function formatValue(value: number): string {
  return Math.abs(value) >= 100 ? value.toFixed(0) : value.toFixed(2)
}

function today(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

function toMessage(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback
}
</script>

<style scoped>
.visual-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.board {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px;
  border-radius: 12px;
  background:
    radial-gradient(ellipse at 15% 0%, rgba(56, 189, 248, 0.14), transparent 55%),
    linear-gradient(165deg, #0b1220 0%, #0f1a2b 100%);
  border: 1px solid rgba(56, 189, 248, 0.16);
}

.board:fullscreen {
  border-radius: 0;
  padding: 20px;
  overflow: auto;
}

.board-kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.kpi {
  padding: 12px 14px;
  border-radius: 10px;
  background: linear-gradient(150deg, rgba(30, 41, 59, 0.9), rgba(15, 23, 42, 0.75));
  border: 1px solid rgba(148, 163, 184, 0.18);
}

.kpi-label {
  margin: 0 0 6px;
  font-size: 12px;
  color: #94a3b8;
}

.kpi-value {
  margin: 0;
  font-size: 26px;
  font-weight: 600;
  color: #e2e8f0;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.kpi-unit {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 400;
  color: #94a3b8;
}

.kpi-note {
  margin: 6px 0 0;
  font-size: 12px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tone-ok {
  color: #34d399;
}

.tone-warn {
  color: #fbbf24;
}

.tone-alarm {
  color: #f87171;
}

.board-main {
  display: grid;
  grid-template-columns: minmax(280px, 0.95fr) minmax(0, 1.7fr) minmax(240px, 0.8fr);
  grid-template-areas: 'building scene alarms';
  gap: 12px;
  align-items: stretch;
}

.board-card--building {
  grid-area: building;
}

.board-card--scene {
  grid-area: scene;
}

.board-card--alarms {
  grid-area: alarms;
}

.board-card {
  display: flex;
  flex-direction: column;
  min-height: 340px;
  padding: 12px;
  border-radius: 10px;
  background: rgba(15, 23, 42, 0.7);
  border: 1px solid rgba(148, 163, 184, 0.16);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.card-head h3 {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
  letter-spacing: 0.04em;
}

.card-switch {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #94a3b8;
}

.card-tools {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-badge {
  min-width: 20px;
  padding: 1px 6px;
  border-radius: 10px;
  background: rgba(248, 113, 113, 0.18);
  color: #fca5a5;
  font-size: 11px;
  text-align: center;
}

.card-foot {
  margin: 8px 0 0;
  font-size: 12px;
  color: #64748b;
}

.text-ok {
  color: #34d399;
}

.text-warn {
  color: #fbbf24;
}

.scene-stage {
  flex: 1;
  min-height: 260px;
}

.scene-canvas {
  width: 100%;
  height: 100%;
}

.scene-canvas :deep(.canvas-toolbar) {
  display: none;
}

.scene-empty {
  height: 100%;
  min-height: 240px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #94a3b8;
  font-size: 13px;
  text-align: center;
}

.scene-empty p {
  margin: 0;
}

.scene-empty-hint {
  font-size: 12px;
  color: #64748b;
  max-width: 320px;
  line-height: 1.6;
}

.alarm-list {
  flex: 1;
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow: auto;
  max-height: 360px;
}

.alarm-item {
  display: flex;
  gap: 8px;
  padding: 8px;
  border-radius: 8px;
  background: rgba(30, 41, 59, 0.6);
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.alarm-level {
  flex: none;
  align-self: flex-start;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
}

.level-1 {
  background: rgba(248, 113, 113, 0.2);
  color: #fca5a5;
}

.level-2 {
  background: rgba(251, 191, 36, 0.18);
  color: #fcd34d;
}

.level-3 {
  background: rgba(56, 189, 248, 0.16);
  color: #7dd3fc;
}

.level-4 {
  background: rgba(148, 163, 184, 0.16);
  color: #cbd5e1;
}

.alarm-body {
  min-width: 0;
}

.alarm-title {
  margin: 0;
  font-size: 12px;
  color: #e2e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.alarm-meta {
  margin: 2px 0 0;
  font-size: 11px;
  color: #64748b;
  display: flex;
  gap: 8px;
}

.alarm-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0;
  color: #64748b;
  font-size: 12px;
}

@media (max-width: 1400px) {
  .board-main {
    grid-template-columns: minmax(260px, 1fr) minmax(0, 1fr);
    grid-template-areas:
      'building alarms'
      'scene scene';
  }

  .board-card--scene {
    min-height: 380px;
  }

  .alarm-list {
    max-height: 220px;
  }
}

@media (max-width: 900px) {
  .board-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .board-main {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas:
      'building'
      'scene'
      'alarms';
  }

  .card-head {
    flex-wrap: wrap;
    row-gap: 6px;
  }

  .card-tools {
    flex-wrap: wrap;
  }
}
</style>
