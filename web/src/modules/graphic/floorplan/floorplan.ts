import { normalizeContent } from '@/graphic-engine/resolve'
import type { GraphicContent, GraphicElement } from '@/graphic-engine/types'

/** 平面图坐标系中的点（与画面 width/height 同一坐标系）。 */
export interface PlanPoint {
  x: number
  y: number
}

/** 空间多边形：可绑定一个温度点位做热力着色。 */
export interface PlanPolygon {
  id: string
  name: string
  points: PlanPoint[]
  /** 热力着色的点位（温度等）。 */
  pointId: string | null
  min: number
  max: number
  /** 关联的空间 ID（可选）。 */
  spaceId: string | null
}

/** 平面图上的设备 / 传感器标记。 */
export interface PlanMarker {
  id: string
  kind: 'EQUIP' | 'SENSOR'
  /** 标记左上角坐标（画布坐标）。 */
  x: number
  y: number
  label: string
  equipId: string | null
  pointId: string | null
}

export interface FloorPlanModel {
  width: number
  height: number
  background: string
  imageFileId: string | null
  polygons: PlanPolygon[]
  markers: PlanMarker[]
}

/** 实时值快照（与 realtime store 的 values 结构兼容）。 */
export interface LivePointValue {
  value: number | null
  quality: number
}

export const MARKER_SIZE = 28

export const DEFAULT_HEAT_MIN = 16

export const DEFAULT_HEAT_MAX = 30

const DEFAULT_WIDTH = 1600

const DEFAULT_HEIGHT = 900

const HEAT_STOPS: { ratio: number; color: [number, number, number] }[] = [
  { ratio: 0, color: [37, 99, 235] },
  { ratio: 0.33, color: [34, 197, 94] },
  { ratio: 0.66, color: [250, 204, 21] },
  { ratio: 1, color: [239, 68, 68] },
]

export function emptyFloorPlan(): FloorPlanModel {
  return {
    width: DEFAULT_WIDTH,
    height: DEFAULT_HEIGHT,
    background: '#ffffff',
    imageFileId: null,
    polygons: [],
    markers: [],
  }
}

/** 读取画面内容中的平面图模型；非平面图图元（普通组态图元）忽略。 */
export function readFloorPlan(raw: Record<string, unknown> | null | undefined): FloorPlanModel {
  const content = normalizeContent(raw)
  const model = emptyFloorPlan()
  model.width = content.width
  model.height = content.height
  const color = content.background?.color
  if (typeof color === 'string' && color !== '') {
    model.background = color
  }
  const imageFileId = content.background?.['imageFileId']
  if (typeof imageFileId === 'string' && imageFileId !== '') {
    model.imageFileId = imageFileId
  }
  for (const element of content.elements) {
    const points = polygonPoints(element)
    if (points != null) {
      model.polygons.push({
        id: element.id,
        name: typeof element.text === 'string' && element.text !== '' ? element.text : '区域',
        points,
        pointId: bindingPointId(element),
        min: numberOr(element.minValue, DEFAULT_HEAT_MIN),
        max: numberOr(element.maxValue, DEFAULT_HEAT_MAX),
        spaceId: typeof element.spaceId === 'string' && element.spaceId !== '' ? element.spaceId : null,
      })
      continue
    }
    const kind = element.markerKind
    if (kind === 'EQUIP' || kind === 'SENSOR') {
      model.markers.push({
        id: element.id,
        kind,
        x: numberOr(element.x, 0),
        y: numberOr(element.y, 0),
        label:
          typeof element.text === 'string' && element.text !== ''
            ? element.text
            : kind === 'EQUIP'
              ? '设备'
              : '传感器',
        equipId:
          typeof element.equipId === 'string' && element.equipId !== '' ? element.equipId : null,
        pointId:
          typeof element.pointId === 'string' && element.pointId !== ''
            ? element.pointId
            : bindingPointId(element),
      })
    }
  }
  return model
}

/** 平面图模型 → 画面内容（draftContent / publishedContent 的 JSONB 结构）。 */
export function writeFloorPlan(model: FloorPlanModel): GraphicContent {
  const elements: GraphicElement[] = []
  for (const polygon of model.polygons) {
    const box = polygonBox(polygon.points)
    elements.push({
      id: polygon.id,
      type: 'RECT',
      x: box.x,
      y: box.y,
      width: box.width,
      height: box.height,
      text: polygon.name,
      polygon: polygon.points,
      spaceId: polygon.spaceId ?? undefined,
      minValue: polygon.min,
      maxValue: polygon.max,
      style: { fill: 'transparent', stroke: '#2563eb', strokeWidth: 1.5 },
      bindings:
        polygon.pointId == null ? [] : [{ pointId: polygon.pointId, property: 'value' as const }],
    })
  }
  for (const marker of model.markers) {
    elements.push({
      id: marker.id,
      type: 'SYMBOL',
      x: marker.x,
      y: marker.y,
      width: MARKER_SIZE,
      height: MARKER_SIZE,
      text: marker.label,
      markerKind: marker.kind,
      equipId: marker.equipId ?? undefined,
      pointId: marker.pointId ?? undefined,
      bindings:
        marker.pointId == null ? [] : [{ pointId: marker.pointId, property: 'value' as const }],
    })
  }
  return {
    width: model.width,
    height: model.height,
    background: {
      color: model.background,
      imageFileId: model.imageFileId ?? undefined,
    },
    elements,
  }
}

export function polygonBox(points: PlanPoint[]): {
  x: number
  y: number
  width: number
  height: number
} {
  const xs = points.map((point) => point.x)
  const ys = points.map((point) => point.y)
  const x = xs.length === 0 ? 0 : Math.min(...xs)
  const y = ys.length === 0 ? 0 : Math.min(...ys)
  const width = xs.length === 0 ? 0 : Math.max(...xs) - x
  const height = ys.length === 0 ? 0 : Math.max(...ys) - y
  return { x, y, width, height }
}

/** 多边形质心（顶点平均），用于放置区域名称。 */
export function polygonCenter(points: PlanPoint[]): PlanPoint {
  if (points.length === 0) {
    return { x: 0, y: 0 }
  }
  const sum = points.reduce(
    (acc, point) => ({ x: acc.x + point.x, y: acc.y + point.y }),
    { x: 0, y: 0 },
  )
  return { x: sum.x / points.length, y: sum.y / points.length }
}

/** 数值 → 热力颜色；无值或色标非法时返回 null（由调用方画默认样式）。 */
export function heatColor(value: number | null, min: number, max: number): string | null {
  if (
    value == null ||
    !Number.isFinite(value) ||
    !Number.isFinite(min) ||
    !Number.isFinite(max) ||
    max <= min
  ) {
    return null
  }
  const ratio = Math.min(1, Math.max(0, (value - min) / (max - min)))
  for (let index = 1; index < HEAT_STOPS.length; index += 1) {
    const previous = HEAT_STOPS[index - 1] as { ratio: number; color: [number, number, number] }
    const next = HEAT_STOPS[index] as { ratio: number; color: [number, number, number] }
    if (ratio <= next.ratio) {
      const span = next.ratio - previous.ratio
      const weight = span === 0 ? 0 : (ratio - previous.ratio) / span
      const color = previous.color.map((channel, channelIndex) =>
        Math.round(channel + ((next.color[channelIndex] as number) - channel) * weight),
      )
      return `rgb(${color[0]}, ${color[1]}, ${color[2]})`
    }
  }
  return 'rgb(239, 68, 68)'
}

export function collectFloorPlanPointIds(model: FloorPlanModel): string[] {
  const ids: string[] = []
  const seen = new Set<string>()
  for (const polygon of model.polygons) {
    if (polygon.pointId != null && !seen.has(polygon.pointId)) {
      seen.add(polygon.pointId)
      ids.push(polygon.pointId)
    }
  }
  for (const marker of model.markers) {
    if (marker.pointId != null && !seen.has(marker.pointId)) {
      seen.add(marker.pointId)
      ids.push(marker.pointId)
    }
  }
  return ids
}

export function nextPlanId(model: FloorPlanModel, prefix: string): string {
  const used = new Set([
    ...model.polygons.map((polygon) => polygon.id),
    ...model.markers.map((marker) => marker.id),
  ])
  let index = 1
  while (used.has(`${prefix}-${index}`)) {
    index += 1
  }
  return `${prefix}-${index}`
}

/** 标记限制在画布内。 */
export function clampMarker(model: FloorPlanModel, x: number, y: number): PlanPoint {
  return {
    x: Math.round(Math.min(Math.max(0, x), Math.max(0, model.width - MARKER_SIZE))),
    y: Math.round(Math.min(Math.max(0, y), Math.max(0, model.height - MARKER_SIZE))),
  }
}

function polygonPoints(element: GraphicElement): PlanPoint[] | null {
  const raw = element.polygon
  if (!Array.isArray(raw) || raw.length < 3) {
    return null
  }
  const points: PlanPoint[] = []
  for (const item of raw) {
    if (item == null || typeof item !== 'object') {
      return null
    }
    const point = item as Record<string, unknown>
    if (typeof point['x'] !== 'number' || typeof point['y'] !== 'number') {
      return null
    }
    points.push({ x: point['x'], y: point['y'] })
  }
  return points
}

function bindingPointId(element: GraphicElement): string | null {
  const binding = (element.bindings ?? []).find(
    (item) => (item.property ?? 'value') === 'value' && item.pointId != null,
  )
  return binding?.pointId ?? null
}

function numberOr(raw: unknown, fallback: number): number {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : fallback
}
