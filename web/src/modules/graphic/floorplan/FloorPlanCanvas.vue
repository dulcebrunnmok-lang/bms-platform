<template>
  <div
    ref="host"
    class="floor-plan-canvas"
    @pointerdown="onCanvasDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
  >
    <svg
      class="plan-svg"
      :viewBox="`0 0 ${model.width} ${model.height}`"
      preserveAspectRatio="xMidYMid meet"
    >
      <rect :x="0" :y="0" :width="model.width" :height="model.height" :fill="model.background" />
      <image
        v-if="imageUrl != null"
        :x="0"
        :y="0"
        :width="model.width"
        :height="model.height"
        :href="imageUrl"
        preserveAspectRatio="none"
      />

      <g class="polygons" :class="{ passive: tool !== 'select' }">
        <g v-for="polygon in model.polygons" :key="polygon.id">
          <polygon
            :points="pointsAttr(polygon.points)"
            :fill="fillOf(polygon)"
            fill-opacity="0.45"
            :stroke="polygon.id === selectedId ? '#1d4ed8' : '#3b82f6'"
            :stroke-width="polygon.id === selectedId ? 2.5 : 1.5"
            @pointerdown.stop="onPolygonDown(polygon.id)"
          />
          <text
            :x="polygonCenter(polygon.points).x"
            :y="polygonCenter(polygon.points).y"
            text-anchor="middle"
            dominant-baseline="central"
            font-size="13"
            fill="#1e293b"
            pointer-events="none"
          >
            {{ polygon.name }}
          </text>
        </g>
      </g>

      <g class="markers" :class="{ passive: tool !== 'select' }">
        <g
          v-for="marker in model.markers"
          :key="marker.id"
          :transform="`translate(${marker.x} ${marker.y})`"
          @pointerdown.stop="onMarkerDown($event, marker)"
        >
          <circle
            cx="14"
            cy="14"
            r="12"
            :fill="marker.kind === 'EQUIP' ? '#2563eb' : '#f59e0b'"
            fill-opacity="0.9"
            :stroke="marker.id === selectedId ? '#0f172a' : '#ffffff'"
            :stroke-width="marker.id === selectedId ? 3 : 2"
          />
          <text
            x="14"
            y="14"
            text-anchor="middle"
            dominant-baseline="central"
            font-size="10"
            fill="#ffffff"
            pointer-events="none"
          >
            {{ marker.kind === 'EQUIP' ? '设' : '感' }}
          </text>
          <text
            x="14"
            y="36"
            text-anchor="middle"
            font-size="11"
            fill="#0f172a"
            pointer-events="none"
          >
            {{ marker.label }}
          </text>
          <text
            v-if="marker.pointId != null"
            x="14"
            y="49"
            text-anchor="middle"
            font-size="11"
            :fill="valueOf(marker.pointId).stale ? '#94a3b8' : '#1d4ed8'"
            pointer-events="none"
          >
            {{ valueOf(marker.pointId).text }}
          </text>
        </g>
      </g>

      <g v-if="draftPoints.length > 0" class="draft">
        <polyline
          :points="pointsAttr(draftPoints)"
          fill="rgba(37, 99, 235, 0.12)"
          stroke="#2563eb"
          stroke-width="2"
          stroke-dasharray="6 4"
        />
        <circle
          v-for="(point, index) in draftPoints"
          :key="`draft-${index}`"
          :cx="point.x"
          :cy="point.y"
          r="5"
          fill="#ffffff"
          stroke="#2563eb"
          stroke-width="2"
        />
      </g>
    </svg>

    <p v-if="hint !== ''" class="canvas-hint">{{ hint }}</p>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'

import { heatColor, polygonCenter, type FloorPlanModel, type LivePointValue, type PlanPoint } from './floorplan'

const props = defineProps<{
  model: FloorPlanModel
  imageUrl: string | null
  values: Record<string, LivePointValue | undefined>
  communicationLost: boolean
  selectedId: string | null
  tool: 'select' | 'polygon' | 'equip' | 'sensor'
  draftPoints: PlanPoint[]
  editable: boolean
  hint: string
}>()

const emit = defineEmits<{
  (event: 'canvas-click', x: number, y: number): void
  (event: 'select', id: string | null): void
  (event: 'move-marker', id: string, x: number, y: number): void
  (event: 'marker-move-end'): void
}>()

const host = ref<HTMLDivElement | null>(null)

let drag: { id: string; offsetX: number; offsetY: number } | null = null

let press: { x: number; y: number; distance: number } | null = null

function pointsAttr(points: PlanPoint[]): string {
  return points.map((point) => `${point.x},${point.y}`).join(' ')
}

function fillOf(polygon: FloorPlanModel['polygons'][number]): string {
  const pointId = polygon.pointId
  if (pointId == null) {
    return '#cbd5e1'
  }
  const live = props.values[pointId]
  if (live == null || props.communicationLost || live.quality !== 0) {
    return '#cbd5e1'
  }
  return heatColor(live.value, polygon.min, polygon.max) ?? '#cbd5e1'
}

function valueOf(pointId: string): { text: string; stale: boolean } {
  const live = props.values[pointId]
  if (live == null || live.value == null || props.communicationLost || live.quality !== 0) {
    return { text: '—', stale: true }
  }
  return { text: live.value.toFixed(1), stale: false }
}

function onPolygonDown(id: string): void {
  emit('select', id)
}

function onMarkerDown(event: PointerEvent, marker: FloorPlanModel['markers'][number]): void {
  emit('select', marker.id)
  if (!props.editable) {
    return
  }
  const point = clientPoint(event.clientX, event.clientY)
  drag = { id: marker.id, offsetX: point.x - marker.x, offsetY: point.y - marker.y }
  host.value?.setPointerCapture?.(event.pointerId)
}

function onCanvasDown(event: PointerEvent): void {
  if (event.button !== 0) {
    return
  }
  const point = clientPoint(event.clientX, event.clientY)
  press = { x: point.x, y: point.y, distance: 0 }
  host.value?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  if (drag != null) {
    const point = clientPoint(event.clientX, event.clientY)
    emit('move-marker', drag.id, point.x - drag.offsetX, point.y - drag.offsetY)
    return
  }
  if (press != null) {
    const point = clientPoint(event.clientX, event.clientY)
    press.distance += Math.abs(point.x - press.x) + Math.abs(point.y - press.y)
  }
}

function onPointerUp(event: PointerEvent): void {
  if (drag != null) {
    drag = null
    emit('marker-move-end')
    return
  }
  if (press == null) {
    return
  }
  const point = clientPoint(event.clientX, event.clientY)
  const moved = press.distance > 4
  press = null
  if (moved) {
    return
  }
  emit('canvas-click', Math.round(point.x), Math.round(point.y))
}

function clientPoint(clientX: number, clientY: number): PlanPoint {
  const element = host.value
  if (element == null) {
    return { x: 0, y: 0 }
  }
  const rect = element.getBoundingClientRect()
  const scale = Math.min(rect.width / props.model.width, rect.height / props.model.height)
  if (!Number.isFinite(scale) || scale <= 0) {
    return { x: 0, y: 0 }
  }
  const offsetX = (rect.width - props.model.width * scale) / 2
  const offsetY = (rect.height - props.model.height * scale) / 2
  return {
    x: (clientX - rect.left - offsetX) / scale,
    y: (clientY - rect.top - offsetY) / scale,
  }
}
</script>

<style scoped>
.floor-plan-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 420px;
  overflow: hidden;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: #f8fafc;
  touch-action: none;
  user-select: none;
}

.plan-svg {
  display: block;
  width: 100%;
  height: 100%;
}

.polygons.passive,
.markers.passive {
  pointer-events: none;
}

.markers {
  cursor: grab;
}

.canvas-hint {
  position: absolute;
  left: 8px;
  bottom: 8px;
  margin: 0;
  padding: 2px 8px;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.92);
  color: var(--bms-text-secondary);
  font-size: 12px;
}
</style>
