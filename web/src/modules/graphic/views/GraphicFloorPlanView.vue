<template>
  <section class="page">
    <header class="page-head">
      <div class="head-main">
        <RouterLink class="back" :to="{ name: 'graphics' }">← 返回</RouterLink>
        <div class="head-text">
          <h2 class="page-title">{{ graphic?.name ?? '楼层平面图' }}</h2>
          <p class="page-subtitle">维护区域热力着色、设备与传感器标记，发布后供运行态查看</p>
        </div>
        <el-tag v-if="publishedVersion > 0" size="small" type="success">
          已发布 v{{ publishedVersion }}
        </el-tag>
        <el-tag v-else size="small" type="info">未发布</el-tag>
        <el-tag v-if="dirty && mode === 'edit'" size="small" type="warning">未保存</el-tag>
        <el-tag v-else-if="publishedVersion > 0 && draftChanged" size="small" type="primary">
          草稿待发布
        </el-tag>
        <div class="head-meta">
          <span class="hint">区域 {{ model.polygons.length }}</span>
          <span class="hint">标记 {{ model.markers.length }}</span>
          <span class="hint">热力绑定 {{ boundZoneCount }}</span>
          <span class="hint">画布 {{ model.width }} × {{ model.height }}</span>
        </div>
      </div>
      <div class="toolbar">
        <div v-if="canWrite" class="mode-switch">
          <el-button
            size="small"
            :type="mode === 'view' ? 'primary' : 'default'"
            @click="switchMode('view')"
          >
            预览
          </el-button>
          <el-button
            size="small"
            :type="mode === 'edit' ? 'primary' : 'default'"
            @click="switchMode('edit')"
          >
            编辑
          </el-button>
        </div>
        <ConnectionStatus />
      </div>
    </header>

    <el-alert
      v-if="realtime.isCommunicationLost"
      title="通讯中断"
      description="热力着色暂停更新，恢复连接后自动刷新。"
      type="warning"
      :closable="false"
      show-icon
    />
    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert v-if="notice != null" :title="notice" type="success" :closable="false" show-icon />

    <div
      v-if="loading"
      v-loading="true"
      element-loading-text="平面图加载中…"
      class="panel plan-loading"
    />

    <template v-else>
      <div class="panel">
        <div class="plan-toolbar">
          <template v-if="mode === 'edit'">
            <label class="file-button">
              {{ uploading ? '上传中…' : '上传平面图' }}
              <input type="file" accept="image/*" :disabled="uploading" @change="onFileChange" />
            </label>
            <span class="divider" />
            <el-button
              size="small"
              :type="tool === 'select' ? 'primary' : 'default'"
              @click="tool = 'select'"
            >
              选择
            </el-button>
            <el-button
              size="small"
              :type="tool === 'polygon' ? 'primary' : 'default'"
              @click="startPolygon"
            >
              绘制区域
            </el-button>
            <el-button
              size="small"
              :type="tool === 'equip' ? 'primary' : 'default'"
              @click="startPlace('equip')"
            >
              放置设备
            </el-button>
            <el-button
              size="small"
              :type="tool === 'sensor' ? 'primary' : 'default'"
              @click="startPlace('sensor')"
            >
              放置传感器
            </el-button>
            <template v-if="tool === 'polygon'">
              <el-button size="small" :disabled="draftPoints.length < 3" @click="finishPolygon">
                完成区域（{{ draftPoints.length }} 点）
              </el-button>
              <el-button size="small" @click="cancelPolygon">取消</el-button>
            </template>
            <span v-if="model.imageFileId == null" class="hint">
              尚未上传底图，可直接绘制区域或先上传平面图
            </span>
            <span class="divider" />
            <el-button size="small" :loading="saving" @click="save()">
              {{ saving ? '保存中…' : '保存草稿' }}
            </el-button>
            <el-button size="small" type="primary" :loading="publishing" @click="publish()">
              {{ publishing ? '发布中…' : '发布' }}
            </el-button>
          </template>
          <template v-else>
            <span class="hint">只读预览：热力层随实时值更新</span>
            <span class="spacer" />
            <RouterLink
              v-if="publishedVersion > 0"
              class="text-link"
              :to="{ name: 'graphic-runtime', params: { id: graphicId } }"
            >
              通用运行态
            </RouterLink>
          </template>
        </div>
      </div>

      <div v-if="mode === 'edit' && tool === 'equip'" class="panel">
        <div class="panel-body filter-bar">
          <span class="filter-item">设备</span>
          <el-select v-model="placeEquipId" placeholder="选择设备" style="width: 260px">
            <el-option
              v-for="equipment in equipments"
              :key="equipment.id"
              :label="`${equipment.name}（${equipment.equipType}）`"
              :value="equipment.id"
            />
          </el-select>
          <span class="hint">选择设备后点击平面图放置标记</span>
        </div>
      </div>

      <div v-if="mode === 'edit' && tool === 'sensor'" class="panel">
        <div class="panel-body filter-bar">
          <span class="filter-item">点位</span>
          <el-select v-model="placePointId" placeholder="选择点位" style="width: 260px">
            <el-option
              v-for="point in points"
              :key="point.id"
              :label="`${point.code} · ${point.name}`"
              :value="point.id"
            />
          </el-select>
          <span class="hint">选择点位后点击平面图放置传感器标记</span>
        </div>
      </div>

      <div class="plan-body">
        <aside class="plan-side">
          <section v-if="mode === 'edit' && selectedPolygon != null" class="panel">
            <div class="panel-head">
              <h3 class="panel-title">区域属性</h3>
            </div>
            <div class="panel-body prop-form">
              <div class="prop-row">
                <span>名称</span>
                <el-input
                  :model-value="selectedPolygon.name"
                  maxlength="64"
                  placeholder="区域名称"
                  @update:model-value="onPolygonName"
                />
              </div>
              <div class="prop-row">
                <span>温度点位</span>
                <el-select
                  :model-value="selectedPolygon.pointId ?? ''"
                  filterable
                  clearable
                  placeholder="不绑定"
                  @update:model-value="onPolygonPoint"
                >
                  <el-option label="不绑定" value="" />
                  <el-option
                    v-for="point in points"
                    :key="point.id"
                    :label="`${point.code} · ${point.name}`"
                    :value="point.id"
                  />
                </el-select>
              </div>
              <div class="prop-pair">
                <div class="prop-row">
                  <span>下限</span>
                  <el-input-number
                    :model-value="selectedPolygon.min"
                    :controls="false"
                    :step="0.5"
                    @update:model-value="onPolygonMin"
                  />
                </div>
                <div class="prop-row">
                  <span>上限</span>
                  <el-input-number
                    :model-value="selectedPolygon.max"
                    :controls="false"
                    :step="0.5"
                    @update:model-value="onPolygonMax"
                  />
                </div>
              </div>
              <div class="prop-row">
                <span>所属空间</span>
                <el-select
                  :model-value="selectedPolygon.spaceId ?? ''"
                  filterable
                  clearable
                  placeholder="不关联"
                  @update:model-value="onPolygonSpace"
                >
                  <el-option label="不关联" value="" />
                  <el-option
                    v-for="space in spaces"
                    :key="space.id"
                    :label="space.name"
                    :value="space.id"
                  />
                </el-select>
              </div>
              <p class="hint">当前值：{{ selectedPolygonValue }}</p>
              <el-button type="danger" plain size="small" @click="removeSelected">
                删除区域
              </el-button>
            </div>
          </section>

          <section v-else-if="mode === 'edit' && selectedMarker != null" class="panel">
            <div class="panel-head">
              <h3 class="panel-title">标记属性</h3>
            </div>
            <div class="panel-body prop-form">
              <div class="prop-row">
                <span>名称</span>
                <el-input
                  :model-value="selectedMarker.label"
                  maxlength="64"
                  placeholder="标记名称"
                  @update:model-value="onMarkerLabel"
                />
              </div>
              <div class="prop-row">
                <span>监测点位</span>
                <el-select
                  :model-value="selectedMarker.pointId ?? ''"
                  filterable
                  clearable
                  placeholder="不绑定"
                  @update:model-value="onMarkerPoint"
                >
                  <el-option label="不绑定" value="" />
                  <el-option
                    v-for="point in points"
                    :key="point.id"
                    :label="`${point.code} · ${point.name}`"
                    :value="point.id"
                  />
                </el-select>
              </div>
              <p class="hint">来源：{{ markerSource }}</p>
              <p class="hint">当前值：{{ selectedMarkerValue }}</p>
              <el-button type="danger" plain size="small" @click="removeSelected">
                删除标记
              </el-button>
            </div>
          </section>

          <section v-else-if="mode === 'edit'" class="panel">
            <div class="panel-head">
              <h3 class="panel-title">画布</h3>
            </div>
            <div class="panel-body prop-form">
              <p class="hint">上传平面图后按图片尺寸调整画布，也可以手动设置。</p>
              <div class="prop-pair">
                <div class="prop-row">
                  <span>宽</span>
                  <el-input-number
                    :model-value="model.width"
                    :controls="false"
                    :min="200"
                    :step="10"
                    @update:model-value="onWidth"
                  />
                </div>
                <div class="prop-row">
                  <span>高</span>
                  <el-input-number
                    :model-value="model.height"
                    :controls="false"
                    :min="200"
                    :step="10"
                    @update:model-value="onHeight"
                  />
                </div>
              </div>
              <p class="hint">
                共 {{ model.polygons.length }} 个区域、{{ model.markers.length }} 个标记。
              </p>
            </div>
          </section>

          <section class="panel">
            <div class="panel-head">
              <h3 class="panel-title">热力着色</h3>
            </div>
            <div class="panel-body prop-form">
              <div class="legend-bar" />
              <div class="legend-labels">
                <span>{{ legendMin }} °C</span>
                <span>{{ legendMax }} °C</span>
              </div>
              <p class="hint">区域绑定温度点位后按色标范围着色；灰色表示无数据或通讯中断。</p>
            </div>
          </section>

          <section class="panel">
            <div class="panel-head">
              <h3 class="panel-title">区域温度</h3>
              <span class="hint">{{ model.polygons.length }} 个区域</span>
            </div>
            <div class="panel-body">
              <ul v-if="model.polygons.length > 0" class="zone-list">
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
              </ul>
              <el-empty v-else description="暂无区域" :image-size="56" />
            </div>
          </section>
        </aside>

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
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, RouterLink, useRoute } from 'vue-router'
import { ElMessageBox } from 'element-plus'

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

/** 已保存但未发布的草稿，页头需要提示发布后才在运行态生效。 */
const draftChanged = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

let viewId: string | null = null

const canWrite = computed(() => auth.hasPermission('gfx:graphic:write'))

const publishedVersion = computed(() => graphic.value?.publishedVersion ?? 0)

const boundZoneCount = computed(
  () => model.value.polygons.filter((polygon) => polygon.pointId != null).length,
)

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
  window.addEventListener('beforeunload', onBeforeUnload)
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
  unsubscribe()
  revokeImage()
})

onBeforeRouteLeave(async () => {
  if (!(dirty.value && mode.value === 'edit')) {
    return true
  }
  try {
    await ElMessageBox.confirm('平面图还有未保存的修改，离开后本次修改将丢失。', '离开平面图', {
      type: 'warning',
      confirmButtonText: '放弃修改并离开',
      cancelButtonText: '继续编辑',
    })
    return true
  } catch {
    return false
  }
})

function onBeforeUnload(event: BeforeUnloadEvent): void {
  if (!(dirty.value && mode.value === 'edit')) {
    return
  }
  event.preventDefault()
  event.returnValue = ''
}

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
  draftChanged.value = false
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

async function switchMode(next: Mode): Promise<void> {
  if (next === mode.value) {
    return
  }
  if (next === 'edit' && !canWrite.value) {
    return
  }
  if (mode.value === 'edit' && dirty.value) {
    try {
      await ElMessageBox.confirm('切换预览会丢弃未保存的修改，是否继续？', '切换预览', {
        type: 'warning',
        confirmButtonText: '丢弃并切换',
        cancelButtonText: '继续编辑',
      })
    } catch {
      return
    }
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

function onPolygonName(value: string): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.name = value
    dirty.value = true
  }
}

function onPolygonPoint(value: string): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.pointId = value === '' ? null : value
    dirty.value = true
    subscribe()
  }
}

function onPolygonMin(value: number | null | undefined): void {
  if (selectedPolygon.value != null && typeof value === 'number' && Number.isFinite(value)) {
    selectedPolygon.value.min = value
    dirty.value = true
  }
}

function onPolygonMax(value: number | null | undefined): void {
  if (selectedPolygon.value != null && typeof value === 'number' && Number.isFinite(value)) {
    selectedPolygon.value.max = value
    dirty.value = true
  }
}

function onPolygonSpace(value: string): void {
  if (selectedPolygon.value != null) {
    selectedPolygon.value.spaceId = value === '' ? null : value
    dirty.value = true
  }
}

function onMarkerLabel(value: string): void {
  if (selectedMarker.value != null) {
    selectedMarker.value.label = value
    dirty.value = true
  }
}

function onMarkerPoint(value: string): void {
  if (selectedMarker.value != null) {
    selectedMarker.value.pointId = value === '' ? null : value
    dirty.value = true
    subscribe()
  }
}

function onWidth(value: number | null | undefined): void {
  if (typeof value === 'number' && Number.isFinite(value) && value > 0) {
    model.value.width = value
    dirty.value = true
  }
}

function onHeight(value: number | null | undefined): void {
  if (typeof value === 'number' && Number.isFinite(value) && value > 0) {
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
    draftChanged.value = true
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
  try {
    await ElMessageBox.confirm(
      `发布后运行态立即使用当前草稿（v${publishedVersion.value + 1}），确认发布？`,
      '发布平面图',
      { type: 'info', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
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
    draftChanged.value = false
    notice.value = `已发布 v${published.publishedVersion}`
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    publishing.value = false
  }
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.head-main {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.head-text {
  min-width: 0;
}

.head-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.back {
  flex: none;
  padding: 4px 10px;
  border: 1px solid var(--bms-border);
  border-radius: 999px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-decoration: none;
}

.back:hover {
  border-color: var(--bms-border-strong);
  color: var(--bms-primary);
}

.mode-switch {
  display: inline-flex;
}

.plan-loading {
  height: 320px;
}

.plan-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 12px 16px;
}

.file-button {
  position: relative;
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 11px;
  border: 1px solid var(--bms-border);
  border-radius: var(--el-border-radius-base);
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
  overflow: hidden;
}

.file-button:hover {
  border-color: var(--bms-primary);
  color: var(--bms-primary);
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

.text-link {
  color: var(--bms-primary);
  font-size: 13px;
}

.text-link:hover {
  color: var(--bms-primary-hover);
}

.plan-body {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.plan-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  width: 300px;
  flex: none;
}

.plan-stage {
  flex: 1;
  min-width: 0;
  height: calc(100vh - 300px);
  min-height: 460px;
}

.prop-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  align-items: stretch;
}

.prop-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.prop-row > span {
  width: 64px;
  flex: none;
}

.prop-pair {
  display: flex;
  gap: 8px;
}

.prop-pair .prop-row > span {
  width: 32px;
}

.prop-form :deep(.el-input),
.prop-form :deep(.el-select),
.prop-form :deep(.el-input-number) {
  flex: 1;
  min-width: 0;
  width: 100%;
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
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.zone-list li {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: var(--bms-radius-sm);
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
</style>
