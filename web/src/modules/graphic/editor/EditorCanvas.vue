<template>
  <div
    ref="host"
    class="editor-canvas"
    :class="{ panning: gesture?.mode === 'pan' || spaceDown, 'space-ready': spaceDown }"
    @wheel.prevent="onWheel"
    @pointerdown="onBackgroundDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerCancel"
    @dragover.prevent
    @drop="onDrop"
  >
    <svg class="canvas-svg" :width="size.width" :height="size.height">
      <defs>
        <pattern :id="minorGridId" width="10" height="10" patternUnits="userSpaceOnUse">
          <path d="M 10 0 L 0 0 0 10" fill="none" stroke="#eef2f7" stroke-width="1" />
        </pattern>
        <pattern :id="majorGridId" width="100" height="100" patternUnits="userSpaceOnUse">
          <rect width="100" height="100" :fill="`url(#${minorGridId})`" />
          <path d="M 100 0 L 0 0 0 100" fill="none" stroke="#dbe4ef" stroke-width="1" />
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
          :fill="`url(#${majorGridId})`"
        />

        <g
          v-for="item in content.elements"
          :key="item.id"
          class="element-host"
          @pointerdown.stop="onElementDown($event, item)"
          @pointerenter="hoverId = item.id"
          @pointerleave="onElementLeave(item.id)"
          @dblclick.stop="onElementDoubleClick(item)"
        >
          <rect class="element-hit" v-bind="hitBox(item)" fill="transparent" />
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
          :stroke-width="1.2 / scale"
          :stroke-dasharray="`${4 / scale} ${3 / scale}`"
        />

        <rect
          v-if="hoverOutline != null"
          class="hover-box"
          :x="hoverOutline.x"
          :y="hoverOutline.y"
          :width="hoverOutline.width"
          :height="hoverOutline.height"
          :stroke-width="1 / scale"
          :stroke-dasharray="`${3 / scale} ${3 / scale}`"
        />

        <line
          v-for="(guide, index) in guides"
          :key="`guide-${index}`"
          class="guide-line"
          :x1="guide.axis === 'x' ? guide.position : guide.from"
          :y1="guide.axis === 'x' ? guide.from : guide.position"
          :x2="guide.axis === 'x' ? guide.position : guide.to"
          :y2="guide.axis === 'x' ? guide.to : guide.position"
          :stroke-width="1 / scale"
          :stroke-dasharray="`${6 / scale} ${4 / scale}`"
        />

        <rect
          v-if="marqueeBox != null"
          class="marquee"
          :x="marqueeBox.x"
          :y="marqueeBox.y"
          :width="marqueeBox.width"
          :height="marqueeBox.height"
          :stroke-width="1 / scale"
        />
      </g>

      <g class="handle-layer">
        <g v-for="handle in handles" :key="handle.name">
          <rect
            class="handle-hit"
            :x="handle.x - 8"
            :y="handle.y - 8"
            width="16"
            height="16"
            fill="transparent"
            :style="{ cursor: handle.cursor }"
            @pointerdown.stop="onHandleDown($event, handle.name)"
          />
          <rect
            class="handle"
            :x="handle.x - 4.5"
            :y="handle.y - 4.5"
            width="9"
            height="9"
            pointer-events="none"
          />
        </g>
      </g>
    </svg>

    <input
      v-if="textEdit != null"
      ref="textInput"
      v-model="textEdit.value"
      class="text-editor"
      :style="textEdit.style"
      @keydown.enter.prevent="commitText"
      @keydown.esc.prevent="cancelText"
      @blur="commitText"
    />

    <div class="canvas-toolbar" @pointerdown.stop>
      <button type="button" class="tool" :class="{ active: grid }" title="显示网格" @click="toggleGrid">
        <ToolIcon name="grid" :size="14" />
      </button>
      <span class="toolbar-divider" />
      <button type="button" class="tool" title="缩小" @click="zoomOut">
        <ToolIcon name="minus" :size="14" />
      </button>
      <span class="zoom-label">{{ zoomLabel }}</span>
      <button type="button" class="tool" title="放大" @click="zoomIn">
        <ToolIcon name="plus" :size="14" />
      </button>
      <button type="button" class="tool" title="适应窗口" @click="fit">适应</button>
    </div>

    <p class="canvas-hint">
      拖拽移动 · Shift 多选 · 空白处拖拽框选 · 空格/中键拖拽平移 · 滚轮缩放 · 双击文本改字
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'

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

import {
  GRID_STEP,
  boxedSelection,
  elementBox,
  elementsInBox,
  groupMembers,
  lineBoxByHandle,
  outlineBox,
  resizeBoxByHandle,
  snapBox,
  unionBoxes,
  type ElementBox,
  type HandleName,
  type LineHandle,
  type SnapGuide,
} from './editor'
import ToolIcon from './ToolIcon.vue'

type NameOfHandle = HandleName | LineHandle

interface Point {
  x: number
  y: number
}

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
      start: Point
      bbox: ElementBox
      targets: ElementBox[]
      applied: Point
      moved: boolean
    }
  | { mode: 'resize'; id: string; handle: NameOfHandle; startBox: ElementBox; moved: boolean }
  | { mode: 'marquee'; start: Point; current: Point; additive: boolean; moved: boolean }
  | null

interface HandleView {
  name: NameOfHandle
  x: number
  y: number
  cursor: string
}

const props = defineProps<{
  content: GraphicContent
  symbols: Record<string, PreparedSymbol>
  selectedIds: string[]
  grid: boolean
}>()

const emit = defineEmits<{
  (event: 'element-down', id: string, additive: boolean): void
  (event: 'background-click'): void
  (event: 'marquee', ids: string[], additive: boolean): void
  (event: 'gesture-start'): void
  (event: 'translate', dx: number, dy: number): void
  (event: 'resize', id: string, box: ElementBox): void
  (event: 'gesture-end'): void
  (event: 'drop', kind: 'symbol' | 'shape', code: string, x: number, y: number): void
  (event: 'update:grid', value: boolean): void
  (event: 'update-text', id: string, text: string): void
}>()

const host = ref<HTMLDivElement | null>(null)

const textInput = ref<HTMLInputElement | null>(null)

const size = reactive({ width: 0, height: 0 })

const viewport = ref<Viewport>({ ...DEFAULT_VIEWPORT })

const gesture = ref<Gesture>(null)

const guides = ref<SnapGuide[]>([])

const hoverId = ref<string | null>(null)

const spaceDown = ref(false)

const textEdit = ref<{ id: string; value: string; style: Record<string, string> } | null>(null)

const uid = Math.random().toString(36).slice(2, 8)

const minorGridId = `editor-grid-minor-${uid}`

const majorGridId = `editor-grid-major-${uid}`

let observer: ResizeObserver | null = null

let userAdjusted = false

const scale = computed(() => viewport.value.scale)

const transform = computed(() => viewportTransform(viewport.value))

const zoomLabel = computed(() => `${Math.round(viewport.value.scale * 100)}%`)

const background = computed(() => {
  const color = props.content.background?.color
  return typeof color === 'string' && color.trim() !== '' ? color : '#ffffff'
})

const selectedSet = computed(() => new Set(props.selectedIds))

const selectionBoxes = computed(() =>
  props.content.elements
    .filter((element) => selectedSet.value.has(element.id))
    .map((element) => ({ id: element.id, ...outlineBox(elementBox(element)) })),
)

const hoverOutline = computed(() => {
  const id = hoverId.value
  if (id == null || selectedSet.value.has(id)) {
    return null
  }
  const element = props.content.elements.find((item) => item.id === id)
  return element == null ? null : outlineBox(elementBox(element))
})

const marqueeBox = computed(() => {
  const current = gesture.value
  if (current == null || current.mode !== 'marquee' || !current.moved) {
    return null
  }
  return boxedSelection(current.start, current.current)
})

const handles = computed<HandleView[]>(() => {
  if (props.selectedIds.length !== 1) {
    return []
  }
  const element = props.content.elements.find((item) => item.id === props.selectedIds[0])
  if (element == null) {
    return []
  }
  const box = elementBox(element)
  if (element.type === 'LINE') {
    return [
      { name: 'start', ...toScreen(box.x, box.y), cursor: 'crosshair' },
      { name: 'end', ...toScreen(box.x + box.width, box.y + box.height), cursor: 'crosshair' },
    ]
  }
  const frame = outlineBox(box)
  const centerX = frame.x + frame.width / 2
  const centerY = frame.y + frame.height / 2
  return [
    { name: 'nw', ...toScreen(frame.x, frame.y), cursor: 'nwse-resize' },
    { name: 'n', ...toScreen(centerX, frame.y), cursor: 'ns-resize' },
    { name: 'ne', ...toScreen(frame.x + frame.width, frame.y), cursor: 'nesw-resize' },
    { name: 'e', ...toScreen(frame.x + frame.width, centerY), cursor: 'ew-resize' },
    { name: 'se', ...toScreen(frame.x + frame.width, frame.y + frame.height), cursor: 'nwse-resize' },
    { name: 's', ...toScreen(centerX, frame.y + frame.height), cursor: 'ns-resize' },
    { name: 'sw', ...toScreen(frame.x, frame.y + frame.height), cursor: 'nesw-resize' },
    { name: 'w', ...toScreen(frame.x, centerY), cursor: 'ew-resize' },
  ]
})

onMounted(() => {
  measure()
  if (typeof ResizeObserver !== 'undefined' && host.value != null) {
    observer = new ResizeObserver(() => measure())
    observer.observe(host.value)
  }
  window.addEventListener('keydown', onWindowKeyDown)
  window.addEventListener('keyup', onWindowKeyUp)
  window.addEventListener('blur', onWindowBlur)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
  window.removeEventListener('keydown', onWindowKeyDown)
  window.removeEventListener('keyup', onWindowKeyUp)
  window.removeEventListener('blur', onWindowBlur)
})

watch(
  () => [props.content.width, props.content.height],
  () => {
    userAdjusted = false
    fit()
  },
)

watch(
  () => props.selectedIds,
  () => {
    if (textEdit.value != null && !props.selectedIds.includes(textEdit.value.id)) {
      cancelText()
    }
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
  userAdjusted = false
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

function toggleGrid(): void {
  emit('update:grid', !props.grid)
}

function onBackgroundDown(event: PointerEvent): void {
  if (event.button === 1 || spaceDown.value || event.altKey) {
    event.preventDefault()
    startPan(event)
    return
  }
  if (event.button !== 0) {
    return
  }
  const point = contentPoint(event)
  gesture.value = {
    mode: 'marquee',
    start: point,
    current: point,
    additive: event.shiftKey,
    moved: false,
  }
  capture(event)
}

function onElementDown(event: PointerEvent, element: GraphicElement): void {
  if (event.button !== 0) {
    return
  }
  if (spaceDown.value || event.altKey) {
    startPan(event)
    return
  }
  const additive = event.shiftKey
  emit('element-down', element.id, additive)
  const ids =
    !additive && props.selectedIds.includes(element.id)
      ? props.selectedIds
      : groupMembers(props.content, element.id)
  const bbox = unionBoxes(ids.map((id) => elementBoxOf(id)).filter(isBox)) ?? elementBox(element)
  const targets = contentTargets(new Set(ids))
  gesture.value = {
    mode: 'move',
    start: contentPoint(event),
    bbox,
    targets,
    applied: { x: 0, y: 0 },
    moved: false,
  }
  capture(event)
}

function onHandleDown(event: PointerEvent, handle: NameOfHandle): void {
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
  capture(event)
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
  if (current.mode === 'marquee') {
    const point = contentPoint(event)
    current.current = point
    if (!current.moved) {
      const distance =
        (Math.abs(point.x - current.start.x) + Math.abs(point.y - current.start.y)) * scale.value
      if (distance < 4) {
        return
      }
      current.moved = true
    }
    return
  }
  if (current.mode === 'move') {
    const point = contentPoint(event)
    const rawDx = point.x - current.start.x
    const rawDy = point.y - current.start.y
    if (!current.moved) {
      if (Math.abs(rawDx) * scale.value < 3 && Math.abs(rawDy) * scale.value < 3) {
        return
      }
      current.moved = true
      emit('gesture-start')
    }
    const candidate: ElementBox = {
      x: current.bbox.x + rawDx,
      y: current.bbox.y + rawDy,
      width: current.bbox.width,
      height: current.bbox.height,
    }
    const snapped = snapBox(candidate, current.targets, 6 / scale.value, props.grid ? GRID_STEP : 0)
    const dx = rawDx + snapped.dx
    const dy = rawDy + snapped.dy
    emit('translate', dx - current.applied.x, dy - current.applied.y)
    current.applied = { x: dx, y: dy }
    guides.value = snapped.guides
    return
  }
  const point = contentPoint(event)
  if (!current.moved) {
    current.moved = true
    emit('gesture-start')
  }
  const snappedPoint = props.grid
    ? { x: Math.round(point.x / GRID_STEP) * GRID_STEP, y: Math.round(point.y / GRID_STEP) * GRID_STEP }
    : point
  const box =
    current.handle === 'start' || current.handle === 'end'
      ? lineBoxByHandle(current.startBox, current.handle, snappedPoint)
      : resizeBoxByHandle(current.startBox, current.handle, snappedPoint)
  emit('resize', current.id, box)
}

function onPointerUp(): void {
  const current = gesture.value
  gesture.value = null
  guides.value = []
  if (current == null) {
    return
  }
  if (current.mode === 'pan') {
    return
  }
  if (current.mode === 'marquee') {
    if (!current.moved) {
      emit('background-click')
      return
    }
    const ids = elementsInBox(props.content, boxedSelection(current.start, current.current))
    emit('marquee', ids, current.additive)
    return
  }
  if (current.moved) {
    emit('gesture-end')
  }
}

function onPointerCancel(): void {
  gesture.value = null
  guides.value = []
}

function onElementLeave(id: string): void {
  if (hoverId.value === id) {
    hoverId.value = null
  }
}

function onElementDoubleClick(element: GraphicElement): void {
  if (element.type !== 'TEXT') {
    return
  }
  const frame = outlineBox(elementBox(element))
  const fontSize = styleNumber(element.style?.['fontSize']) ?? 12
  textEdit.value = {
    id: element.id,
    value: typeof element.text === 'string' ? element.text : '',
    style: {
      left: `${viewport.value.offsetX + frame.x * scale.value}px`,
      top: `${viewport.value.offsetY + frame.y * scale.value}px`,
      width: `${Math.max(64, frame.width * scale.value)}px`,
      height: `${Math.max(22, frame.height * scale.value)}px`,
      fontSize: `${Math.max(11, fontSize * scale.value)}px`,
    },
  }
  void nextTick(() => {
    textInput.value?.focus()
    textInput.value?.select()
  })
}

function commitText(): void {
  const current = textEdit.value
  if (current == null) {
    return
  }
  textEdit.value = null
  emit('update-text', current.id, current.value)
}

function cancelText(): void {
  textEdit.value = null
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

function onWindowKeyDown(event: KeyboardEvent): void {
  if (event.code !== 'Space') {
    return
  }
  const target = event.target as HTMLElement | null
  const tag = target?.tagName ?? ''
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target?.isContentEditable === true) {
    return
  }
  spaceDown.value = true
  event.preventDefault()
}

function onWindowKeyUp(event: KeyboardEvent): void {
  if (event.code === 'Space') {
    spaceDown.value = false
  }
}

function onWindowBlur(): void {
  spaceDown.value = false
}

function startPan(event: PointerEvent): void {
  gesture.value = {
    mode: 'pan',
    startClientX: event.clientX,
    startClientY: event.clientY,
    lastClientX: event.clientX,
    lastClientY: event.clientY,
    distance: 0,
  }
  capture(event)
}

function capture(event: PointerEvent): void {
  host.value?.setPointerCapture?.(event.pointerId)
}

function toScreen(x: number, y: number): { x: number; y: number } {
  return {
    x: viewport.value.offsetX + x * viewport.value.scale,
    y: viewport.value.offsetY + y * viewport.value.scale,
  }
}

function contentPoint(event: PointerEvent): Point {
  return clientPoint(event.clientX, event.clientY)
}

function clientPoint(clientX: number, clientY: number): Point {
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

/** 移动时的吸附目标：除选中图元外的所有图元 + 画布边框。 */
function contentTargets(excluded: Set<string>): ElementBox[] {
  const boxes = props.content.elements
    .filter((element) => !excluded.has(element.id))
    .map((element) => elementBox(element))
  boxes.push({ x: 0, y: 0, width: props.content.width, height: props.content.height })
  return boxes
}

function elementBoxOf(id: string): ElementBox | null {
  const element = props.content.elements.find((item) => item.id === id)
  return element == null ? null : elementBox(element)
}

/** 图元的点选热区：比图形本身略大，细线/文本也能轻松选中。 */
function hitBox(element: GraphicElement): ElementBox {
  const frame = outlineBox(elementBox(element))
  return {
    x: frame.x - 2,
    y: frame.y - 2,
    width: Math.max(frame.width, 4) + 4,
    height: Math.max(frame.height, 4) + 4,
  }
}

function isBox(value: ElementBox | null): value is ElementBox {
  return value != null
}

function symbolOf(element: GraphicElement): PreparedSymbol | null {
  const code = element.symbolCode
  return code == null ? null : (props.symbols[code] ?? null)
}

function styleNumber(raw: unknown): number | null {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : null
}

defineExpose({ fit, zoomIn, zoomOut })
</script>

<style scoped>
.editor-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 420px;
  overflow: hidden;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
  background:
    radial-gradient(circle at 1px 1px, #e2e8f0 1px, transparent 0) 0 0 / 16px 16px,
    #f8fafc;
  cursor: default;
  touch-action: none;
  user-select: none;
}

.editor-canvas.panning {
  cursor: grabbing;
}

.editor-canvas.space-ready {
  cursor: grab;
}

.canvas-svg {
  display: block;
}

.canvas-background {
  filter: drop-shadow(0 2px 6px rgba(15, 23, 42, 0.08));
}

.canvas-background,
.canvas-grid {
  pointer-events: none;
}

.selection-box {
  fill: none;
  stroke: var(--bms-primary);
  pointer-events: none;
}

.hover-box {
  fill: none;
  stroke: #60a5fa;
  pointer-events: none;
}

.guide-line {
  stroke: #f472b6;
  pointer-events: none;
}

.marquee {
  fill: rgba(37, 99, 235, 0.08);
  stroke: var(--bms-primary);
  stroke-dasharray: 4 3;
  pointer-events: none;
}

.handle {
  fill: #ffffff;
  stroke: var(--bms-primary);
  stroke-width: 1.5;
}

.handle-hit {
  pointer-events: all;
}

.text-editor {
  position: absolute;
  z-index: 3;
  padding: 0 2px;
  border: 1px solid var(--bms-primary);
  border-radius: 3px;
  background: #ffffff;
  color: #0f172a;
  line-height: 1.2;
  outline: none;
}

.canvas-toolbar {
  position: absolute;
  top: 10px;
  right: 10px;
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.08);
  color: var(--bms-text-secondary);
  font-size: 12px;
}

.tool {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  min-width: 24px;
  height: 24px;
  padding: 0 5px;
  border: none;
  border-radius: 4px;
  background: none;
  color: inherit;
  cursor: pointer;
  font-size: 12px;
}

.tool:hover {
  background: var(--bms-bg-muted);
  color: var(--bms-text);
}

.tool.active {
  background: #eff6ff;
  color: var(--bms-primary-hover);
}

.toolbar-divider {
  width: 1px;
  height: 14px;
  margin: 0 3px;
  background: var(--bms-border);
}

.zoom-label {
  min-width: 40px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.canvas-hint {
  position: absolute;
  left: 10px;
  bottom: 8px;
  margin: 0;
  padding: 2px 6px;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.86);
  color: #94a3b8;
  font-size: 11px;
  pointer-events: none;
}
</style>
