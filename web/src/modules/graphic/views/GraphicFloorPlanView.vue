<template>
  <section class="floor-plan">
    <header class="page-head">
      <RouterLink class="back" :to="{ name: 'graphics' }">← 返回</RouterLink>
      <h2 class="page-title">{{ graphic?.name ?? '楼层平面图' }}</h2>
      <span v-if="publishedVersion > 0" class="badge">已发布 v{{ publishedVersion }}</span>
      <span v-if="dirty && mode === 'edit'" class="dirty">未保存</span>
      <span class="spacer" />
      <div v-if="canWrite" class="mode-switch">
        <button
          type="button"
          :class="{ active: mode === 'view' }"
          @click="switchMode('view')"
        >
          预览
        </button>
        <button
          type="button"
          :class="{ active: mode === 'edit' }"
          @click="switchMode('edit')"
        >
          编辑
        </button>
      </div>
      <ConnectionStatus />
    </header>

    <p v-if="realtime.isCommunicationLost" class="comm-lost" role="status">
      通讯中断：热力着色暂停更新，恢复连接后自动刷新。
    </p>
    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <p v-if="loading" class="placeholder">平面图加载中…</p>

    <template v-else>
      <div class="plan-toolbar">
        <template v-if="mode === 'edit'">
          <label class="tool-button file-button">
            {{ uploading ? '上传中…' : '上传平面图' }}
            <input type="file" accept="image/*" :disabled="uploading" @change="onFileChange" />
          </label>
          <span class="divider" />
          <button
            type="button"
            class="tool-button"
            :class="{ active: tool === 'select' }"
            @click="tool = 'select'"
          >
            选择
          </button>
          <button
            type="button"
            class="tool-button"
            :class="{ active: tool === 'polygon' }"
            @click="startPolygon"
          >
            绘制区域
          </button>
          <button
            type="button"
            class="tool-button"
            :class="{ active: tool === 'equip' }"
            @click="startPlace('equip')"
          >
            放置设备
          </button>
          <button
            type="button"
            class="tool-button"
            :class="{ active: tool === 'sensor' }"
            @click="startPlace('sensor')"
          >
            放置传感器
          </button>
          <template v-if="tool === 'polygon'">
            <button
              type="button"
              class="tool-button"
              :disabled="draftPoints.length < 3"
              @click="finishPolygon"
            >
              完成区域（{{ draftPoints.length }} 点）
            </button>
            <button type="button" class="tool-button" @click="cancelPolygon">取消</button>
          </template>
          <span class="divider" />
          <button type="button" class="tool-button" :disabled="saving" @click="save()">
            {{ saving ? '保存中…' : '保存草稿' }}
          </button>
          <button
            type="button"
            class="tool-button primary"
            :disabled="publishing"
            @click="publish()"
          >
            {{ publishing ? '发布中…' : '发布' }}
          </button>
        </template>
        <template v-else>
          <span class="hint">只读预览：热力层随实时值更新</span>
          <RouterLink
            v-if="publishedVersion > 0"
            class="link"
            :to="{ name: 'graphic-runtime', params: { id: graphicId } }"
          >
            通用运行态
          </RouterLink>
        </template>
      </div>

      <div v-if="mode === 'edit' && tool === 'equip'" class="picker-bar">
        <label class="field">
          <span>设备</span>
          <select v-model="placeEquipId">
            <option v-for="equipment in equipments" :key="equipment.id" :value="equipment.id">
              {{ equipment.name }}（{{ equipment.equipType }}）
            </option>
          </select>
        </label>
        <span class="hint">选择设备后点击平面图放置标记</span>
      </div>

      <div v-if="mode === 'edit' && tool === 'sensor'" class="picker-bar">
        <label class="field">
          <span>点位</span>
          <select v-model="placePointId">
            <option v-for="point in points" :key="point.id" :value="point.id">
              {{ point.code }} · {{ point.name }}
            </option>
          </select>
        </label>
        <span class="hint">选择点位后点击平面图放置传感器标记</span>
      </div>

      <div class="plan-body">
        <div class="plan-stage">
          <FloorPlanCanvas
            :model="model"
            :image-url="imageUrl"
            :values="realtime.values"
            :communication-lost="realtime.isCommunicationLost"
            :selected-id="selectedId"
            :tool="tool"
            :draft-points="draftPoints"
            :editable="mode === 'edit'"
            :hint="canvasHint"
            @canvas-click="onCanvasClick"
            @select="onSelect"
            @move-marker="onMoveMarker"
            @marker-move-end="dirty = true"
          />
        </div>

        <aside class="plan-side">
          <section v-if="mode === 'edit' && selectedPolygon != null" class="panel">
            <h3 class="panel-title">区域属性</h3>
            <label class="field">
              <span>名称</span>
              <input type="text" :value="selectedPolygon.name" @change="onPolygonName" />
            </label>
            <label class="field">
              <span>温度点位</span>
              <select :value="selectedPolygon.pointId ?? ''" @change="onPolygonPoint">
                <option value="">不绑定</option>
                <option v-for="point in points" :key="point.id" :value="point.id">
                  {{ point.code }} · {{ point.name }}
                </option>
              </select>
            </label>
            <div class="range-row">
              <label class="field">
                <span>下限</span>
                <input type="number" :value="selectedPolygon.min" @change="onPolygonMin" />
              </label>
              <label class="field">
                <span>上限</span>
                <input type="number" :value="selectedPolygon.max" @change="onPolygonMax" />
              </label>
            </div>
            <label class="field">
              <span>所属空间</span>
              <select :value="selectedPolygon.spaceId ?? ''" @change="onPolygonSpace">
                <option value="">不关联</option>
                <option v-for="space in spaces" :key="space.id" :value="space.id">
                  {{ space.name }}
                </option>
              </select>
            </label>
            <p class="hint">当前值：{{ selectedPolygonValue }}</p>
            <button type="button" class="danger" @click="removeSelected">删除区域</button>
          </section>

          <section v-else-if="mode === 'edit' && selectedMarker != null" class="panel">
            <h3 class="panel-title">标记属性</h3>
            <label class="field">
              <span>名称</span>
              <input type="text" :value="selectedMarker.label" @change="onMarkerLabel" />
            </label>
            <label class="field">
              <span>监测点位</span>
              <select :value="selectedMarker.pointId ?? ''" @change="onMarkerPoint">
                <option value="">不绑定</option>
                <option v-for="point in points" :key="point.id" :value="point.id">
                  {{ point.code }} · {{ point.name }}
                </option>
              </select>
            </label>
            <p class="hint">来源：{{ markerSource }}</p>
            <p class="hint">当前值：{{ selectedMarkerValue }}</p>
            <button type="button" class="danger" @click="removeSelected">删除标记</button>
          </section>

          <section v-else-if="mode === 'edit'" class="panel">
            <h3 class="panel-title">画布</h3>
            <p class="hint">上传平面图后按图片尺寸调整画布，也可以手动设置。</p>
            <div class="range-row">
              <label class="field">
                <span>宽</span>
                <input type="number" :value="model.width" @change="onWidth" />
              </label>
              <label class="field">
                <span>高</span>
                <input type="number" :value="model.height" @change="onHeight" />
              </label>
            </div>
            <p class="hint">
              共 {{ model.polygons.length }} 个区域、{{ model.markers.length }} 个标记。
            </p>
          </section>

          <section class="panel">
            <h3 class="panel-title">热力着色</h3>
            <div class="legend-bar" />
            <div class="legend-labels">
              <span>{{ legendMin }} °C</span>
              <span>{{ legendMax }} °C</span>
            </div>
            <p class="hint">区域绑定温度点位后按色标范围着色；灰色表示无数据或通讯中断。</p>
          </section>

          <section class="panel">
            <h3 class="panel-title">区域温度</h3>
            <ul class="zone-list">
              <li
                v-for="polygon in model.polygons"
                :key="polygon.id"
                :class="{ selected: polygon.id === selectedId }"
                @click="onSelect(polygon.id)"
              >
                <span class="swatch" :style="{ background: zoneSwatch(polygon) }" />
                <span class="zone-name">{{ polygon.name }}</span>
                <span class="zone-value">{{ zoneValue(polygon) }}</span>
              </li>
              <li v-if="model.polygons.length === 0" class="empty">暂无区域</li>
            </ul>
          </section>
        </aside>
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { assetApi, type Equipment, type Point, type SpaceNode } from '@/api/assets'
import { fileObjectUrl, graphicApi, type Graphic } from '@/api/graphics'
import { ApiError } from '@/api/http'
import ConnectionStatus from '@/components/ConnectionStatus.vue'
import { formatNumber } from '@/graphic-engine/format'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

import FloorPlanCanvas from '../floorplan/FloorPlanCanvas.vue'
import {
  DEFAULT_HEAT_MAX,
  DEFAULT_HEAT_MIN,
  MARKER_SIZE,
  clampMarker,
  collectFloorPlanPointIds,
  emptyFloorPlan,
  heatColor,
  nextPlanId,
  readFloorPlan,
  writeFloorPlan,
  type FloorPlanModel,
  type PlanPoint,
  type PlanPolygon,
} from '../floorplan/floorplan'

type Tool = 'select' | 'polygon' | 'equip' | 'sensor'

type Mode = 'view' | 'edit'

const route = useRoute()

const auth = useAuthStore()

const realtime = useRealtimeStore()

const graphicId = computed(() => String(route.params.id ?? ''))

const graphic = ref<Graphic | null>(null)

const model = ref<FloorPlanModel>(emptyFloorPlan())

const mode = ref<Mode>('view')

const tool = ref<Tool>('select')

const selectedId = ref<string | null>(null)

const draftPoints = ref<PlanPoint[]>([])

const imageUrl = ref<string | null>(null)

const equipments = ref<Equipment[]>([])

const points = ref<Point[]>([])

const spaces = ref<{ id: string; name: string; type: string }[]>([])

const placeEquipId = ref('')

const placePointId = ref('')

const loading = ref(false)

const uploading = ref(false)

const saving = ref(false)

const publishing = ref(false)

const dirty = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

let viewId: string | null = null

const canWrite = computed(() => auth.hasPermission('gfx:graphic:write'))

const publishedVersion = computed(() => graphic.value?.publishedVersion ?? 0)

const selectedPolygon = computed<PlanPolygon | null>(
  () => model.value.polygons.find((polygon) => polygon.id === selectedId.value) ?? null,
)

const selectedMarker = computed(
  () => model.value.markers.find((marker) => marker.id === selectedId.value) ?? null,
)

const pointIndex = computed(() => {
  const map = new Map<string, Point>()
  for (const point of points.value) {
    map.set(point.id, point)
  }
  return map
})

const equipmentIndex = computed(() => {
  const map = new Map<string, Equipment>()
  for (const equipment of equipments.value) {
    map.set(equipment.id, equipment)
  }
  return map
})

const legendMin = computed(() => selectedPolygon.value?.min ?? DEFAULT_HEAT_MIN)

const legendMax = computed(() => selectedPolygon.value?.max ?? DEFAULT_HEAT_MAX)

const selectedPolygonValue = computed(() =>
  selectedPolygon.value == null ? '—' : valueText(selectedPolygon.value.pointId),
)

const selectedMarkerValue = computed(() =>
  selectedMarker.value == null ? '—' : valueText(selectedMarker.value.pointId),
)

const markerSource = computed(() => {
  const marker = selectedMarker.value
  if (marker == null) {
    return '—'
  }
  if (marker.equipId != null) {
    return `设备 ${equipmentIndex.value.get(marker.equipId)?.name ?? marker.equipId}`
  }
  if (marker.pointId != null) {
    return `点位 ${pointIndex.value.get(marker.pointId)?.name ?? marker.pointId}`
  }
  return '未关联'
})

const canvasHint = computed(() => {
  if (mode.value !== 'edit') {
    return '点击区域或标记查看详情'
  }
  if (tool.value === 'polygon') {
    return '依次点击绘制区域顶点，完成后点“完成区域”'
  }
  if (tool.value === 'equip') {
    return '在平面图上点击放置设备标记'
  }
  if (tool.value === 'sensor') {
    return '在平面图上点击放置传感器标记'
  }
  return '点击区域或标记查看详情；拖动标记调整位置'
})

onMounted(() => {
  void init()
})

onBeforeUnmount(() => {
  unsubscribe()
  revokeImage()
})

watch(
  () => auth.activeProjectId,
  () => {
    void init()
  },
)

async function init(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  notice.value = null
  unsubscribe()
  revokeImage()
  graphic.value = null
  selectedId.value = null
  draftPoints.value = []
  tool.value = 'select'
  if (graphicId.value === '') {
    errorMessage.value = '缺少画面 ID'
    loading.value = false
    return
  }
  try {
    const detail = await graphicApi.get(graphicId.value)
    graphic.value = detail
    mode.value = canWrite.value && detail.publishedVersion === 0 ? 'edit' : 'view'
    loadModel()
    await Promise.all([loadEquipments(), loadPoints(), loadSpaces()])
    await refreshImage()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function loadModel(): void {
  const detail = graphic.value
  if (detail == null) {
    model.value = emptyFloorPlan()
    return
  }
  const raw =
    mode.value === 'edit'
      ? detail.draftContent
      : detail.publishedVersion > 0
        ? detail.publishedContent
        : detail.draftContent
  model.value = readFloorPlan(raw as Record<string, unknown> | null)
  dirty.value = false
  selectedId.value = null
  draftPoints.value = []
  subscribe()
}

async function loadEquipments(): Promise<void> {
  try {
    const page = await assetApi.listEquipments({ size: 500 })
    equipments.value = page.items
    if (placeEquipId.value === '' && page.items[0] != null) {
      placeEquipId.value = page.items[0].id
    }
  } catch {
    equipments.value = []
  }
}

async function loadPoints(): Promise<void> {
  try {
    const page = await assetApi.listPoints({ size: 500 })
    points.value = page.items
    if (placePointId.value === '' && page.items[0] != null) {
      placePointId.value = page.items[0].id
    }
  } catch {
    points.value = []
  }
}

async function loadSpaces(): Promise<void> {
  try {
    spaces.value = flattenSpaces(await assetApi.spaceTree())
  } catch {
    spaces.value = []
  }
}

function flattenSpaces(nodes: SpaceNode[]): { id: string; name: string; type: string }[] {
  const result: { id: string; name: string; type: string }[] = []
  const walk = (list: SpaceNode[]): void => {
    for (const node of list) {
      result.push({ id: node.id, name: node.name, type: node.type })
      if (node.children != null) {
        walk(node.children)
      }
    }
  }
  walk(nodes)
  return result
}

function switchMode(next: Mode): void {
  if (next === mode.value) {
    return
  }
  if (next === 'edit' && !canWrite.value) {
    return
  }
  if (
    mode.value === 'edit' &&
    dirty.value &&
    !window.confirm('切换预览会丢弃未保存的修改，是否继续？')
  ) {
    return
  }
  mode.value = next
  tool.value = 'select'
  loadModel()
  void refreshImage()
}

async function refreshImage(): Promise<void> {
  revokeImage()
  const fileId = model.value.imageFileId
  if (fileId == null) {
    return
  }
  try {
    imageUrl.value = await fileObjectUrl(fileId)
  } catch {
    imageUrl.value = null
  }
}

function revokeImage(): void {
  if (imageUrl.value != null) {
    URL.revokeObjectURL(imageUrl.value)
    imageUrl.value = null
  }
}

function subscribe(): void {
  unsubscribe()
  const pointIds = collectFloorPlanPointIds(model.value)
  viewId = `floor-plan-${graphicId.value}`
  if (pointIds.length > 0) {
    realtime.subscribeView(viewId, pointIds)
  }
}

function unsubscribe(): void {
  if (viewId != null) {
    realtime.unsubscribeView(viewId)
    viewId = null
  }
}

async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file == null) {
    return
  }
  uploading.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const size = await imageSize(file)
    const uploaded = await graphicApi.uploadFile(file)
    model.value.imageFileId = uploaded.fileId
    if (size.width > 0 && size.height > 0) {
      model.value.width = size.width
      model.value.height = size.height
    }
    dirty.value = true
    await refreshImage()
    notice.value = '平面图已上传，保存草稿后生效'
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    uploading.value = false
  }
}

function imageSize(file: File): Promise<{ width: number; height: number }> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file)
    const image = new Image()
    image.onload = () => {
      URL.revokeObjectURL(url)
      resolve({ width: image.naturalWidth, height: image.naturalHeight })
    }
    image.onerror = () => {
      URL.revokeObjectURL(url)
      resolve({ width: 0, height: 0 })
    }
    image.src = url
  })
}

function onCanvasClick(x: number, y: number): void {
  if (mode.value !== 'edit') {
    selectedId.value = null
    return
  }
  if (tool.value === 'polygon') {
    draftPoints.value.push({ x, y })
    return
  }
  if (tool.value === 'equip') {
    placeEquipment(x, y)
    return
  }
  if (tool.value === 'sensor') {
    placeSensor(x, y)
    return
  }
  selectedId.value = null
}

function placeEquipment(x: number, y: number): void {
  const equipment = equipmentIndex.value.get(placeEquipId.value)
  if (equipment == null) {
    errorMessage.value = '请先选择设备'
    return
  }
  const position = clampMarker(model.value, x - MARKER_SIZE / 2, y - MARKER_SIZE / 2)
  const marker = {
    id: nextPlanId(model.value, 'equip'),
    kind: 'EQUIP' as const,
    x: position.x,
    y: position.y,
    label: equipment.name,
    equipId: equipment.id,
    pointId: null,
  }
  model.value.markers.push(marker)
  selectedId.value = marker.id
  dirty.value = true
}

function placeSensor(x: number, y: number): void {
  const point = pointIndex.value.get(placePointId.value)
  if (point == null) {
    errorMessage.value = '请先选择点位'
    return
  }
  const position = clampMarker(model.value, x - MARKER_SIZE / 2, y - MARKER_SIZE / 2)
  const marker = {
    id: nextPlanId(model.value, 'sensor'),
    kind: 'SENSOR' as const,
    x: position.x,
    y: position.y,
    label: point.name,
    equipId: point.equipId ?? null,
    pointId: point.id,
  }
  model.value.markers.push(marker)
  selectedId.value = marker.id
  dirty.value = true
  subscribe()
}

function startPolygon(): void {
  tool.value = 'polygon'
  draftPoints.value = []
  selectedId.value = null
}

function finishPolygon(): void {
  if (draftPoints.value.length < 3) {
    return
  }
  const polygon: PlanPolygon = {
    id: nextPlanId(model.value, 'zone'),
    name: `区域 ${model.value.polygons.length + 1}`,
    points: draftPoints.value.map((point) => ({ x: point.x, y: point.y })),
    pointId: null,
    min: DEFAULT_HEAT_MIN,
    max: DEFAULT_HEAT_MAX,
    spaceId: null,
  }
  model.value.polygons.push(polygon)
  selectedId.value = polygon.id
  draftPoints.value = []
  tool.value = 'select'
  dirty.value = true
}

function cancelPolygon(): void {
  draftPoints.value = []
  tool.value = 'select'
}

function startPlace(kind: 'equip' | 'sensor'): void {
  if (kind === 'equip' && equipments.value.length === 0) {
    errorMessage.value = '项目中暂无设备'
    return
  }
  if (kind === 'sensor' && points.value.length === 0) {
    errorMessage.value = '项目中暂无点位'
    return
  }
  tool.value = kind
  selectedId.value = null
}

function onSelect(id: string | null): void {
  selectedId.value = id
}

function onMoveMarker(id: string, x: number, y: number): void {
  const marker = model.value.markers.find((item) => item.id === id)
  if (marker == null) {
    return
  }
  const position = clampMarker(model.value, x, y)
  marker.x = position.x
  marker.y = position.y
  dirty.value = true
}

function onPolygonName(event: Event): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.name = inputValue(event)
    dirty.value = true
  }
}

function onPolygonPoint(event: Event): void {
  if (selectedPolygon.value != null) {
    const pointId = selectValue(event)
    selectedPolygon.value.pointId = pointId === '' ? null : pointId
    dirty.value = true
    subscribe()
  }
}

function onPolygonMin(event: Event): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.min = numberValue(event, selectedPolygon.value.min)
    dirty.value = true
  }
}

function onPolygonMax(event: Event): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.max = numberValue(event, selectedPolygon.value.max)
    dirty.value = true
  }
}

function onPolygonSpace(event: Event): void {
  if (selectedPolygon.value != null) {
    const spaceId = selectValue(event)
    selectedPolygon.value.spaceId = spaceId === '' ? null : spaceId
    dirty.value = true
  }
}

function onMarkerLabel(event: Event): void {
  if (selectedMarker.value != null) {
    selectedMarker.value.label = inputValue(event)
    dirty.value = true
  }
}

function onMarkerPoint(event: Event): void {
  if (selectedMarker.value != null) {
    const pointId = selectValue(event)
    selectedMarker.value.pointId = pointId === '' ? null : pointId
    dirty.value = true
    subscribe()
  }
}

function onWidth(event: Event): void {
  const value = numberValue(event, model.value.width)
  if (value > 0) {
    model.value.width = value
    dirty.value = true
  }
}

function onHeight(event: Event): void {
  const value = numberValue(event, model.value.height)
  if (value > 0) {
    model.value.height = value
    dirty.value = true
  }
}

function removeSelected(): void {
  const id = selectedId.value
  if (id == null) {
    return
  }
  model.value.polygons = model.value.polygons.filter((polygon) => polygon.id !== id)
  model.value.markers = model.value.markers.filter((marker) => marker.id !== id)
  selectedId.value = null
  dirty.value = true
  subscribe()
}

function zoneValue(polygon: PlanPolygon): string {
  if (polygon.pointId == null) {
    return '未绑定'
  }
  return valueText(polygon.pointId)
}

function valueText(pointId: string | null): string {
  if (pointId == null) {
    return '—'
  }
  const live = realtime.values[pointId]
  if (live == null || live.value == null || realtime.isCommunicationLost || live.quality !== 0) {
    return '—'
  }
  const point = pointIndex.value.get(pointId)
  const text = formatNumber(live.value, point?.precision ?? 1)
  return point?.unit == null ? text : `${text} ${point.unit}`
}

function zoneSwatch(polygon: PlanPolygon): string {
  if (polygon.pointId == null) {
    return '#cbd5e1'
  }
  const live = realtime.values[polygon.pointId]
  if (live == null || realtime.isCommunicationLost || live.quality !== 0) {
    return '#cbd5e1'
  }
  return heatColor(live.value, polygon.min, polygon.max) ?? '#cbd5e1'
}

async function save(silent = false): Promise<boolean> {
  const detail = graphic.value
  if (detail == null || saving.value) {
    return false
  }
  saving.value = true
  errorMessage.value = null
  try {
    const saved = await graphicApi.update(detail.id, {
      name: detail.name,
      kind: 'FLOOR_PLAN',
      equipType: null,
      draftContent: writeFloorPlan(model.value) as unknown as Record<string, unknown>,
      version: detail.version,
    })
    graphic.value = saved
    dirty.value = false
    if (!silent) {
      notice.value = '草稿已保存'
    }
    return true
  } catch (error) {
    errorMessage.value = toMessage(error)
    return false
  } finally {
    saving.value = false
  }
}

async function publish(): Promise<void> {
  if (publishing.value) {
    return
  }
  if (!(await save(true))) {
    return
  }
  publishing.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const published = await graphicApi.publish(graphicId.value)
    graphic.value = published
    notice.value = `已发布 v${published.publishedVersion}`
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    publishing.value = false
  }
}

function inputValue(event: Event): string {
  return (event.target as HTMLInputElement).value
}

function selectValue(event: Event): string {
  return (event.target as HTMLSelectElement).value
}

function numberValue(event: Event, fallback: number): number {
  const value = Number(inputValue(event))
  return Number.isFinite(value) ? value : fallback
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.floor-plan {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.back {
  color: var(--bms-text-secondary);
  font-size: 13px;
  text-decoration: none;
}

.back:hover {
  color: #2563eb;
}

.badge {
  padding: 1px 6px;
  border-radius: 3px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
}

.dirty {
  padding: 1px 6px;
  border-radius: 3px;
  background: #fef3c7;
  color: #b45309;
  font-size: 12px;
}

.spacer {
  flex: 1;
}

.mode-switch {
  display: inline-flex;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  overflow: hidden;
}

.mode-switch button {
  height: 24px;
  padding: 0 10px;
  border: none;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.mode-switch button.active {
  background: #2563eb;
  color: #ffffff;
}

.comm-lost,
.page-error,
.page-notice {
  margin: 0;
  padding: 8px 12px;
  border-radius: 4px;
  font-size: 13px;
}

.comm-lost {
  border: 1px solid #d1d5db;
  background: #f3f4f6;
  color: var(--bms-text-secondary);
}

.page-error {
  border: 1px solid #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.page-notice {
  border: 1px solid #bbf7d0;
  background: #f0fdf4;
  color: #15803d;
}

.placeholder {
  margin: 0;
  padding: 32px 12px;
  border: 1px dashed var(--bms-border);
  border-radius: 6px;
  color: var(--bms-text-secondary);
  font-size: 13px;
  text-align: center;
}

.plan-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.tool-button {
  height: 26px;
  padding: 0 10px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
}

.tool-button:hover:not(:disabled) {
  border-color: #93c5fd;
  color: #1d4ed8;
}

.tool-button:disabled {
  color: var(--bms-text-secondary);
  cursor: not-allowed;
}

.tool-button.active {
  border-color: #2563eb;
  background: #eff6ff;
  color: #1d4ed8;
}

.tool-button.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #ffffff;
}

.file-button {
  position: relative;
  display: inline-flex;
  align-items: center;
  overflow: hidden;
}

.file-button input {
  position: absolute;
  inset: 0;
  opacity: 0;
  cursor: pointer;
}

.divider {
  width: 1px;
  height: 16px;
  margin: 0 4px;
  background: var(--bms-border);
}

.picker-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 10px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.plan-body {
  display: flex;
  gap: 10px;
  min-height: 520px;
}

.plan-stage {
  flex: 1;
  min-width: 0;
  height: calc(100vh - 240px);
  min-height: 460px;
}

.plan-side {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 280px;
  flex: none;
  overflow: auto;
}

.panel {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.panel-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field > span {
  width: 62px;
  flex: none;
}

.field input,
.field select {
  flex: 1;
  min-width: 0;
  height: 24px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.range-row {
  display: flex;
  gap: 8px;
}

.range-row .field > span {
  width: 32px;
}

.danger {
  align-self: flex-start;
  height: 24px;
  padding: 0 8px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 12px;
  cursor: pointer;
}

.legend-bar {
  height: 10px;
  border-radius: 3px;
  background: linear-gradient(
    to right,
    rgb(37, 99, 235),
    rgb(34, 197, 94),
    rgb(250, 204, 21),
    rgb(239, 68, 68)
  );
}

.legend-labels {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: var(--bms-text-secondary);
}

.zone-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.zone-list li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 6px;
  border-radius: 4px;
  font-size: 12px;
  cursor: pointer;
}

.zone-list li:hover,
.zone-list li.selected {
  background: var(--bms-bg-muted);
}

.swatch {
  width: 12px;
  height: 12px;
  flex: none;
  border-radius: 2px;
  border: 1px solid rgba(15, 23, 42, 0.12);
}

.zone-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.zone-value {
  color: var(--bms-text-secondary);
  font-variant-numeric: tabular-nums;
}

.empty {
  color: var(--bms-text-secondary);
  cursor: default;
}

.hint {
  margin: 0;
  color: var(--bms-text-secondary);
  font-size: 11px;
  line-height: 1.6;
}

.link {
  color: #2563eb;
  font-size: 13px;
  text-decoration: none;
}
</style>
