<template>
  <section class="page">
    <header class="page-head">
      <div class="head-main">
        <RouterLink class="back" :to="{ name: 'graphics' }">← 返回</RouterLink>
        <div class="head-text">
          <h2 class="page-title">{{ graphic?.name ?? '组态运行态' }}</h2>
          <p class="page-subtitle">
            实时值已绑定 {{ pointCount }} 个点位 · {{ bound.length }} 个图元 · 渲染 {{ fps }} FPS
          </p>
        </div>
        <el-tag v-if="publishedVersion > 0" size="small" type="success">
          v{{ publishedVersion }}
        </el-tag>
        <el-tag v-else size="small" type="info">未发布</el-tag>
        <span v-if="updatedText !== ''" class="hint">更新于 {{ updatedText }}</span>
        <span v-if="isFullscreen" class="hint">按 Esc 退出全屏</span>
      </div>
      <div class="toolbar">
        <el-select
          v-if="isTemplate && equipments.length > 0"
          :model-value="selectedEquipId ?? ''"
          filterable
          placeholder="选择设备"
          style="width: 240px"
          @change="onEquipSelect"
        >
          <el-option
            v-for="equipment in equipments"
            :key="equipment.id"
            :label="`${equipment.name} · ${equipment.code}`"
            :value="equipment.id"
          />
        </el-select>
        <ConnectionStatus />
        <el-button :loading="refreshing" @click="refresh">刷新</el-button>
        <el-button @click="toggleFullscreen">
          {{ isFullscreen ? '退出全屏' : '全屏' }}
        </el-button>
        <el-button
          v-if="
            auth.hasPermission('gfx:graphic:write') &&
            graphic != null &&
            graphic.kind !== 'FLOOR_PLAN'
          "
          type="primary"
          @click="router.push({ name: 'graphic-editor', params: { id: graphicId } })"
        >
          编辑画面
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="realtime.isCommunicationLost"
      title="通讯中断"
      description="画面保留断线前的最后值并置灰，恢复连接后自动刷新。"
      type="warning"
      :closable="false"
      show-icon
    />
    <el-alert
      v-if="displayError != null"
      :title="displayError"
      type="error"
      :closable="false"
      show-icon
    />

    <div
      ref="canvasHost"
      v-loading="loading"
      element-loading-text="画面加载中…"
      class="canvas-panel"
    >
      <GraphicCanvas
        v-if="content != null && bound.length > 0"
        :content="content"
        :bound="bound"
        :states="states"
        :symbols="symbols"
        @element-click="onElementClick"
      />
      <el-empty
        v-else-if="!loading && displayError == null"
        :description="
          isTemplate
            ? '该设备在模板画面中没有可渲染的绑定图元'
            : '画面没有图元，请到组态编辑器中添加'
        "
        :image-size="72"
      >
        <el-button
          v-if="auth.hasPermission('gfx:graphic:write') && graphic?.kind !== 'FLOOR_PLAN'"
          type="primary"
          @click="router.push({ name: 'graphic-editor', params: { id: graphicId } })"
        >
          去编辑器
        </el-button>
      </el-empty>
      <p v-else-if="!loading" class="canvas-fallback">画面暂不可用，请检查上方提示</p>
    </div>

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

const refreshing = ref(false)

const isFullscreen = ref(false)

const canvasHost = ref<HTMLElement | null>(null)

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

const updatedText = computed(() => {
  const value = graphic.value?.updatedAt
  if (value == null || value === '') {
    return ''
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', { hour12: false })
})

const displayError = computed(() => detailError.value ?? controlError.value ?? errorMessage.value)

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
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  stopFrameMeter()
  document.removeEventListener('fullscreenchange', onFullscreenChange)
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
  // 楼层平面图有自己的编辑/预览页，运行态直接跳转，避免渲染成空白画布。
  if (graphic.value.kind === 'FLOOR_PLAN') {
    await router.replace({ name: 'graphic-floor-plan', params: { id: graphicId.value } })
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

async function refresh(): Promise<void> {
  refreshing.value = true
  try {
    await init()
  } finally {
    refreshing.value = false
  }
}

async function onEquipSelect(id: string): Promise<void> {
  if (id === '' || id === selectedEquipId.value) {
    return
  }
  selectedEquipId.value = id
  detailError.value = null
  await router.replace({ query: { ...route.query, equipId: id } })
  await load(graphicId.value, id)
}

function onFullscreenChange(): void {
  isFullscreen.value = document.fullscreenElement === canvasHost.value
}

async function toggleFullscreen(): Promise<void> {
  try {
    if (document.fullscreenElement != null) {
      await document.exitFullscreen()
      return
    }
    await canvasHost.value?.requestFullscreen()
  } catch {
    controlError.value = '浏览器拒绝进入全屏，请检查权限或手动按 F11'
  }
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
.head-main {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.head-text {
  min-width: 0;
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

.canvas-panel {
  height: calc(100vh - 250px);
  min-height: 400px;
}

.canvas-panel:fullscreen {
  height: 100vh;
  padding: 16px;
  background: var(--bms-bg);
}

.canvas-fallback {
  display: grid;
  place-items: center;
  height: 100%;
  min-height: 400px;
  margin: 0;
  border: 1px dashed var(--bms-border);
  border-radius: var(--bms-radius);
  background: var(--bms-bg);
  color: var(--bms-text-muted);
  font-size: 13px;
}
</style>
