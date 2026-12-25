<template>
  <div
    ref="host"
    class="graphic-canvas"
    :class="{ dragging }"
    aria-label="组态画面"
    @wheel.prevent="onWheel"
    @pointerdown="onPointerDown"
    @pointermove="onPointerMove"
    @pointerup="endDrag"
    @pointercancel="endDrag"
    @pointerleave="endDrag"
  >
    <svg class="canvas-svg" :width="size.width" :height="size.height">
      <g :transform="transform">
        <rect
          class="canvas-background"
          :x="0"
          :y="0"
          :width="content.width"
          :height="content.height"
          :fill="background"
        />
        <ElementRenderer
          v-for="item in bound"
          :key="item.element.id"
          :element="item.element"
          :state="stateOf(item.element.id)"
          :symbol="symbolOf(item.element)"
          @element-click="onElementClick(item)"
        />
      </g>
    </svg>

    <div class="canvas-toolbar">
      <button type="button" class="tool" title="放大" @click="zoomBy(1.25)">＋</button>
      <button type="button" class="tool" title="缩小" @click="zoomBy(0.8)">－</button>
      <button type="button" class="tool" title="适应窗口" @click="reset">重置</button>
      <span class="zoom-label">{{ zoomLabel }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'

import ElementRenderer from './ElementRenderer.vue'
import { EMPTY_ELEMENT_STATE, type ElementState } from './state'
import type { BoundElement } from './resolve'
import type { PreparedSymbol } from './symbols'
import type { GraphicContent } from './types'
import {
  DEFAULT_VIEWPORT,
  fitViewport,
  panViewport,
  viewportTransform,
  wheelZoomFactor,
  zoomAt,
  type Viewport,
} from './viewport'

const props = defineProps<{
  content: GraphicContent
  bound: BoundElement[]
  states: Record<string, ElementState>
  symbols: Record<string, PreparedSymbol>
}>()

const emit = defineEmits<{ (event: 'element-click', item: BoundElement): void }>()

const host = ref<HTMLDivElement | null>(null)

const size = reactive({ width: 0, height: 0 })

const viewport = ref<Viewport>({ ...DEFAULT_VIEWPORT })

const dragging = ref(false)

let observer: ResizeObserver | null = null

/** 用户手动缩放/平移后，窗口尺寸变化不再强制“适应窗口”。 */
let userAdjusted = false

let dragDistance = 0

let lastX = 0

let lastY = 0

const transform = computed(() => viewportTransform(viewport.value))

const zoomLabel = computed(() => `${Math.round(viewport.value.scale * 100)}%`)

const background = computed(() => {
  const color = props.content.background?.color
  return typeof color === 'string' && color.trim() !== '' ? color : '#ffffff'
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
  () => props.content,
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

function reset(): void {
  userAdjusted = false
  fit()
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

function onPointerDown(event: PointerEvent): void {
  if (event.button !== 0) {
    return
  }
  dragging.value = true
  dragDistance = 0
  lastX = event.clientX
  lastY = event.clientY
  host.value?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  if (!dragging.value) {
    return
  }
  const dx = event.clientX - lastX
  const dy = event.clientY - lastY
  if (dx === 0 && dy === 0) {
    return
  }
  lastX = event.clientX
  lastY = event.clientY
  dragDistance += Math.abs(dx) + Math.abs(dy)
  userAdjusted = true
  viewport.value = panViewport(viewport.value, dx, dy)
}

function endDrag(): void {
  dragging.value = false
}

function onElementClick(item: BoundElement): void {
  // 拖动画面时不触发图元的点击行为
  if (dragDistance > 4) {
    return
  }
  emit('element-click', item)
}

function stateOf(elementId: string): ElementState {
  return props.states[elementId] ?? EMPTY_ELEMENT_STATE
}

function symbolOf(element: BoundElement['element']): PreparedSymbol | null {
  const code = element.symbolCode
  return code == null ? null : (props.symbols[code] ?? null)
}
</script>

<style scoped>
.graphic-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 320px;
  overflow: hidden;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: #fff;
  cursor: grab;
  touch-action: none;
}

.graphic-canvas.dragging {
  cursor: grabbing;
}

.canvas-svg {
  display: block;
  user-select: none;
}

.canvas-toolbar {
  position: absolute;
  top: 8px;
  right: 8px;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.92);
  font-size: 12px;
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
  color: var(--bms-text-secondary);
  font-variant-numeric: tabular-nums;
}
</style>
