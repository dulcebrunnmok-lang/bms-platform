<template>
  <section class="monitor-home">
    <header class="page-head">
      <h2 class="page-title">实时监控</h2>
      <ConnectionStatus />
    </header>
    <p v-if="realtime.isCommunicationLost" class="comm-lost" role="status">
      通讯中断：实时值已暂停更新，恢复连接后自动刷新。
    </p>
    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>

    <div class="monitor-grid">
      <aside class="panel space-panel">
        <h3 class="panel-title">空间</h3>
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
      </aside>

      <section class="panel equip-panel">
        <h3 class="panel-title">设备</h3>
        <ul v-if="equipments.length > 0" class="equip-list">
          <li v-for="equipment in equipments" :key="equipment.id" class="equip-row">
            <button
              type="button"
              class="equip-item"
              :class="{ selected: equipment.id === selectedEquipId }"
              @click="selectEquipment(equipment.id)"
            >
              <span class="equip-name">{{ equipment.name }}</span>
              <span class="equip-meta">{{ equipment.equipType }}</span>
            </button>
            <button
              type="button"
              class="equip-graphic"
              title="打开设备画面"
              @click="openEquipmentGraphic(equipment)"
            >
              画面
            </button>
          </li>
        </ul>
        <p v-else class="empty">该空间暂无设备</p>
      </section>

      <section class="panel point-panel">
        <div class="panel-head">
          <h3 class="panel-title">点位实时值</h3>
          <span class="panel-hint">{{ points.length }} 个点位</span>
        </div>
        <div class="table-scroll">
          <table class="point-table">
            <thead>
              <tr>
                <th>点位</th>
                <th>编码</th>
                <th>实时值</th>
                <th>质量</th>
                <th>更新时间</th>
                <th>控制状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="point in points" :key="point.id">
                <td>{{ point.name }}</td>
                <td class="mono">{{ point.code }}</td>
                <td :class="{ 'value-lost': realtime.isCommunicationLost }">
                  {{ displayValue(point) }}
                </td>
                <td :class="{ 'value-lost': realtime.isCommunicationLost }">
                  {{ displayQuality(point) }}
                </td>
                <td class="mono">{{ displayTime(point) }}</td>
                <td>
                  <span
                    v-if="commandStatusFor(point) != null"
                    class="command-status"
                    :class="`command-${commandStatusFor(point)?.tone}`"
                    :title="commandStatusFor(point)?.hint ?? ''"
                  >
                    {{ commandStatusFor(point)?.label }}
                  </span>
                  <span v-else class="empty-inline">—</span>
                </td>
                <td>
                  <button
                    v-if="point.writable && point.enabled"
                    type="button"
                    class="control-button"
                    @click="openControl(point)"
                  >
                    控制
                  </button>
                  <span v-else class="empty-inline">只读</span>
                </td>
              </tr>
              <tr v-if="points.length === 0">
                <td colspan="7" class="empty">暂无点位</td>
              </tr>
            </tbody>
          </table>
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

function openControl(point: Point): void {
  selectedPoint.value = point
  controlDialogVisible.value = true
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载数据失败，请稍后重试'
}
</script>

<style scoped>
.monitor-home {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.comm-lost {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid #d1d5db;
  border-radius: 4px;
  background: #f3f4f6;
  color: var(--bms-text-secondary);
  font-size: 13px;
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

.monitor-grid {
  display: grid;
  grid-template-columns: 220px 240px minmax(0, 1fr);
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

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.panel-hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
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
  gap: 4px;
}

.equip-row {
  display: flex;
  align-items: center;
  gap: 4px;
}

.equip-graphic {
  flex: none;
  padding: 2px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 11px;
  cursor: pointer;
}

.equip-graphic:hover {
  border-color: #93c5fd;
  color: #1d4ed8;
}

.equip-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  width: 100%;
  padding: 6px 8px;
  border: 1px solid transparent;
  border-radius: 4px;
  background: none;
  text-align: left;
  cursor: pointer;
}

.equip-item:hover {
  background: var(--bms-bg-muted);
}

.equip-item.selected {
  border-color: #bfdbfe;
  background: #eff6ff;
}

.equip-name {
  font-size: 13px;
  color: var(--bms-text);
}

.equip-meta {
  font-size: 11px;
  color: var(--bms-text-secondary);
}

.table-scroll {
  overflow: auto;
  max-height: 66vh;
}

.point-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.point-table th,
.point-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--bms-border);
  text-align: left;
  white-space: nowrap;
}

.point-table th {
  position: sticky;
  top: 0;
  background: var(--bms-bg-muted);
  font-weight: 500;
  color: var(--bms-text-secondary);
}

.value-lost {
  color: var(--bms-text-secondary);
}

.mono {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
}

.command-status {
  padding: 1px 6px;
  border-radius: 3px;
  font-size: 12px;
}

.command-success {
  background: #ecfdf5;
  color: #047857;
}

.command-warning {
  background: #fffbeb;
  color: #92400e;
}

.command-danger {
  background: #fef2f2;
  color: #b91c1c;
}

.command-info {
  background: #eff6ff;
  color: #1d4ed8;
}

.control-button {
  padding: 2px 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  font-size: 12px;
  cursor: pointer;
}

.control-button:hover {
  border-color: #93c5fd;
  color: #1d4ed8;
}

.empty-inline {
  color: var(--bms-text-secondary);
}

.empty {
  padding: 12px 8px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-align: center;
}
</style>
