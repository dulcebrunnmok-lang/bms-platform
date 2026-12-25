<template>
  <section class="graphic-runtime">
    <header class="page-head">
      <RouterLink class="back" :to="{ name: 'graphics' }">← 返回</RouterLink>
      <h2 class="page-title">{{ graphic?.name ?? '组态运行态' }}</h2>
      <span v-if="publishedVersion > 0" class="version">v{{ publishedVersion }}</span>
      <label v-if="isTemplate && equipments.length > 0" class="equip-picker">
        <span>设备</span>
        <select :value="selectedEquipId ?? ''" @change="onEquipChange">
          <option v-for="equipment in equipments" :key="equipment.id" :value="equipment.id">
            {{ equipment.name }}（{{ equipment.code }}）
          </option>
        </select>
      </label>
      <span class="hint">绑定 {{ pointCount }} 个点位 · {{ fps }} FPS</span>
      <ConnectionStatus />
    </header>

    <p v-if="realtime.isCommunicationLost" class="comm-lost" role="status">
      通讯中断：画面保留断线前的最后值并置灰，恢复连接后自动刷新。
    </p>
    <p v-if="displayError != null" class="page-error" role="alert">{{ displayError }}</p>

    <div v-if="content != null && bound.length > 0" class="canvas-panel">
      <GraphicCanvas
        :content="content"
        :bound="bound"
        :states="states"
        :symbols="symbols"
        @element-click="onElementClick"
      />
    </div>
    <p v-else-if="loading" class="placeholder">画面加载中…</p>
    <p v-else-if="displayError == null" class="placeholder">画面没有图元</p>

    <ControlConfirmDialog v-model="controlDialogVisible" :point="controlPoint" />
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { assetApi, type Equipment, type Point } from '@/api/assets'
import { graphicApi, type Graphic } from '@/api/graphics'
import { ApiError } from '@/api/http'
import ConnectionStatus from '@/components/ConnectionStatus.vue'
import GraphicCanvas from '@/graphic-engine/GraphicCanvas.vue'
import { actionPointId, elementAction, type BoundElement } from '@/graphic-engine/resolve'
import { useGraphicRuntime } from '@/graphic-engine/useGraphicRuntime'
import ControlConfirmDialog from '@/modules/control/components/ControlConfirmDialog.vue'
import type { ControlPointInfo } from '@/modules/control/types'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const realtime = useRealtimeStore()

const graphic = ref<Graphic | null>(null)

const equipments = ref<Equipment[]>([])

const selectedEquipId = ref<string | null>(null)

const detailError = ref<string | null>(null)

const controlError = ref<string | null>(null)

const controlDialogVisible = ref(false)

const selectedPoint = ref<Point | null>(null)

const fps = ref(0)

const {
  content,
  bound,
  states,
  symbols,
  loading,
  errorMessage,
  pointCount,
  publishedVersion,
  load,
  clear,
} = useGraphicRuntime()

const graphicId = computed(() => String(route.params.id ?? ''))

const isTemplate = computed(() => graphic.value?.kind === 'EQUIP_TEMPLATE')

const displayError = computed(
  () => detailError.value ?? controlError.value ?? errorMessage.value,
)

/** 控制组件需要点位名称、单位与当前值；点击时按 pointId 拉取元数据。 */
const controlPoint = computed<ControlPointInfo | null>(() => {
  const point = selectedPoint.value
  if (point == null) {
    return null
  }
  return {
    id: point.id,
    name: point.name,
    unit: point.unit ?? null,
    valueType: point.valueType,
    protocol: null,
    currentValue: realtime.values[point.id]?.value ?? null,
  }
})

let frameHandle: number | null = null

let frameCount = 0

let frameWindowStart = 0

onMounted(() => {
  void init()
  startFrameMeter()
})

onBeforeUnmount(() => {
  stopFrameMeter()
  clear()
})

watch(
  () => route.params.id,
  () => {
    void init()
  },
)

watch(
  () => auth.activeProjectId,
  () => {
    void init()
  },
)

async function init(): Promise<void> {
  detailError.value = null
  controlError.value = null
  controlDialogVisible.value = false
  selectedPoint.value = null
  graphic.value = null
  equipments.value = []
  selectedEquipId.value = null
  clear()
  if (graphicId.value === '') {
    detailError.value = '缺少画面 ID'
    return
  }
  try {
    graphic.value = await graphicApi.get(graphicId.value)
  } catch (error) {
    detailError.value = toMessage(error)
    return
  }
  if (graphic.value.kind === 'EQUIP_TEMPLATE') {
    await loadEquipments()
    if (selectedEquipId.value == null) {
      detailError.value =
        equipments.value.length === 0
          ? `项目中暂无「${graphic.value.equipType ?? '该类型'}」设备，无法渲染模板画面`
          : '未选择设备'
      return
    }
    await load(graphicId.value, selectedEquipId.value)
    return
  }
  await load(graphicId.value)
}

async function loadEquipments(): Promise<void> {
  try {
    const page = await assetApi.listEquipments({
      equipType: graphic.value?.equipType ?? undefined,
      size: 200,
    })
    equipments.value = page.items
    const fromQuery = typeof route.query.equipId === 'string' ? route.query.equipId : null
    const matched = page.items.some((equipment) => equipment.id === fromQuery)
    selectedEquipId.value = matched ? fromQuery : (page.items[0]?.id ?? null)
    if (selectedEquipId.value != null && selectedEquipId.value !== fromQuery) {
      await router.replace({ query: { ...route.query, equipId: selectedEquipId.value } })
    }
  } catch (error) {
    equipments.value = []
    selectedEquipId.value = null
    detailError.value = toMessage(error)
  }
}

async function onEquipChange(event: Event): Promise<void> {
  const id = (event.target as HTMLSelectElement).value
  if (id === '' || id === selectedEquipId.value) {
    return
  }
  selectedEquipId.value = id
  detailError.value = null
  await router.replace({ query: { ...route.query, equipId: id } })
  await load(graphicId.value, id)
}

async function onElementClick(item: BoundElement): Promise<void> {
  const action = elementAction(item.element)
  if (action == null) {
    return
  }
  controlError.value = null
  if (action.type === 'NAVIGATE') {
    if (action.graphicId == null) {
      return
    }
    await router.push({
      name: 'graphic-runtime',
      params: { id: action.graphicId },
      query: action.equipId == null ? {} : { equipId: action.equipId },
    })
    return
  }
  const pointId = actionPointId(item)
  if (pointId == null) {
    controlError.value = '该图元没有绑定点位，无法发起控制'
    return
  }
  try {
    const point = await assetApi.getPoint(pointId)
    if (!point.writable || !point.enabled) {
      controlError.value = `点位「${point.name}」不可控制（只读或已停用）`
      return
    }
    selectedPoint.value = point
    controlDialogVisible.value = true
  } catch (error) {
    controlError.value = toMessage(error)
  }
}

function startFrameMeter(): void {
  if (typeof requestAnimationFrame !== 'function') {
    return
  }
  const tick = (timestamp: number): void => {
    frameCount += 1
    if (frameWindowStart === 0) {
      frameWindowStart = timestamp
    }
    const elapsed = timestamp - frameWindowStart
    if (elapsed >= 1000) {
      fps.value = Math.round((frameCount * 1000) / elapsed)
      frameCount = 0
      frameWindowStart = timestamp
    }
    frameHandle = requestAnimationFrame(tick)
  }
  frameHandle = requestAnimationFrame(tick)
}

function stopFrameMeter(): void {
  if (frameHandle != null && typeof cancelAnimationFrame === 'function') {
    cancelAnimationFrame(frameHandle)
  }
  frameHandle = null
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载画面失败，请稍后重试'
}
</script>

<style scoped>
.graphic-runtime {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 12px;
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

.version {
  padding: 1px 6px;
  border-radius: 3px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
}

.equip-picker {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.equip-picker select {
  height: 26px;
  max-width: 260px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 13px;
}

.hint {
  margin-left: auto;
  font-size: 12px;
  color: var(--bms-text-secondary);
  font-variant-numeric: tabular-nums;
}

.comm-lost,
.page-error {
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

.canvas-panel {
  height: calc(100vh - 220px);
  min-height: 360px;
}

.placeholder {
  margin: 0;
  padding: 32px 12px;
  border: 1px dashed var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 13px;
  text-align: center;
}
</style>
