<template>
  <section class="page visual-page">
    <header class="page-head">
      <div>
        <h2 class="page-title">可视化总览</h2>
        <p class="page-subtitle">
          3D 楼栋模型按楼层与房间体量建模，选中楼层后联动 2.5D 等距模型与实时数据，可直达楼层精细化设计
        </p>
      </div>
      <div class="toolbar">
        <el-radio-group v-model="dataSource" size="small">
          <el-radio-button value="demo">演示数据</el-radio-button>
          <el-radio-button value="real">真实数据</el-radio-button>
        </el-radio-group>
        <el-button :loading="loading" @click="reloadAll()">刷新</el-button>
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
        <section class="board-card board-card--model">
          <header class="card-head">
            <h3>3D 楼栋模型</h3>
            <div class="card-tools">
              <el-tag v-if="isDemo" size="small" type="warning" effect="dark">演示数据</el-tag>
              <label class="card-switch">
                <el-switch v-model="autoRotate" size="small" />
                <span>自动旋转</span>
              </label>
            </div>
          </header>
          <BuildingModel
            :floors="displayFloors"
            :selected-id="selectedFloorId"
            :stats="displayStats"
            :auto-rotate="autoRotate"
            :show-core="isDemo"
            @select="onSelectFloor"
          />
        </section>

        <aside class="board-card board-card--detail">
          <header class="card-head">
            <h3>{{ selectedFloor?.name ?? '楼层详情' }}</h3>
            <el-tag v-if="selectedFloor != null" size="small" type="info">
              {{ selectedFloor.code }}
            </el-tag>
          </header>

          <template v-if="selectedFloor != null">
            <div class="detail-stats">
              <div class="stat">
                <span class="stat-value">{{ detailStats.areaM2 }}</span>
                <span class="stat-label">面积 m²</span>
              </div>
              <div class="stat">
                <span class="stat-value">{{ detailStats.roomCount }}</span>
                <span class="stat-label">房间</span>
              </div>
              <div class="stat">
                <span class="stat-value">{{ detailStats.equipCount }}</span>
                <span class="stat-label">设备</span>
              </div>
              <div class="stat">
                <span class="stat-value">{{ detailStats.pointCount }}</span>
                <span class="stat-label">点位</span>
              </div>
              <div class="stat">
                <span class="stat-value" :class="{ 'tone-alarm': detailStats.alarmCount > 0 }">
                  {{ detailStats.alarmCount }}
                </span>
                <span class="stat-label">告警</span>
              </div>
            </div>

            <h4 class="detail-sub">房间分布</h4>
            <ul class="room-list">
              <li v-for="room in displayRoomRows" :key="room.id" :class="{ alarm: room.alarm }">
                <span class="room-dot" :style="{ background: room.color }"></span>
                <span class="room-name">{{ room.name }}</span>
                <span class="room-usage">{{ room.usageText }}</span>
                <span class="room-area">{{ room.areaM2 }} m²</span>
                <span class="room-devices">{{ room.deviceCount }}</span>
              </li>
              <li v-if="displayRoomRows.length === 0" class="empty-line">该楼层没有房间节点</li>
            </ul>

            <h4 class="detail-sub">设备实时值</h4>
            <ul class="device-list">
              <li v-for="device in displayDeviceRows" :key="device.id">
                <span class="device-name">{{ device.name }}</span>
                <span class="device-point">{{ device.pointName }}</span>
                <span class="device-value" :class="device.tone">{{ device.valueText }}</span>
              </li>
              <li v-if="displayDeviceRows.length === 0" class="empty-line">该楼层暂无设备</li>
            </ul>

            <el-button
              class="detail-action"
              type="primary"
              size="small"
              :loading="openingDesign"
              @click="openFloorDesign"
            >
              进入 {{ selectedFloor.name }} 精细化设计
            </el-button>
          </template>
          <p v-else class="detail-empty">在左侧 3D 楼栋中点击楼层查看详情</p>
        </aside>
      </div>

      <div class="board-lower">
        <section class="board-card board-card--scene">
          <header class="card-head">
            <h3>2.5D 等距模型</h3>
            <div class="card-tools">
              <el-radio-group v-model="sceneMode" size="small">
                <el-radio-button value="plant">机房等距</el-radio-button>
                <el-radio-button value="floor">楼层模型</el-radio-button>
                <el-radio-button value="graphic">组态画面</el-radio-button>
              </el-radio-group>
              <el-select
                v-if="sceneMode === 'graphic'"
                v-model="selectedGraphicId"
                size="small"
                placeholder="选择已发布画面"
                style="width: 180px"
                @change="onGraphicChange"
              >
                <el-option
                  v-for="item in publishedGraphics"
                  :key="item.id"
                  :label="`${item.name}（v${item.publishedVersion}）`"
                  :value="item.id"
                />
              </el-select>
            </div>
          </header>

          <IsoPlantModel v-if="sceneMode === 'plant'" class="scene-iso" />

          <IsoFloor
            v-else-if="sceneMode === 'floor'"
            :floor-name="selectedFloor?.name ?? ''"
            :floor-no="selectedFloor?.floorNo ?? 0"
            :rooms="displayIsoRooms"
            :total-area="detailStats.areaM2"
            :show-core="isDemo"
          />

          <IsoStage v-else mode="iso">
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
                先把组态画面发布，再回到本页通过「组态画面」查看等距场景
              </p>
              <el-button size="small" @click="goGraphics">前往组态画面</el-button>
            </div>
          </IsoStage>

          <p class="card-foot">
            <template v-if="sceneMode === 'plant'">
              冷冻机房等距模型 · 冷水机组 3 台 · 水泵 6 台 · 冷却塔 2 台 · 板式换热器 2 台 · 定压罐 1 座 ·
              <span class="text-ok">拖拽可旋转视角</span>
            </template>
            <template v-else-if="sceneMode === 'floor'">
              {{ selectedFloor?.name ?? '未选择楼层' }} · 房间 {{ detailStats.roomCount }} 个 · 设备
              {{ detailStats.equipCount }} 台 · 点位 {{ detailStats.pointCount }} 个 ·
              <span :class="realtime.isCommunicationLost ? 'text-warn' : 'text-ok'">
                {{ realtime.isCommunicationLost ? '通讯中断，显示最后值' : '实时通讯正常' }}
              </span>
            </template>
            <template v-else> 已发布画面 {{ publishedGraphics.length }} 个 </template>
          </p>
        </section>

        <aside class="board-card board-card--alarms">
          <header class="card-head">
            <h3>活动告警</h3>
            <span class="card-badge">{{ displayAlarms.length }}</span>
          </header>
          <ul v-if="displayAlarms.length > 0" class="alarm-list">
            <li v-for="alarm in displayedAlarms" :key="alarm.id" class="alarm-item">
              <span class="alarm-level" :class="levelClass(alarm.level)">
                {{ levelLabel(alarm.level) }}
              </span>
              <div class="alarm-body">
                <p class="alarm-title">{{ alarm.title }}</p>
                <p class="alarm-meta">
                  {{ formatTime(alarm.triggeredAt) }}
                  <span v-if="(alarm.occurrenceCount ?? 1) > 1">× {{ alarm.occurrenceCount }}</span>
                </p>
              </div>
            </li>
          </ul>
          <p v-else class="alarm-empty">当前没有活动告警</p>
          <p v-if="displayAlarms.length > displayedAlarms.length" class="card-foot">
            仅显示最近 {{ displayedAlarms.length }} 条，共 {{ displayAlarms.length }} 条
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
import { assetApi, type Equipment, type Point } from '@/api/assets'
import { energyApi, type EnergyKpiItem } from '@/api/energy'
import { graphicApi, type Graphic } from '@/api/graphics'
import { ApiError } from '@/api/http'
import GraphicCanvas from '@/graphic-engine/GraphicCanvas.vue'
import { useGraphicRuntime } from '@/graphic-engine/useGraphicRuntime'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

import BuildingModel from '../components/BuildingModel.vue'
import IsoFloor from '../components/IsoFloor.vue'
import IsoPlantModel from '../components/IsoPlantModel.vue'
import IsoStage from '../components/IsoStage.vue'
import {
  collectFloors,
  usageColor,
  usageLabel,
  type FloorModel,
  type FloorStats,
  type IsoRoom,
} from '../model/buildingModel'
import {
  VIRTUAL_ALARMS,
  VIRTUAL_BUILDING,
  virtualPointText,
} from '../model/virtualModel'

type ActiveAlarm = Awaited<ReturnType<typeof alarmApi.active>>[number]

const LEVEL_LABELS: Record<number, string> = { 1: '紧急', 2: '重要', 3: '次要', 4: '提示' }

const REFRESH_INTERVAL = 30_000

const SUBSCRIBE_VIEW = 'visual-board'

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
  load,
  clear,
} = useGraphicRuntime()

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const openingDesign = ref(false)

const floors = ref<FloorModel[]>([])

const selectedFloorId = ref<string | null>(null)

const equipments = ref<Equipment[]>([])

const points = ref<Point[]>([])

const alarms = ref<ActiveAlarm[]>([])

const kpiItems = ref<EnergyKpiItem[]>([])

const graphics = ref<Graphic[]>([])

const selectedGraphicId = ref<string | null>(null)

const sceneMode = ref<'plant' | 'floor' | 'graphic'>('plant')

const autoRotate = ref(true)

/** 数据源：演示数据（内置虚拟楼栋）或真实项目数据。 */
const dataSource = ref<'demo' | 'real'>('demo')

const demoTick = ref(0)

const isDemo = computed(() => dataSource.value === 'demo')

const isFullscreen = ref(false)

const boardEl = ref<HTMLDivElement | null>(null)

let timer: ReturnType<typeof setInterval> | null = null

let demoTimer: ReturnType<typeof setInterval> | null = null

let subscribedPoints: string[] = []

/* ------------------------------ 楼层与聚合 ------------------------------ */

const selectedFloor = computed(
  () => displayFloors.value.find((item) => item.id === selectedFloorId.value) ?? null,
)

const equipById = computed(() => {
  const map = new Map<string, Equipment>()
  for (const item of equipments.value) {
    map.set(item.id, item)
  }
  return map
})

/** 告警无空间字段：按设备的 spaceId 归属到楼层，识别不到的计入楼栋级。 */
const alarmFloorMap = computed(() => {
  const map: Record<string, number> = {}
  for (const alarm of alarms.value) {
    const floorId = floorIdOfEquipment(alarm.equipId ?? null)
    if (floorId != null) {
      map[floorId] = (map[floorId] ?? 0) + 1
    }
  }
  return map
})

/** 每层最高告警等级，用于 3D 光晕配色。 */
const alarmLevelMap = computed(() => {
  const map: Record<string, number> = {}
  for (const alarm of alarms.value) {
    const floorId = floorIdOfEquipment(alarm.equipId ?? null)
    if (floorId == null) {
      continue
    }
    map[floorId] = Math.min(map[floorId] ?? 9, alarm.level)
  }
  return map
})

const floorStats = computed<Record<string, FloorStats>>(() => {
  const result: Record<string, FloorStats> = {}
  for (const floor of floors.value) {
    const ids = new Set(floor.spaceIds)
    let equipCount = 0
    for (const item of equipments.value) {
      if (ids.has(item.spaceId)) {
        equipCount += 1
      }
    }
    let pointCount = 0
    for (const item of points.value) {
      if (item.spaceId != null && ids.has(item.spaceId)) {
        pointCount += 1
      }
    }
    result[floor.id] = {
      equipCount,
      pointCount,
      alarmCount: alarmFloorMap.value[floor.id] ?? 0,
      alarmLevel: alarmLevelMap.value[floor.id] ?? 0,
      areaM2: Math.round(floor.areaM2),
      roomCount: floor.rooms.length,
    }
  }
  return result
})

/** 演示楼栋：把内置虚拟楼层映射为与真实数据一致的模型结构。 */
const virtualFloors = computed<FloorModel[]>(() =>
  VIRTUAL_BUILDING.map((floor) => ({
    id: floor.id,
    code: floor.code,
    name: floor.name,
    floorNo: floor.floorNo,
    areaM2: floor.areaM2,
    spaceIds: [floor.id],
    rooms: floor.rooms.map((room) => ({
      id: room.id,
      code: room.code,
      name: room.name,
      usageType: room.usageType,
      areaM2: room.areaM2,
      x: room.x,
      y: room.y,
      width: room.width,
      height: room.height,
    })),
  })),
)

const virtualStats = computed<Record<string, FloorStats>>(() => {
  const result: Record<string, FloorStats> = {}
  for (const floor of VIRTUAL_BUILDING) {
    let equipCount = 0
    let pointCount = 0
    for (const room of floor.rooms) {
      equipCount += room.devices.length
      for (const device of room.devices) {
        pointCount += device.points.length
      }
    }
    const floorAlarms = VIRTUAL_ALARMS.filter((alarm) => alarm.floorId === floor.id)
    result[floor.id] = {
      equipCount,
      pointCount,
      alarmCount: floorAlarms.length,
      alarmLevel: floorAlarms.length === 0 ? 0 : Math.min(...floorAlarms.map((alarm) => alarm.level)),
      areaM2: Math.round(floor.areaM2),
      roomCount: floor.rooms.length,
    }
  }
  return result
})

const displayFloors = computed(() => (isDemo.value ? virtualFloors.value : floors.value))

const displayStats = computed(() => (isDemo.value ? virtualStats.value : floorStats.value))

const detailStats = computed<FloorStats>(() => {
  const floor = selectedFloor.value
  if (floor == null) {
    return { equipCount: 0, pointCount: 0, alarmCount: 0, alarmLevel: 0, areaM2: 0, roomCount: 0 }
  }
  return displayStats.value[floor.id] ?? { equipCount: 0, pointCount: 0, alarmCount: 0, alarmLevel: 0, areaM2: 0, roomCount: 0 }
})

/** 选中楼层下的设备（含其所属点位）。 */
const floorEquipments = computed(() => {
  const floor = selectedFloor.value
  if (floor == null) {
    return []
  }
  const ids = new Set(floor.spaceIds)
  return equipments.value.filter((item) => ids.has(item.spaceId))
})

const roomRows = computed(() => {
  const floor = selectedFloor.value
  if (floor == null) {
    return []
  }
  return floor.rooms.map((room) => {
    const deviceCount = equipments.value.filter((item) => item.spaceId === room.id).length
    return {
      id: room.id,
      name: room.name,
      usageText: usageLabel(room.usageType),
      color: usageColor(room.usageType),
      areaM2: Math.round(room.areaM2),
      deviceCount,
      alarm: hasRoomAlarm(room.id),
    }
  })
})

const deviceRows = computed(() =>
  floorEquipments.value.slice(0, 8).map((equipment) => {
    const point = primaryPointOf(equipment.id)
    return {
      id: equipment.id,
      name: equipment.name,
      pointName: point?.name ?? '暂无点位',
      valueText: point == null ? '—' : valueText(point),
      tone: valueTone(equipment.id, point),
    }
  }),
)

const isoRooms = computed<IsoRoom[]>(() => {
  const floor = selectedFloor.value
  if (floor == null) {
    return []
  }
  return floor.rooms.map((room) => ({
    id: room.id,
    name: room.name,
    areaM2: room.areaM2,
    usageText: usageLabel(room.usageType),
    color: usageColor(room.usageType),
    alarm: hasRoomAlarm(room.id),
    x: room.x,
    y: room.y,
    width: room.width,
    height: room.height,
    devices: devicesOfRoom(room.id),
  }))
})

const demoFloor = computed(
  () => VIRTUAL_BUILDING.find((floor) => floor.id === selectedFloorId.value) ?? null,
)

const demoAlarmDevices = computed(
  () => new Set(VIRTUAL_ALARMS.filter((alarm) => alarm.floorId === selectedFloorId.value).map((alarm) => alarm.deviceId)),
)

const demoIsoRooms = computed<IsoRoom[]>(() => {
  const floor = demoFloor.value
  if (floor == null) {
    return []
  }
  const alarmDevices = demoAlarmDevices.value
  return floor.rooms.map((room) => ({
    id: room.id,
    name: room.name,
    areaM2: room.areaM2,
    usageText: usageLabel(room.usageType),
    color: usageColor(room.usageType),
    alarm: room.devices.some((device) => alarmDevices.has(device.id)),
    x: room.x,
    y: room.y,
    width: room.width,
    height: room.height,
    devices: room.devices.map((device) => {
      const point = device.points[0]
      return {
        id: device.id,
        name: device.name,
        value: virtualPointText(point, demoTick.value),
        tone: alarmDevices.has(device.id) ? 'alarm' : 'ok',
        planX: device.planX,
        planY: device.planY,
      }
    }),
  }))
})

const demoRoomRows = computed(() => {
  const floor = demoFloor.value
  if (floor == null) {
    return []
  }
  const alarmDevices = demoAlarmDevices.value
  return floor.rooms.map((room) => ({
    id: room.id,
    name: room.name,
    usageText: usageLabel(room.usageType),
    color: usageColor(room.usageType),
    areaM2: Math.round(room.areaM2),
    deviceCount: room.devices.length,
    alarm: room.devices.some((device) => alarmDevices.has(device.id)),
  }))
})

const demoDeviceRows = computed(() => {
  const floor = demoFloor.value
  if (floor == null) {
    return []
  }
  const alarmDevices = demoAlarmDevices.value
  const rows: {
    id: string
    name: string
    pointName: string
    valueText: string
    tone: string
  }[] = []
  for (const room of floor.rooms) {
    for (const device of room.devices) {
      const point = device.points[0]
      rows.push({
        id: device.id,
        name: device.name,
        pointName: `${room.name} · ${point.name}`,
        valueText: virtualPointText(point, demoTick.value),
        tone: alarmDevices.has(device.id) ? 'alarm' : 'ok',
      })
    }
  }
  return rows.slice(0, 10)
})

const displayIsoRooms = computed(() => (isDemo.value ? demoIsoRooms.value : isoRooms.value))

const displayRoomRows = computed(() => (isDemo.value ? demoRoomRows.value : roomRows.value))

const displayDeviceRows = computed(() => (isDemo.value ? demoDeviceRows.value : deviceRows.value))

const publishedGraphics = computed(() =>
  graphics.value.filter((item) => item.publishedVersion > 0),
)

const floorPlanGraphics = computed(() => graphics.value.filter((item) => item.kind === 'FLOOR_PLAN'))

const displayAlarms = computed(() => {
  if (isDemo.value) {
    return VIRTUAL_ALARMS.map((alarm) => ({
      id: alarm.id,
      level: alarm.level,
      title: alarm.title,
      triggeredAt: alarm.triggeredAt,
      occurrenceCount: alarm.occurrenceCount,
    }))
  }
  return alarms.value.map((alarm) => ({
    id: alarm.id,
    level: alarm.level,
    title: alarmTitle(alarm),
    triggeredAt: alarm.triggeredAt,
    occurrenceCount: alarm.occurrenceCount ?? 1,
  }))
})

const displayedAlarms = computed(() =>
  [...displayAlarms.value]
    .sort(
      (left, right) => left.level - right.level || right.triggeredAt.localeCompare(left.triggeredAt),
    )
    .slice(0, 12),
)

const totalRooms = computed(() =>
  displayFloors.value.reduce((sum, floor) => sum + floor.rooms.length, 0),
)

const totalPoints = computed(() =>
  displayFloors.value.reduce((sum, floor) => sum + (displayStats.value[floor.id]?.pointCount ?? 0), 0),
)

const cards = computed(() => {
  const primary = kpiItems.value[0]
  const maxLevel = displayAlarms.value.reduce((level, item) => Math.min(level, item.level), 4)
  return [
    {
      label: '通讯状态',
      value: realtime.isCommunicationLost ? '中断' : '正常',
      unit: '',
      tone: realtime.isCommunicationLost ? 'tone-alarm' : 'tone-ok',
      note: realtime.isCommunicationLost ? '请检查实时通道' : '实时推送已连接',
    },
    {
      label: '楼栋规模',
      value: String(displayFloors.value.length),
      unit: '层',
      tone: '',
      note: `房间 ${totalRooms.value} 个 · 点位 ${totalPoints.value} 个`,
    },
    {
      label: '活动告警',
      value: String(displayAlarms.value.length),
      unit: '条',
      tone: displayAlarms.value.length > 0 ? 'tone-warn' : '',
      note: displayAlarms.value.length > 0 ? `最高级别 ${levelLabel(maxLevel)}` : '暂无告警',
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


/* ------------------------------ 数据加载 ------------------------------ */

onMounted(() => {
  void reloadAll()
  timer = setInterval(() => {
    void refreshIndicators()
  }, REFRESH_INTERVAL)
  demoTimer = setInterval(() => {
    if (isDemo.value) {
      demoTick.value += 1
    }
  }, 4000)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  if (timer != null) {
    clearInterval(timer)
    timer = null
  }
  if (demoTimer != null) {
    clearInterval(demoTimer)
    demoTimer = null
  }
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  unsubscribeRealtime()
  clear()
})

watch(
  [displayFloors, selectedFloorId],
  () => {
    const list = displayFloors.value
    if (!list.some((item) => item.id === selectedFloorId.value)) {
      selectedFloorId.value = list[0]?.id ?? null
    }
  },
  { immediate: true },
)

watch(
  () => auth.activeProjectId,
  () => {
    selectedFloorId.value = null
    selectedGraphicId.value = null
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
  await Promise.all([loadSpaces(), loadAssets(), refreshIndicators(), loadGraphics()])
  loading.value = false
}

async function refreshIndicators(): Promise<void> {
  await Promise.all([loadAlarms(), loadKpi()])
}

async function loadSpaces(): Promise<void> {
  try {
    const tree = await assetApi.spaceTree()
    floors.value = collectFloors(tree)
    if (selectedFloorId.value == null) {
      selectedFloorId.value = floors.value[0]?.id ?? null
    }
  } catch (error) {
    errorMessage.value = toMessage(error, '加载空间树失败')
  }
}

async function loadAssets(): Promise<void> {
  try {
    const [equipPage, pointPage] = await Promise.all([
      assetApi.listEquipments({ page: 1, size: 200 }),
      assetApi.listPoints({ page: 1, size: 500 }),
    ])
    equipments.value = equipPage.items
    points.value = pointPage.items
    subscribeRealtime()
  } catch (error) {
    errorMessage.value = toMessage(error, '加载设备与点位失败')
  }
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

async function loadGraphics(): Promise<void> {
  try {
    const page = await graphicApi.list({ page: 1, size: 100 })
    graphics.value = page.items
    const published = page.items.filter((item) => item.publishedVersion > 0)
    if (!published.some((item) => item.id === selectedGraphicId.value)) {
      selectedGraphicId.value = published[0]?.id ?? null
      await loadScene(selectedGraphicId.value)
    }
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

/* ------------------------------ 实时订阅 ------------------------------ */

function subscribeRealtime(): void {
  const ids = points.value.map((item) => item.id)
  if (ids.length === 0) {
    return
  }
  unsubscribeRealtime()
  realtime.subscribeView(SUBSCRIBE_VIEW, ids)
  subscribedPoints = ids
}

function unsubscribeRealtime(): void {
  if (subscribedPoints.length === 0) {
    return
  }
  realtime.unsubscribeView(SUBSCRIBE_VIEW)
  subscribedPoints = []
}

/* ------------------------------ 楼层联动 ------------------------------ */

function onSelectFloor(id: string): void {
  selectedFloorId.value = id
}

function floorIdOfEquipment(equipId: string | null): string | null {
  if (equipId == null) {
    return null
  }
  const equipment = equipById.value.get(equipId)
  if (equipment == null) {
    return null
  }
  const floor = floors.value.find((item) => item.spaceIds.includes(equipment.spaceId))
  return floor?.id ?? null
}

function primaryPointOf(equipId: string): Point | null {
  return points.value.find((item) => item.equipId === equipId) ?? null
}

function hasRoomAlarm(roomId: string): boolean {
  for (const alarm of alarms.value) {
    const equipId = alarm.equipId ?? null
    if (equipId == null) {
      continue
    }
    const equipment = equipById.value.get(equipId)
    if (equipment != null && equipment.spaceId === roomId) {
      return true
    }
  }
  return false
}

function devicesOfRoom(roomId: string): IsoRoom['devices'] {
  const roomEquipments = equipments.value.filter((item) => item.spaceId === roomId)
  const result: IsoRoom['devices'] = []
  for (const equipment of roomEquipments) {
    const point = primaryPointOf(equipment.id)
    result.push({
      id: equipment.id,
      name: equipment.name,
      value: point == null ? '无点位' : valueText(point),
      tone: valueTone(equipment.id, point),
    })
  }
  if (result.length === 0) {
    for (const point of points.value.filter((item) => item.spaceId === roomId).slice(0, 3)) {
      result.push({ id: point.id, name: point.name, value: valueText(point), tone: valueTone(null, point) })
    }
  }
  return result
}

function valueText(point: Point): string {
  const live = realtime.values[point.id]
  if (live == null || live.value == null) {
    return '—'
  }
  if (point.valueType === 'DIGITAL') {
    return live.value > 0 ? '运行' : '停止'
  }
  const unit = point.unit ?? ''
  const value = Math.abs(live.value) >= 100 ? live.value.toFixed(0) : live.value.toFixed(1)
  return `${value}${unit}`
}

function valueTone(equipId: string | null, point: Point | null): IsoRoom['devices'][number]['tone'] {
  if (equipId != null && hasEquipAlarm(equipId)) {
    return 'alarm'
  }
  if (point == null) {
    return 'off'
  }
  const live = realtime.values[point.id]
  if (live == null || live.value == null) {
    return 'off'
  }
  if (live.quality != null && live.quality !== 0) {
    return 'warn'
  }
  if (realtime.isCommunicationLost) {
    return 'warn'
  }
  return 'ok'
}

function hasEquipAlarm(equipId: string): boolean {
  return alarms.value.some((alarm) => alarm.equipId === equipId)
}

/* ------------------------------ 精细化设计入口 ------------------------------ */

async function openFloorDesign(): Promise<void> {
  const floor = selectedFloor.value
  if (floor == null) {
    return
  }
  openingDesign.value = true
  try {
    const existing = floorPlanGraphics.value.find(
      (item) => item.name.includes(floor.name) || item.name.includes(floor.code),
    )
    if (existing != null) {
      await router.push({ name: 'graphic-floor-plan', params: { id: existing.id } })
      return
    }
    if (!auth.hasPermission('gfx:graphic:write')) {
      errorMessage.value = '缺少组态编辑权限，无法新建楼层平面图'
      return
    }
    const created = await graphicApi.create({
      name: `${floor.name} 平面图`,
      kind: 'FLOOR_PLAN',
    })
    graphics.value = [...graphics.value, created]
    await router.push({ name: 'graphic-floor-plan', params: { id: created.id } })
  } catch (error) {
    errorMessage.value = toMessage(error, '打开楼层精细化设计失败')
  } finally {
    openingDesign.value = false
  }
}

/* ------------------------------ 交互与格式化 ------------------------------ */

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

function alarmTitle(alarm: ActiveAlarm): string {
  const equipId = alarm.equipId ?? null
  const equipment = equipId == null ? null : equipById.value.get(equipId)
  if (equipment != null) {
    return `${equipment.name} · ${equipment.code}`
  }
  return `点位 …${alarm.pointId.slice(-6)}`
}

function levelLabel(level: number): string {
  return LEVEL_LABELS[level] ?? `级别 ${level}`
}

function levelClass(level: number): string {
  return `level-${Math.min(4, Math.max(1, level))}`
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('zh-CN', {
        hour12: false,
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
      })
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
  grid-template-columns: minmax(0, 1.9fr) minmax(280px, 0.85fr);
  grid-template-areas: 'model detail';
  gap: 12px;
  align-items: stretch;
}

.board-lower {
  display: grid;
  grid-template-columns: minmax(0, 1.9fr) minmax(280px, 0.85fr);
  grid-template-areas: 'scene alarms';
  gap: 12px;
  align-items: stretch;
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

.board-card--model {
  grid-area: model;
  min-height: 460px;
}

.board-card--model > :deep(.bm) {
  flex: 1;
}

.board-card--detail {
  grid-area: detail;
  min-height: 460px;
}

.board-card--scene {
  grid-area: scene;
  min-height: 420px;
}

.board-card--scene > .scene-iso {
  flex: 1;
  min-height: 340px;
}

.board-card--alarms {
  grid-area: alarms;
  min-height: 420px;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  flex-wrap: wrap;
  row-gap: 6px;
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
  flex-wrap: wrap;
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

.scene-canvas {
  width: 100%;
  height: 100%;
}

.scene-canvas :deep(.canvas-toolbar) {
  display: none;
}

.scene-empty {
  height: 100%;
  min-height: 260px;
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

/* 楼层详情 */
.detail-stats {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
  margin-bottom: 10px;
}

.stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 6px 2px;
  border-radius: 8px;
  background: rgba(30, 41, 59, 0.6);
  border: 1px solid rgba(148, 163, 184, 0.14);
}

.stat-value {
  font-size: 17px;
  font-weight: 600;
  color: #e2e8f0;
  font-variant-numeric: tabular-nums;
}

.stat-label {
  font-size: 10px;
  color: #64748b;
}

.detail-sub {
  margin: 8px 0 6px;
  font-size: 12px;
  font-weight: 600;
  color: #94a3b8;
  letter-spacing: 0.04em;
}

.room-list,
.device-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.room-list {
  max-height: 168px;
  overflow: auto;
}

.room-list li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 8px;
  border-radius: 6px;
  background: rgba(30, 41, 59, 0.55);
  font-size: 12px;
  color: #cbd5e1;
}

.room-list li.alarm {
  border: 1px solid rgba(248, 113, 113, 0.45);
}

.room-dot {
  width: 8px;
  height: 8px;
  border-radius: 2px;
  flex: none;
}

.room-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.room-usage {
  color: #7dd3fc;
  font-size: 11px;
}

.room-area {
  color: #94a3b8;
  font-variant-numeric: tabular-nums;
  font-size: 11px;
}

.room-devices {
  min-width: 16px;
  text-align: right;
  color: #fbbf24;
  font-variant-numeric: tabular-nums;
  font-size: 11px;
}

.device-list {
  max-height: 168px;
  overflow: auto;
}

.device-list li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 8px;
  border-radius: 6px;
  background: rgba(15, 23, 42, 0.6);
  border: 1px solid rgba(148, 163, 184, 0.12);
  font-size: 12px;
  color: #cbd5e1;
}

.device-name {
  flex: none;
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.device-point {
  flex: 1;
  min-width: 0;
  color: #64748b;
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.device-value {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  color: #34d399;
}

.device-value.warn {
  color: #fbbf24;
}

.device-value.alarm {
  color: #f87171;
}

.device-value.off {
  color: #64748b;
}

.empty-line {
  color: #64748b;
  font-size: 12px;
  padding: 6px 2px;
}

.detail-action {
  margin-top: auto;
  width: 100%;
}

.detail-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0;
  color: #64748b;
  font-size: 12px;
}

/* 告警 */
.alarm-list {
  flex: 1;
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow: auto;
  max-height: 340px;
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
  .board-main,
  .board-lower {
    grid-template-columns: minmax(0, 1fr) minmax(260px, 0.85fr);
  }
}

@media (max-width: 1100px) {
  .board-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .board-main {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas: 'model' 'detail';
  }

  .board-lower {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas: 'scene' 'alarms';
  }

  .board-card--detail,
  .board-card--alarms {
    min-height: 320px;
  }
}
</style>
