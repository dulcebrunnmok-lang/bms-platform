<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">实时监控</h2>
        <p class="page-subtitle">按空间与设备查看点位实时值、质量码与控制状态</p>
      </div>
      <div class="toolbar">
        <ConnectionStatus />
        <span class="hint">{{ lastPushText }}</span>
        <el-button :loading="loading" @click="loadTree">刷新</el-button>
      </div>
    </header>

    <el-alert
      v-if="realtime.isCommunicationLost"
      title="通讯中断：实时值已暂停更新，恢复连接后自动刷新。"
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

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">点位总数</div>
        <div class="stat-value">{{ points.length }}<span class="stat-unit">个</span></div>
        <p class="stat-note">{{ scopeText }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">质量正常</div>
        <div class="stat-value">{{ summary.good }}</div>
      </li>
      <li class="stat-card warn">
        <div class="stat-label">质量异常</div>
        <div class="stat-value">{{ summary.bad }}</div>
      </li>
      <li class="stat-card muted">
        <div class="stat-label">{{ realtime.isCommunicationLost ? '通讯中断' : '未收到数据' }}</div>
        <div class="stat-value">{{ summary.pending }}</div>
        <p class="stat-note">实时值由推送刷新，无需手动轮询</p>
      </li>
    </ul>

    <div class="monitor-grid">
      <aside class="panel space-panel">
        <header class="panel-head">
          <h3 class="panel-title">空间</h3>
          <span class="panel-hint">选中后加载设备</span>
        </header>
        <div class="panel-body scroll-body">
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
        </div>
      </aside>

      <section class="panel equip-panel">
        <header class="panel-head">
          <h3 class="panel-title">设备</h3>
          <span class="panel-hint">{{ equipments.length }} 台</span>
        </header>
        <div class="panel-body scroll-body">
          <ul v-if="equipments.length > 0" class="equip-list">
            <li
              v-for="equipment in equipments"
              :key="equipment.id"
              class="equip-item"
              :class="{ active: equipment.id === selectedEquipId }"
              @click="selectEquipment(equipment.id)"
            >
              <span class="equip-main">
                <span class="equip-name">{{ equipment.name }}</span>
                <span class="hint">{{ equipment.equipType }}</span>
              </span>
              <el-button link type="primary" size="small" @click.stop="openEquipmentGraphic(equipment)">
                画面
              </el-button>
            </li>
          </ul>
          <p v-else class="empty">该空间暂无设备</p>
        </div>
      </section>

      <section class="panel point-panel">
        <header class="panel-head">
          <h3 class="panel-title">点位实时值</h3>
          <div class="panel-toolbar">
            <el-input
              v-model.trim="keyword"
              class="point-search"
              size="small"
              placeholder="搜索点位名称或编码"
              clearable
            />
            <span class="filter-item">
              <span>仅看异常</span>
              <el-switch v-model="onlyAbnormal" size="small" />
            </span>
          </div>
        </header>
        <div class="panel-body" v-loading="loading">
          <p v-if="loadedHint != null" class="hint loaded-hint">{{ loadedHint }}</p>
          <el-table
            size="small"
            border
            :data="visiblePoints"
            :empty-text="emptyText"
            max-height="560"
          >
            <el-table-column prop="name" label="点位" min-width="140" />
            <el-table-column label="编码" width="150">
              <template #default="{ row }">
                <span class="mono">{{ row.code }}</span>
              </template>
            </el-table-column>
            <el-table-column label="实时值" width="140">
              <template #default="{ row }">
                <span :class="valueClass(row)">{{ displayValue(row) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="质量" min-width="120">
              <template #default="{ row }">
                <el-tag size="small" :type="qualityTone(row)">{{ displayQuality(row) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="更新时间" width="110">
              <template #default="{ row }">
                <span class="mono">{{ displayTime(row) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="控制状态" width="120">
              <template #default="{ row }">
                <el-tag
                  v-if="commandStatusFor(row) != null"
                  size="small"
                  :type="commandTone(row)"
                  :title="commandStatusFor(row)?.hint ?? ''"
                >
                  {{ commandStatusFor(row)?.label }}
                </el-tag>
                <span v-else class="hint">—</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-if="row.writable && row.enabled"
                  link
                  type="primary"
                  @click="openControl(row)"
                >
                  控制
                </el-button>
                <span v-else class="hint">只读</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>
    </div>

    <ControlConfirmDialog v-model="controlDialogVisible" :point="controlPoint" />
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'

import { assetApi, type Equipment, type Point, type SpaceNode } from '@/api/assets'
import { graphicApi } from '@/api/graphics'
import { ApiError } from '@/api/http'
import ConnectionStatus from '@/components/ConnectionStatus.vue'
import SpaceTreeNode from '@/components/SpaceTreeNode.vue'
import { describeStatus } from '@/modules/control/commandStatus'
import ControlConfirmDialog from '@/modules/control/components/ControlConfirmDialog.vue'
import type { ControlPointInfo } from '@/modules/control/types'
import { decodeQuality } from '@/modules/monitor/quality'
import { useAuthStore } from '@/stores/auth'
import { useControlStore } from '@/stores/control'
import { useRealtimeStore } from '@/stores/realtime'

const auth = useAuthStore()
const realtime = useRealtimeStore()
const control = useControlStore()
const router = useRouter()

const tree = ref<SpaceNode[]>([])
const equipments = ref<Equipment[]>([])
const points = ref<Point[]>([])
const pointsTotal = ref(0)
const loading = ref(false)
const keyword = ref('')
const onlyAbnormal = ref(false)
const selectedSpaceId = ref<string | null>(null)
const selectedEquipId = ref<string | null>(null)
const errorMessage = ref<string | null>(null)
const controlDialogVisible = ref(false)
const selectedPoint = ref<Point | null>(null)
const protocolByFieldDevice = ref<Record<string, string>>({})
const templateGraphicByType = ref<Record<string, string>>({})

let viewId: string | null = null
let protocolsLoaded = false

const selectedEquipment = computed(
  () => equipments.value.find((equipment) => equipment.id === selectedEquipId.value) ?? null,
)

const selectedSpaceName = computed(
  () => findSpace(tree.value, selectedSpaceId.value)?.name ?? null,
)

/** 当前查看范围，用于统计卡说明，避免用户误以为统计的是全站数据。 */
const scopeText = computed(() => {
  if (selectedEquipment.value != null) {
    return `设备：${selectedEquipment.value.name}`
  }
  return selectedSpaceName.value == null ? '未选择空间' : `空间：${selectedSpaceName.value}`
})

/** 三态统计：正常 / 质量异常 / 未收到数据（通讯中断时全部归为未收到）。 */
const summary = computed(() => {
  let good = 0
  let bad = 0
  for (const point of points.value) {
    const state = pointState(point)
    if (state === 'good') {
      good += 1
    } else if (state === 'bad') {
      bad += 1
    }
  }
  return { good, bad, pending: points.value.length - good - bad }
})

const visiblePoints = computed(() => {
  const text = keyword.value.toLowerCase()
  return points.value.filter((point) => {
    if (onlyAbnormal.value && pointState(point) === 'good') {
      return false
    }
    if (text === '') {
      return true
    }
    return point.name.toLowerCase().includes(text) || point.code.toLowerCase().includes(text)
  })
})

const emptyText = computed(() => {
  if (points.value.length === 0) {
    return '暂无点位'
  }
  return keyword.value !== '' || onlyAbnormal.value ? '没有匹配的点位' : '暂无点位'
})

const loadedHint = computed(() => {
  if (selectedEquipment.value != null || pointsTotal.value <= points.value.length) {
    return null
  }
  return `当前空间共 ${pointsTotal.value} 个点位，仅加载前 ${points.value.length} 个；请选择设备或搜索以缩小范围`
})

const lastPushText = computed(() => {
  if (realtime.lastMessageAt === 0) {
    return '尚未收到实时推送'
  }
  return `最近推送 ${new Date(realtime.lastMessageAt).toLocaleTimeString('zh-CN', { hour12: false })}`
})

/** 控制对话框使用的点位信息；协议加载完成后自动补全。 */
const controlPoint = computed<ControlPointInfo | null>(() => {
  const point = selectedPoint.value
  if (point == null) {
    return null
  }
  const live = realtime.values[point.id]?.value ?? null
  return {
    id: point.id,
    name: point.name,
    unit: point.unit ?? null,
    valueType: point.valueType,
    protocol: point.fieldDeviceId == null ? null : (protocolByFieldDevice.value[point.fieldDeviceId] ?? null),
    currentValue: live,
  }
})

onMounted(() => {
  control.ensurePushListener()
  void loadTree()
})

onBeforeUnmount(() => {
  clearSubscription()
})

watch(
  () => auth.activeProjectId,
  async () => {
    clearSubscription()
    tree.value = []
    equipments.value = []
    points.value = []
    pointsTotal.value = 0
    keyword.value = ''
    onlyAbnormal.value = false
    selectedSpaceId.value = null
    selectedEquipId.value = null
    controlDialogVisible.value = false
    selectedPoint.value = null
    protocolByFieldDevice.value = {}
    templateGraphicByType.value = {}
    protocolsLoaded = false
    await loadTree()
  },
)

function findSpace(nodes: SpaceNode[], id: string | null): SpaceNode | null {
  if (id == null) {
    return null
  }
  for (const node of nodes) {
    if (node.id === id) {
      return node
    }
    const found = findSpace(node.children ?? [], id)
    if (found != null) {
      return found
    }
  }
  return null
}

async function loadTree(): Promise<void> {
  errorMessage.value = null
  loading.value = true
  try {
    tree.value = await assetApi.spaceTree()
    if (findSpace(tree.value, selectedSpaceId.value) == null) {
      selectedSpaceId.value = tree.value[0]?.id ?? null
    }
    await loadEquipments()
    await loadPoints()
    void loadProtocols()
    void loadTemplateGraphics()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

/**
 * 预加载点位协议（点位 → 通信设备 → 通道）：仅用于 Modbus 无优先级提示与“释放平台控制”按钮。
 * 失败时保持协议未知，不影响控制本身。
 */
async function loadProtocols(): Promise<void> {
  if (protocolsLoaded) {
    return
  }
  protocolsLoaded = true
  try {
    const gateways = await assetApi.listGateways()
    const channelLists = await Promise.all(gateways.map((gateway) => assetApi.listChannels(gateway.id)))
    const protocolByChannel: Record<string, string> = {}
    for (const channels of channelLists) {
      for (const channel of channels) {
        protocolByChannel[channel.id] = channel.protocol
      }
    }
    const devices = await assetApi.listFieldDevices()
    const map: Record<string, string> = {}
    for (const device of devices) {
      const protocol = protocolByChannel[device.channelId]
      if (protocol != null) {
        map[device.id] = protocol
      }
    }
    protocolByFieldDevice.value = map
  } catch {
    protocolByFieldDevice.value = {}
  }
}

async function loadEquipments(): Promise<void> {  if (selectedSpaceId.value == null) {
    equipments.value = []
    return
  }
  const page = await assetApi.listEquipments({ spaceId: selectedSpaceId.value })
  equipments.value = page.items
  if (!equipments.value.some((equipment) => equipment.id === selectedEquipId.value)) {
    selectedEquipId.value = null
  }
}

async function loadPoints(): Promise<void> {
  if (selectedSpaceId.value == null) {
    points.value = []
    pointsTotal.value = 0
    subscribePoints()
    return
  }
  const equipment = selectedEquipment.value
  // 契约中的点位列表没有 equipId 过滤，按空间 + 设备类型收窄后在客户端按 equipId 过滤
  const page = await assetApi.listPoints({
    spaceId: selectedSpaceId.value,
    equipType: equipment?.equipType,
    size: 200,
  })
  pointsTotal.value = page.total ?? page.items.length
  points.value =
    equipment == null
      ? page.items
      : page.items.filter((point) => point.equipId === equipment.id)
  subscribePoints()
}

function subscribePoints(): void {
  clearSubscription()
  if (points.value.length === 0) {
    return
  }
  viewId = `monitor:${selectedSpaceId.value ?? 'all'}:${selectedEquipId.value ?? 'all'}`
  realtime.subscribeView(
    viewId,
    points.value.slice(0, 2000).map((point) => point.id),
  )
}

function clearSubscription(): void {
  if (viewId != null) {
    realtime.unsubscribeView(viewId)
    viewId = null
  }
}

/** 设备类型 → 模板画面 ID（同类设备共用一张模板画面）。 */
async function loadTemplateGraphics(): Promise<void> {
  try {
    const page = await graphicApi.list({ kind: 'EQUIP_TEMPLATE', size: 200 })
    const map: Record<string, string> = {}
    for (const item of page.items) {
      if (item.equipType != null && map[item.equipType] == null) {
        map[item.equipType] = item.id
      }
    }
    templateGraphicByType.value = map
  } catch {
    templateGraphicByType.value = {}
  }
}

/** 打开设备画面：缺少模板画面时先导入内置模板（有写权限）。 */
async function openEquipmentGraphic(equipment: Equipment): Promise<void> {
  errorMessage.value = null
  let graphicId = templateGraphicByType.value[equipment.equipType]
  if (graphicId == null && auth.hasPermission('gfx:graphic:write')) {
    try {
      await graphicApi.initBuiltinTemplates()
      await loadTemplateGraphics()
      graphicId = templateGraphicByType.value[equipment.equipType]
    } catch (error) {
      errorMessage.value = toMessage(error)
      return
    }
  }
  if (graphicId == null) {
    errorMessage.value = `尚未导入「${equipment.equipType}」的模板画面`
    return
  }
  await router.push({
    name: 'graphic-runtime',
    params: { id: graphicId },
    query: { equipId: equipment.id },
  })
}

async function selectSpace(id: string): Promise<void> {
  if (id === selectedSpaceId.value) {
    return
  }
  selectedSpaceId.value = id
  selectedEquipId.value = null
  errorMessage.value = null
  try {
    await loadEquipments()
    await loadPoints()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function selectEquipment(id: string): Promise<void> {
  selectedEquipId.value = selectedEquipId.value === id ? null : id
  errorMessage.value = null
  try {
    await loadPoints()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

/** 点位实时状态：正常 / 质量异常 / 未收到数据（含通讯中断）。 */
function pointState(point: Point): 'good' | 'bad' | 'pending' {
  if (realtime.isCommunicationLost) {
    return 'pending'
  }
  const value = realtime.values[point.id]
  if (value == null) {
    return 'pending'
  }
  return decodeQuality(value.quality).good ? 'good' : 'bad'
}

function valueClass(point: Point): string {
  const state = pointState(point)
  if (state === 'good') {
    return ''
  }
  return state === 'bad' ? 'value-bad' : 'value-lost'
}

function displayValue(point: Point): string {
  if (realtime.isCommunicationLost) {
    return '通讯中断'
  }
  const value = realtime.values[point.id]
  if (value == null || value.value == null) {
    return '—'
  }
  const enumText = point.enumMap?.[String(value.value)]
  if (typeof enumText === 'string') {
    return enumText
  }
  const precision = typeof point.precision === 'number' ? point.precision : 2
  const text = value.value.toFixed(precision)
  return point.unit == null || point.unit === '' ? text : `${text} ${point.unit}`
}

function displayQuality(point: Point): string {
  if (realtime.isCommunicationLost) {
    return '通讯中断'
  }
  const value = realtime.values[point.id]
  if (value == null) {
    return '—'
  }
  return decodeQuality(value.quality).label
}

/** 质量标签色调：正常为绿色，异常为橙色，无数据或通讯中断为灰色。 */
function qualityTone(point: Point): 'success' | 'warning' | 'info' {
  const state = pointState(point)
  if (state === 'good') {
    return 'success'
  }
  return state === 'bad' ? 'warning' : 'info'
}

function displayTime(point: Point): string {
  if (realtime.isCommunicationLost) {
    return '—'
  }
  const value = realtime.values[point.id]
  if (value == null) {
    return '—'
  }
  return new Date(value.ts).toLocaleTimeString('zh-CN', { hour12: false })
}

function commandStatusFor(point: Point) {
  const command = control.latestForPoint(point.id)
  return command == null ? null : describeStatus(command.status)
}

/** 指令状态标签色调；无状态下退回 info，避免模板中取到 undefined。 */
function commandTone(point: Point): 'info' | 'success' | 'warning' | 'danger' {
  const status = commandStatusFor(point)
  return status == null ? 'info' : status.tone
}

function openControl(point: Point): void {
  selectedPoint.value = point
  controlDialogVisible.value = true
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载数据失败，请稍后重试'
}
</script>

<style scoped>
.monitor-grid {
  display: grid;
  grid-template-columns: 240px 260px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.space-panel,
.equip-panel {
  min-height: 480px;
}

.scroll-body {
  max-height: 560px;
  overflow: auto;
}

.space-tree,
.equip-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.equip-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.equip-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: var(--bms-radius-sm);
  cursor: pointer;
}

.equip-item:hover {
  background: var(--bms-bg-muted);
}

.equip-item.active {
  background: var(--bms-primary-soft);
}

.equip-main {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.equip-name {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.value-lost {
  color: var(--bms-text-secondary);
}

.value-bad {
  color: var(--bms-warning);
  font-weight: 500;
}

.point-search {
  width: 220px;
}

.loaded-hint {
  margin: 0 0 10px;
}

.stat-card.warn .stat-value {
  color: var(--bms-warning);
}

.stat-card.muted .stat-value {
  color: var(--bms-text-secondary);
}

@media (max-width: 1200px) {
  .monitor-grid {
    grid-template-columns: 240px minmax(0, 1fr);
  }

  .point-panel {
    grid-column: 1 / -1;
  }
}

@media (max-width: 900px) {
  .monitor-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .point-panel {
    grid-column: auto;
  }

  .scroll-body {
    max-height: 320px;
  }
}
</style>
