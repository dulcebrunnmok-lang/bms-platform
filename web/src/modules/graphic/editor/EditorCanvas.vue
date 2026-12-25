<template>
  <div
    ref="host"
    class="editor-canvas"
    :class="{ panning: gesture?.mode === 'pan' }"
    @wheel.prevent="onWheel"
    @pointerdown="onBackgroundDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
    @dragover.prevent
    @drop="onDrop"
  >
    <svg class="canvas-svg" :width="size.width" :height="size.height">
      <defs>
        <pattern id="editor-grid" width="20" height="20" patternUnits="userSpaceOnUse">
          <path d="M 20 0 L 0 0 0 20" fill="none" stroke="#eef2f7" stroke-width="1" />
        </pattern>
      </defs>
      <g :transform="transform">
        <rect
          class="canvas-background"
          :x="0"
          :y="0"
          :width="content.width"
          :height="content.height"
          :fill="background"
        />
        <rect
          v-if="grid"
          class="canvas-grid"
          :x="0"
          :y="0"
          :width="content.width"
          :height="content.height"
          fill="url(#editor-grid)"
        />
        <g
          v-for="item in content.elements"
          :key="item.id"
          class="element-host"
          @pointerdown.stop="onElementDown($event, item)"
        >
          <ElementRenderer
            :element="item"
            :state="EMPTY_ELEMENT_STATE"
            :symbol="symbolOf(item)"
          />
        </g>

        <rect
          v-for="box in selectionBoxes"
          :key="`sel-${box.id}`"
          class="selection-box"
          :x="box.x"
          :y="box.y"
          :width="box.width"
          :height="box.height"
          :stroke-width="1 / viewport.scale"
        />
      </g>

      <g class="handles">
        <rect
          v-for="handle in handles"
          :key="handle.name"
          class="resize-handle"
          :x="handle.x - 4"
          :y="handle.y - 4"
          width="8"
          height="8"
          @pointerdown.stop="onHandleDown($event, handle.name)"
        />
      </g>
    </svg>

    <div class="canvas-toolbar">
      <label class="grid-toggle">
        <input v-model="grid" type="checkbox" />
        <span>网格</span>
      </label>
      <button type="button" class="tool" title="放大" @click="zoomIn">＋</button>
      <button type="button" class="tool" title="缩小" @click="zoomOut">－</button>
      <button type="button" class="tool" title="适应窗口" @click="fit">重置</button>
      <span class="zoom-label">{{ zoomLabel }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'

import ElementRenderer from '@/graphic-engine/ElementRenderer.vue'
import { EMPTY_ELEMENT_STATE } from '@/graphic-engine/state'
import type { PreparedSymbol } from '@/graphic-engine/symbols'
import type { GraphicContent, GraphicElement } from '@/graphic-engine/types'
import {
  DEFAULT_VIEWPORT,
  fitViewport,
  panViewport,
  viewportTransform,
  wheelZoomFactor,
  zoomAt,
  type Viewport,
} from '@/graphic-engine/viewport'

import { elementBox, snapDelta, type ElementBox } from './editor'

type HandleName = 'nw' | 'ne' | 'sw' | 'se'

type Gesture =
  | {
      mode: 'pan'
      startClientX: number
      startClientY: number
      lastClientX: number
      lastClientY: number
      distance: number
    }
  | {
      mode: 'move'
      startX: number
      startY: number
      appliedX: number
      appliedY: number
      moved: boolean
    }
  | { mode: 'resize'; id: string; handle: HandleName; startBox: ElementBox; moved: boolean }
  | null

const CORNERS: HandleName[] = ['nw', 'ne', 'sw', 'se']

const props = defineProps<{
  content: GraphicContent
  symbols: Record<string, PreparedSymbol>
  selectedIds: string[]
  grid: boolean
}>()

const emit = defineEmits<{
  (event: 'element-down', id: string, additive: boolean): void
  (event: 'background-click'): void
  (event: 'gesture-start'): void
  (event: 'translate', dx: number, dy: number): void
  (event: 'resize', id: string, box: ElementBox): void
  (event: 'gesture-end'): void
  (event: 'drop', kind: 'symbol' | 'shape', code: string, x: number, y: number): void
  (event: 'update:grid', value: boolean): void
}>()

const host = ref<HTMLDivElement | null>(null)

const size = reactive({ width: 0, height: 0 })

const viewport = ref<Viewport>({ ...DEFAULT_VIEWPORT })

const gesture = ref<Gesture>(null)

const grid = computed({
  get: () => props.grid,
  set: (value: boolean) => emit('update:grid', value),
})

let observer: ResizeObserver | null = null

let userAdjusted = false

const transform = computed(() => viewportTransform(viewport.value))

const zoomLabel = computed(() => `${Math.round(viewport.value.scale * 100)}%`)

const background = computed(() => {
  const color = props.content.background?.color
  return typeof color === 'string' && color.trim() !== '' ? color : '#ffffff'
})

const selectionBoxes = computed(() =>
  props.content.elements
    .filter((element) => props.selectedIds.includes(element.id))
    .map((element) => ({ id: element.id, ...elementBox(element) })),
)

const handles = computed(() => {
  if (props.selectedIds.length !== 1) {
    return []
  }
  const element = props.content.elements.find((item) => item.id === props.selectedIds[0])
  if (element == null || element.type === 'LINE') {
    return []
  }
  const box = elementBox(element)
  const { scale, offsetX, offsetY } = viewport.value
  return CORNERS.map((name) => ({
    name,
    x: offsetX + (name.includes('w') ? box.x : box.x + box.width) * scale,
    y: offsetY + (name.includes('n') ? box.y : box.y + box.height) * scale,
  }))
})

onMounted(() => {
  measure()
  if (typeof ResizeObserver !== 'undefined' && host.value != null) {
    observer = new ResizeObserver(() => measure())
    observer.observe(host.value)
  }
})

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
})

watch(
  () => [props.content.width, props.content.height],
  () => {
    userAdjusted = false
    fit()
  },
)

function measure(): void {
  const element = host.value
  if (element == null) {
    return
  }
  const rect = element.getBoundingClientRect()
  size.width = Math.max(0, Math.round(rect.width))
  size.height = Math.max(0, Math.round(rect.height))
  if (!userAdjusted) {
    fit()
  }
}

function fit(): void {
  if (size.width <= 0 || size.height <= 0) {
    return
  }
  viewport.value = fitViewport(props.content.width, props.content.height, size.width, size.height)
}

function zoomIn(): void {
  zoomBy(1.25)
}

function zoomOut(): void {
  zoomBy(0.8)
}

function zoomBy(factor: number): void {
  userAdjusted = true
  viewport.value = zoomAt(
    viewport.value,
    viewport.value.scale * factor,
    size.width / 2,
    size.height / 2,
  )
}

function onWheel(event: WheelEvent): void {
  const element = host.value
  if (element == null) {
    return
  }
  const rect = element.getBoundingClientRect()
  userAdjusted = true
  viewport.value = zoomAt(
    viewport.value,
    viewport.value.scale * wheelZoomFactor(event.deltaY),
    event.clientX - rect.left,
    event.clientY - rect.top,
  )
}

function onBackgroundDown(event: PointerEvent): void {
  if (event.button !== 0) {
    return
  }
  gesture.value = {
    mode: 'pan',
    startClientX: event.clientX,
    startClientY: event.clientY,
    lastClientX: event.clientX,
    lastClientY: event.clientY,
    distance: 0,
  }
  host.value?.setPointerCapture?.(event.pointerId)
}

function onElementDown(event: PointerEvent, element: GraphicElement): void {
  if (event.button !== 0) {
    return
  }
  emit('element-down', element.id, event.shiftKey)
  const point = contentPoint(event)
  gesture.value = {
    mode: 'move',
    startX: point.x,
    startY: point.y,
    appliedX: 0,
    appliedY: 0,
    moved: false,
  }
  host.value?.setPointerCapture?.(event.pointerId)
}

function onHandleDown(event: PointerEvent, handle: HandleName): void {
  const id = props.selectedIds[0]
  if (event.button !== 0 || id == null) {
    return
  }
  const element = props.content.elements.find((item) => item.id === id)
  if (element == null) {
    return
  }
  gesture.value = {
    mode: 'resize',
    id,
    handle,
    startBox: elementBox(element),
    moved: false,
  }
  host.value?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  const current = gesture.value
  if (current == null) {
    return
  }
  if (current.mode === 'pan') {
    const dx = event.clientX - current.lastClientX
    const dy = event.clientY - current.lastClientY
    current.lastClientX = event.clientX
    current.lastClientY = event.clientY
    current.distance += Math.abs(dx) + Math.abs(dy)
    if (dx !== 0 || dy !== 0) {
      userAdjusted = true
      viewport.value = panViewport(viewport.value, dx, dy)
    }
    return
  }
  if (current.mode === 'move') {
    const point = contentPoint(event)
    const totalX = point.x - current.startX
    const totalY = point.y - current.startY
    if (!current.moved) {
      if (Math.abs(totalX) * viewport.value.scale < 3 && Math.abs(totalY) * viewport.value.scale < 3) {
        return
      }
      current.moved = true
      emit('gesture-start')
    }
    const snappedX = snapDelta(totalX)
    const snappedY = snapDelta(totalY)
    emit('translate', snappedX - current.appliedX, snappedY - current.appliedY)
    current.appliedX = snappedX
    current.appliedY = snappedY
    return
  }
  const point = contentPoint(event)
  if (!current.moved) {
    current.moved = true
    emit('gesture-start')
  }
  emit('resize', current.id, resizeBox(current.startBox, current.handle, point))
}

function onPointerUp(): void {
  const current = gesture.value
  gesture.value = null
  if (current == null) {
    return
  }
  if (current.mode === 'pan') {
    if (current.distance <= 4) {
      emit('background-click')
    }
    return
  }
  if (current.moved) {
    emit('gesture-end')
  }
}

function onDrop(event: DragEvent): void {
  const data = event.dataTransfer
  if (data == null) {
    return
  }
  const symbolCode = data.getData('application/x-graphic-symbol')
  const shapeType = data.getData('application/x-graphic-shape')
  if (symbolCode === '' && shapeType === '') {
    return
  }
  const point = clientPoint(event.clientX, event.clientY)
  if (symbolCode !== '') {
    emit('drop', 'symbol', symbolCode, point.x, point.y)
    return
  }
  emit('drop', 'shape', shapeType, point.x, point.y)
}

function contentPoint(event: PointerEvent): { x: number; y: number } {
  return clientPoint(event.clientX, event.clientY)
}

function clientPoint(clientX: number, clientY: number): { x: number; y: number } {
  const element = host.value
  if (element == null) {
    return { x: 0, y: 0 }
  }
  const rect = element.getBoundingClientRect()
  return {
    x: (clientX - rect.left - viewport.value.offsetX) / viewport.value.scale,
    y: (clientY - rect.top - viewport.value.offsetY) / viewport.value.scale,
  }
}

function resizeBox(box: ElementBox, handle: HandleName, point: { x: number; y: number }): ElementBox {
  const right = box.x + box.width
  const bottom = box.y + box.height
  const next: ElementBox = { ...box }
  if (handle.includes('w')) {
    next.x = point.x
    next.width = right - point.x
  } else {
    next.width = point.x - box.x
  }
  if (handle.includes('n')) {
    next.y = point.y
    next.height = bottom - point.y
  } else {
    next.height = point.y - box.y
  }
  return next
}

function symbolOf(element: GraphicElement): PreparedSymbol | null {
  const code = element.symbolCode
  return code == null ? null : (props.symbols[code] ?? null)
}

defineExpose({ fit, zoomIn, zoomOut })
</script>

<style scoped>
.editor-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 360px;
  overflow: hidden;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: #f8fafc;
  cursor: default;
  touch-action: none;
  user-select: none;
}

.editor-canvas.panning {
  cursor: grabbing;
}

.canvas-svg {
  display: block;
}

.canvas-background,
.canvas-grid {
  pointer-events: none;
}

.selection-box {
  fill: none;
  stroke: #2563eb;
  stroke-dasharray: 4 3;
  pointer-events: none;
}

.resize-handle {
  fill: #ffffff;
  stroke: #2563eb;
  stroke-width: 1.5;
  cursor: nwse-resize;
}

.canvas-toolbar {
  position: absolute;
  top: 8px;
  right: 8px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.94);
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.grid-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: pointer;
}

.tool {
  padding: 2px 6px;
  border: none;
  border-radius: 3px;
  background: none;
  color: var(--bms-text-secondary);
  cursor: pointer;
  font-size: 12px;
}

.tool:hover {
  background: var(--bms-bg-muted);
  color: var(--bms-text);
}

.zoom-label {
  min-width: 38px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
</style>
