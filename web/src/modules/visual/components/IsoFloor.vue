<template>
  <div class="ifp">
    <div class="ifp-head">
      <span class="ifp-head-title">{{ floorName }}</span>
      <span class="ifp-head-meta">
        {{ floorNo > 0 ? `${floorNo}F · ` : '' }}建筑面积 {{ totalArea }} m² · 房间
        {{ rooms.length }} 个
      </span>
    </div>
    <svg class="ifp-svg" viewBox="-470 -70 1180 730" role="img" aria-label="楼层等距模型">
      <defs>
        <linearGradient v-for="item in gradients" :id="item.id" :key="item.id" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" :stop-color="item.color" stop-opacity="0.45" />
          <stop offset="100%" :stop-color="item.color" stop-opacity="0.2" />
        </linearGradient>
        <linearGradient id="ifp-wall-left" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#12324a" stop-opacity="0.98" />
          <stop offset="100%" stop-color="#0b1d2e" stop-opacity="0.98" />
        </linearGradient>
        <linearGradient id="ifp-wall-right" x1="1" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#081420" stop-opacity="0.98" />
          <stop offset="100%" stop-color="#0d2233" stop-opacity="0.98" />
        </linearGradient>
        <radialGradient id="ifp-glow" cx="50%" cy="50%" r="50%">
          <stop offset="0%" stop-color="#38bdf8" stop-opacity="0.35" />
          <stop offset="100%" stop-color="#38bdf8" stop-opacity="0" />
        </radialGradient>
        <pattern id="ifp-grid" width="40" height="40" patternUnits="userSpaceOnUse" patternTransform="skewX(0)">
          <path d="M 40 0 L 0 0 0 40" fill="none" stroke="rgba(56,189,248,0.16)" stroke-width="1" />
        </pattern>
      </defs>

      <!-- 楼板底板 -->
      <polygon class="ifp-plate" :points="plate.points" />
      <polygon class="ifp-plate-grid" :points="plate.points" fill="url(#ifp-grid)" />
      <polygon class="ifp-glow" :points="plate.points" fill="url(#ifp-glow)" />

      <!-- 房间体块：墙体 + 顶面 -->
      <g v-for="room in shapes" :key="room.id" class="ifp-room" :class="{ alarm: room.alarm }">
        <polygon class="ifp-wall ifp-wall--right" :points="room.rightPoints" />
        <polygon class="ifp-wall ifp-wall--left" :points="room.leftPoints" />
        <polygon class="ifp-top" :points="room.topPoints" :fill="`url(#${room.gradientId})`" />
        <polyline class="ifp-outline" :points="room.outline" />

        <polygon
          v-for="(points, index) in room.windowPoints"
          :key="`${room.id}-win-${index}`"
          class="ifp-window"
          :points="points"
        />
        <polygon class="ifp-door" :points="room.doorPoints" />

        <rect
          v-for="(rack, index) in room.racks"
          :key="`${room.id}-rack-${index}`"
          class="ifp-rack"
          :x="rack.x"
          :y="rack.y"
          :width="rack.size"
          :height="rack.size"
          rx="2"
        />

        <g class="ifp-room-label">
          <text :x="room.labelX" :y="room.labelY" class="ifp-room-name">{{ room.name }}</text>
          <text :x="room.labelX" :y="room.labelY + 15" class="ifp-room-meta">{{ room.meta }}</text>
        </g>

        <g v-for="device in room.devices" :key="device.id" class="ifp-device" :class="device.tone">
          <polygon :points="device.body" />
          <circle :cx="device.x" :cy="device.y - 26" r="2.6" class="ifp-device-dot" />
          <text :x="device.x" :y="device.y + 13" class="ifp-device-name">{{ device.name }}</text>
          <text :x="device.x" :y="device.y + 25" class="ifp-device-value">{{ device.value }}</text>
        </g>
      </g>

      <!-- 电梯井 + 楼梯核心筒 -->
      <g v-if="core != null" class="ifp-core">
        <polygon class="ifp-core-right" :points="core.right" />
        <polygon class="ifp-core-left" :points="core.left" />
        <polygon class="ifp-core-top" :points="core.top" />
        <text :x="core.labelX" :y="core.labelY" class="ifp-core-label">电梯 / 楼梯</text>
      </g>

      <!-- 楼层轮廓 -->
      <polyline class="ifp-frame" :points="plate.frame" />

      <!-- 标尺与指北 -->
      <g class="ifp-compass">
        <text :x="plate.northX" :y="plate.northY" class="ifp-compass-text">N</text>
        <polygon :points="plate.northArrow" />
      </g>
      <g class="ifp-scale">
        <line :x1="plate.scaleX" :y1="plate.scaleY" :x2="plate.scaleX + 120" :y2="plate.scaleY" />
        <text :x="plate.scaleX" :y="plate.scaleY - 8">{{ plate.scaleLabel }}</text>
      </g>
    </svg>

    <div class="ifp-legend">
      <span v-for="item in legend" :key="item.key" class="ifp-legend-item">
        <i :style="{ background: item.color }"></i>{{ item.label }}
      </span>
      <span class="ifp-legend-item">
        <i class="dot-ok"></i>正常
      </span>
      <span class="ifp-legend-item">
        <i class="dot-alarm"></i>告警
      </span>
    </div>

    <p v-if="rooms.length === 0" class="ifp-empty">
      该楼层还没有房间节点：到「资产与点位 → 空间树」在楼层下新增房间后即可生成等距模型
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { IsoRoom } from '../model/buildingModel'

const props = defineProps<{
  floorName: string
  floorNo: number
  rooms: IsoRoom[]
  totalArea: number
  /** 是否绘制走廊中部的电梯井与楼梯核心筒。 */
  showCore?: boolean
}>()

/** 楼层平面尺寸（与 3D 楼栋 26 × 18 的体量保持同一比例）。 */
const PLAN_W = 720

const PLAN_D = 500

const WALL_H = 26

const COS30 = Math.cos(Math.PI / 6)

const SIN30 = 0.5

function project(x: number, y: number, z = 0): [number, number] {
  return [(x - y) * COS30, (x + y) * SIN30 - z]
}

function poly(points: [number, number][]): string {
  return points.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(' ')
}

const plate = computed(() => {
  const corners: [number, number][] = [
    project(0, 0),
    project(PLAN_W, 0),
    project(PLAN_W, PLAN_D),
    project(0, PLAN_D),
  ]
  const north = project(PLAN_W / 2, -60)
  return {
    points: poly(corners),
    frame: poly([...corners, corners[0]]),
    northX: north[0],
    northY: north[1],
    northArrow: poly([
      [north[0], north[1] + 6],
      [north[0] - 7, north[1] + 20],
      [north[0] + 7, north[1] + 20],
    ]),
    scaleX: project(0, PLAN_D)[0] + 20,
    scaleY: project(0, PLAN_D)[1] + 40,
    scaleLabel: `${Math.round(PLAN_W / 10)} m`,
  }
})

const gradients = computed(() =>
  props.rooms.map((room) => ({ id: `ifp-room-${room.id}`, color: room.color })),
)

const legend = computed(() => {
  const seen = new Map<string, { key: string; label: string; color: string }>()
  for (const room of props.rooms) {
    if (!seen.has(room.usageText)) {
      seen.set(room.usageText, {
        key: room.usageText,
        label: room.usageText,
        color: room.color,
      })
    }
  }
  return [...seen.values()]
})

interface RoomShape {
  id: string
  topPoints: string
  leftPoints: string
  rightPoints: string
  outline: string
  gradientId: string
  labelX: number
  labelY: number
  name: string
  meta: string
  alarm: boolean
  racks: { x: number; y: number; size: number }[]
  doorPoints: string
  windowPoints: string[]
  devices: {
    id: string
    name: string
    value: string
    tone: string
    x: number
    y: number
    body: string
  }[]
}

const shapes = computed<RoomShape[]>(() => {
  const list = [...props.rooms].sort((left, right) => left.x + left.y - (right.x + right.y))
  return list.map((room) => {
    const inset = 0.012
    const x0 = (room.x + inset) * PLAN_W
    const y0 = (room.y + inset) * PLAN_D
    const w = Math.max(40, (room.width - inset * 2) * PLAN_W)
    const d = Math.max(40, (room.height - inset * 2) * PLAN_D)
    const x1 = x0 + w
    const y1 = y0 + d

    const top: [number, number][] = [
      project(x0, y0, WALL_H),
      project(x1, y0, WALL_H),
      project(x1, y1, WALL_H),
      project(x0, y1, WALL_H),
    ]
    const right: [number, number][] = [
      project(x1, y0, WALL_H),
      project(x1, y1, WALL_H),
      project(x1, y1, 0),
      project(x1, y0, 0),
    ]
    const left: [number, number][] = [
      project(x1, y1, WALL_H),
      project(x0, y1, WALL_H),
      project(x0, y1, 0),
      project(x1, y1, 0),
    ]
    const [labelX, labelY] = project(x0 + w / 2, y0 + d / 2, WALL_H)

    const devices = layoutDevices(room, x0, y0, w, d)
    const racks = room.usageText === '机房' ? buildRacks(x0, y0, w, d) : []
    const openings = buildOpenings(room, x0, y0, w, d, x1, y1)
    return {
      id: room.id,
      topPoints: poly(top),
      leftPoints: poly(left),
      rightPoints: poly(right),
      outline: poly([...top, top[0]]),
      gradientId: `ifp-room-${room.id}`,
      labelX,
      labelY: labelY - 6,
      name: trimLabel(room.name, Math.max(6, Math.round(w / 12))),
      meta: `${room.usageText} · ${Math.round(room.areaM2)} m²`,
      alarm: room.alarm,
      racks,
      doorPoints: openings.door,
      windowPoints: openings.windows,
      devices,
    }
  })
})

/** 门窗：走廊侧开门，外立面开窗，用等距面片表现开口。 */
function buildOpenings(
  room: IsoRoom,
  x0: number,
  y0: number,
  w: number,
  d: number,
  x1: number,
  y1: number,
): { door: string; windows: string[] } {
  const doorOnFront = room.y + room.height <= 0.55
  const doorY = doorOnFront ? y1 : y0
  const doorWidth = Math.min(w * 0.42, 62)
  const doorX = x0 + w / 2
  const door = poly([
    project(doorX - doorWidth / 2, doorY, 0),
    project(doorX + doorWidth / 2, doorY, 0),
    project(doorX + doorWidth / 2, doorY, 22),
    project(doorX - doorWidth / 2, doorY, 22),
  ])

  const windows: string[] = []
  const pushWindow = (xa: number, ya: number, xb: number, yb: number): void => {
    windows.push(
      poly([
        project(xa, ya, 13),
        project(xb, yb, 13),
        project(xb, yb, 24),
        project(xa, ya, 24),
      ]),
    )
  }

  const addAlongX = (edgeY: number): void => {
    const count = w > 240 ? 3 : 2
    const span = w * 0.62
    const step = span / count
    for (let index = 0; index < count; index += 1) {
      const start = x0 + w / 2 - span / 2 + index * step + step * 0.12
      pushWindow(start, edgeY, start + step * 0.76, edgeY)
    }
  }

  const addAlongY = (edgeX: number): void => {
    const count = d > 240 ? 3 : 2
    const span = d * 0.62
    const step = span / count
    for (let index = 0; index < count; index += 1) {
      const start = y0 + d / 2 - span / 2 + index * step + step * 0.12
      pushWindow(edgeX, start, edgeX, start + step * 0.76)
    }
  }

  if (room.y <= 0.02) {
    addAlongX(y0)
  }
  if (room.y + room.height >= 0.98) {
    addAlongX(y1)
  }
  if (room.x <= 0.02) {
    addAlongY(x0)
  }
  if (room.x + room.width >= 0.98) {
    addAlongY(x1)
  }
  return { door, windows }
}

/** 电梯井 + 楼梯核心筒（走廊中部）。 */
const core = computed(() => {
  if (props.showCore !== true) {
    return null
  }
  const x0 = PLAN_W * 0.4
  const x1 = PLAN_W * 0.6
  const y0 = PLAN_D * 0.44
  const y1 = PLAN_D * 0.56
  const h = WALL_H + 16
  const [labelX, labelY] = project((x0 + x1) / 2, (y0 + y1) / 2, h)
  return {
    top: poly([
      project(x0, y0, h),
      project(x1, y0, h),
      project(x1, y1, h),
      project(x0, y1, h),
    ]),
    right: poly([
      project(x1, y0, h),
      project(x1, y1, h),
      project(x1, y1, 0),
      project(x1, y0, 0),
    ]),
    left: poly([
      project(x1, y1, h),
      project(x0, y1, h),
      project(x0, y1, 0),
      project(x1, y1, 0),
    ]),
    labelX,
    labelY: labelY - 4,
  }
})

function layoutDevices(
  room: IsoRoom,
  x0: number,
  y0: number,
  w: number,
  d: number,
): RoomShape['devices'] {
  const placed = room.devices.filter((device) => device.planX != null && device.planY != null)
  const auto = room.devices.filter((device) => device.planX == null || device.planY == null)
  const autoLimit = Math.max(1, Math.floor(w / 90))
  const items = [
    ...placed.slice(0, 6).map((device) => ({ device, xRatio: device.planX ?? 0.5, yRatio: device.planY ?? 0.5 })),
    ...auto.slice(0, autoLimit).map((device, index) => {
      const count = Math.min(auto.length, autoLimit)
      const ratio = count === 1 ? 0.5 : (index + 1) / (count + 1)
      return { device, xRatio: ratio, yRatio: 0.82 }
    }),
  ]
  return items.map(({ device, xRatio, yRatio }) => {
    const [x, y] = project(x0 + w * xRatio, y0 + d * yRatio, WALL_H)
    const size = 7
    const body = poly([
      [x, y - size],
      [x + size * 1.6, y - size * 0.5],
      [x, y],
      [x - size * 1.6, y - size * 0.5],
    ])
    return {
      id: device.id,
      name: trimLabel(device.name, 8),
      value: device.value,
      tone: device.tone,
      x,
      y,
      body,
    }
  })
}

function buildRacks(x0: number, y0: number, w: number, d: number): { x: number; y: number; size: number }[] {
  const size = 9
  const positions: { x: number; y: number; size: number }[] = []
  for (let row = 0; row < 2; row += 1) {
    for (let col = 0; col < 3; col += 1) {
      const [x, y] = project(x0 + w * (0.28 + col * 0.18), y0 + d * (0.35 + row * 0.22), WALL_H)
      positions.push({ x: x - size / 2, y: y - size / 2, size })
    }
  }
  return positions
}

function trimLabel(value: string, max: number): string {
  return value.length > max ? `${value.slice(0, max)}…` : value
}
</script>

<style scoped>
.ifp {
  position: relative;
  height: 100%;
  min-height: 320px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  border-radius: 10px;
  overflow: hidden;
  background:
    radial-gradient(ellipse at 50% 0%, rgba(56, 189, 248, 0.14), transparent 60%),
    linear-gradient(165deg, #0b1220 0%, #0c1727 100%);
}

.ifp-svg {
  flex: 1;
  width: 100%;
  min-height: 0;
  max-height: 100%;
}

.ifp-head {
  position: absolute;
  left: 12px;
  top: 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  pointer-events: none;
}

.ifp-head-title {
  color: #e2e8f0;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.ifp-head-meta {
  color: #64748b;
  font-size: 11px;
}

.ifp-plate {
  fill: rgba(9, 20, 34, 0.92);
  stroke: rgba(56, 189, 248, 0.35);
  stroke-width: 1.4;
}

.ifp-plate-grid {
  opacity: 0.5;
}

.ifp-glow {
  opacity: 0.75;
}

.ifp-wall {
  stroke: rgba(56, 189, 248, 0.22);
  stroke-width: 1;
}

.ifp-wall--right {
  fill: url(#ifp-wall-right);
}

.ifp-wall--left {
  fill: url(#ifp-wall-left);
}

.ifp-top {
  stroke: rgba(226, 232, 240, 0.42);
  stroke-width: 1.1;
}

.ifp-outline {
  fill: none;
  stroke: rgba(125, 211, 252, 0.85);
  stroke-width: 1.3;
  stroke-linejoin: round;
}

.ifp-window {
  fill: rgba(125, 211, 252, 0.8);
  stroke: rgba(226, 232, 240, 0.55);
  stroke-width: 0.8;
}

.ifp-door {
  fill: rgba(7, 16, 25, 0.96);
  stroke: rgba(251, 191, 36, 0.7);
  stroke-width: 1;
}

.ifp-core-top {
  fill: rgba(30, 41, 59, 0.96);
  stroke: rgba(34, 211, 238, 0.75);
  stroke-width: 1.2;
}

.ifp-core-left {
  fill: rgba(13, 24, 38, 0.98);
  stroke: rgba(34, 211, 238, 0.35);
  stroke-width: 1;
}

.ifp-core-right {
  fill: rgba(7, 14, 24, 0.98);
  stroke: rgba(34, 211, 238, 0.35);
  stroke-width: 1;
}

.ifp-core-label {
  fill: #7dd3fc;
  font-size: 11px;
  text-anchor: middle;
}

.ifp-rack {
  fill: rgba(15, 23, 42, 0.85);
  stroke: rgba(167, 139, 250, 0.7);
  stroke-width: 1;
}

.ifp-room.alarm .ifp-outline {
  stroke: rgba(248, 113, 113, 0.95);
}

.ifp-room.alarm .ifp-top {
  stroke: rgba(248, 113, 113, 0.75);
}

.ifp-room-label {
  pointer-events: none;
}

.ifp-room-name {
  fill: #f1f5f9;
  font-size: 13px;
  font-weight: 600;
  text-anchor: middle;
}

.ifp-room-meta {
  fill: rgba(203, 213, 225, 0.78);
  font-size: 11px;
  text-anchor: middle;
}

.ifp-device polygon {
  fill: rgba(56, 189, 248, 0.9);
  stroke: rgba(226, 232, 240, 0.75);
  stroke-width: 0.8;
}

.ifp-device text {
  text-anchor: middle;
  font-size: 10px;
}

.ifp-device-name {
  fill: rgba(226, 232, 240, 0.92);
}

.ifp-device-value {
  fill: rgba(148, 163, 184, 0.95);
  font-variant-numeric: tabular-nums;
}

.ifp-device-dot {
  fill: #34d399;
}

.ifp-device.warn polygon {
  fill: rgba(251, 191, 36, 0.92);
}

.ifp-device.warn .ifp-device-dot {
  fill: #fbbf24;
}

.ifp-device.alarm polygon {
  fill: rgba(248, 113, 113, 0.95);
}

.ifp-device.alarm .ifp-device-dot {
  fill: #f87171;
}

.ifp-device.off polygon {
  fill: rgba(100, 116, 139, 0.9);
}

.ifp-device.off .ifp-device-dot {
  fill: #64748b;
}

.ifp-frame {
  fill: none;
  stroke: rgba(56, 189, 248, 0.55);
  stroke-width: 1.6;
}

.ifp-compass-text {
  fill: rgba(148, 163, 184, 0.9);
  font-size: 12px;
  text-anchor: middle;
}

.ifp-compass polygon {
  fill: rgba(56, 189, 248, 0.7);
}

.ifp-scale line {
  stroke: rgba(148, 163, 184, 0.65);
  stroke-width: 1.4;
}

.ifp-scale text {
  fill: rgba(148, 163, 184, 0.8);
  font-size: 11px;
}

.ifp-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  padding: 0 12px 10px;
  color: #94a3b8;
  font-size: 11px;
}

.ifp-legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.ifp-legend-item i {
  width: 10px;
  height: 10px;
  border-radius: 2px;
  display: inline-block;
}

.ifp-legend-item i.dot-ok {
  border-radius: 50%;
  background: #34d399;
}

.ifp-legend-item i.dot-alarm {
  border-radius: 50%;
  background: #f87171;
}

.ifp-empty {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  margin: 0;
  max-width: 320px;
  text-align: center;
  color: #94a3b8;
  font-size: 12px;
  line-height: 1.7;
}
</style>
