import type { SpaceNode } from '@/api/assets'

/** 楼层内的房间（含归一化布局，1 表示楼层满宽）。 */
export interface FloorRoom {
  id: string
  code: string
  name: string
  usageType: string | null
  areaM2: number
  /** 归一化布局：左上角与宽高，取值 0~1，原点在楼层平面左上角。 */
  x: number
  y: number
  width: number
  height: number
}

export interface FloorModel {
  id: string
  code: string
  name: string
  floorNo: number
  /** 楼层空间面积（房间面积之和，未知时为 0）。 */
  areaM2: number
  rooms: FloorRoom[]
  /** 该楼层子树下的全部空间 ID（含自身），用于聚合设备、点位与告警。 */
  spaceIds: string[]
}

export interface FloorStats {
  equipCount: number
  pointCount: number
  alarmCount: number
  /** 该楼层最高告警等级（1 紧急 … 4 提示），无告警为 0。 */
  alarmLevel: number
  areaM2: number
  roomCount: number
}

interface Rect {
  x: number
  y: number
  width: number
  height: number
}

const MIN_WEIGHT = 1

/**
 * 按面积把房间铺满楼层平面（二叉切分），面积大的房间分到更大块。
 *
 * <p>结果与房间一一对应，顺序保持一致；无面积数据时按等分处理。
 */
export function layoutRooms(rooms: FloorRoom[]): FloorRoom[] {
  if (rooms.length === 0) {
    return []
  }
  const weights = rooms.map((room) => Math.max(MIN_WEIGHT, room.areaM2 > 0 ? room.areaM2 : 60))
  const rects: Rect[] = new Array(rooms.length)
  const items = weights
    .map((weight, index) => ({ index, weight }))
    .sort((left, right) => right.weight - left.weight)
  split(items, { x: 0, y: 0, width: 1, height: 1 }, rects)
  return rooms.map((room, index) => {
    const rect = rects[index] ?? { x: 0, y: 0, width: 1, height: 1 }
    return {
      ...room,
      x: round(rect.x),
      y: round(rect.y),
      width: round(rect.width),
      height: round(rect.height),
    }
  })
}

function split(items: { index: number; weight: number }[], rect: Rect, out: Rect[]): void {
  if (items.length === 0) {
    return
  }
  if (items.length === 1) {
    out[items[0].index] = rect
    return
  }
  const total = items.reduce((sum, item) => sum + item.weight, 0)
  let acc = 0
  let cursor = 1
  for (let index = 0; index < items.length - 1; index += 1) {
    acc += items[index].weight
    cursor = index + 1
    if (acc >= total / 2) {
      break
    }
  }
  const ratio = total === 0 ? 1 / items.length : acc / total
  if (rect.width >= rect.height) {
    const leftWidth = rect.width * ratio
    split(items.slice(0, cursor), { ...rect, width: leftWidth }, out)
    split(
      items.slice(cursor),
      { x: rect.x + leftWidth, y: rect.y, width: rect.width - leftWidth, height: rect.height },
      out,
    )
    return
  }
  const topHeight = rect.height * ratio
  split(items.slice(0, cursor), { ...rect, height: topHeight }, out)
  split(
    items.slice(cursor),
    { x: rect.x, y: rect.y + topHeight, width: rect.width, height: rect.height - topHeight },
    out,
  )
}

function round(value: number): number {
  return Number(value.toFixed(4))
}

/** 从空间树提取楼层（从下到上排序），房间按面积铺排。 */
export function collectFloors(tree: SpaceNode[]): FloorModel[] {
  const floors: FloorModel[] = []
  const walk = (nodes: SpaceNode[]): void => {
    for (const node of nodes) {
      if (node.type === 'FLOOR') {
        floors.push(toFloor(node))
      }
      if (node.children != null && node.children.length > 0) {
        walk(node.children)
      }
    }
  }
  walk(tree)
  return floors.sort((left, right) => left.floorNo - right.floorNo)
}

function toFloor(node: SpaceNode): FloorModel {
  const rooms: FloorRoom[] = []
  const spaceIds: string[] = [node.id]
  const walk = (current: SpaceNode): void => {
    for (const child of current.children ?? []) {
      spaceIds.push(child.id)
      if (child.type === 'ROOM' || child.type === 'ZONE') {
        rooms.push({
          id: child.id,
          code: child.code,
          name: child.name,
          usageType: child.usageType ?? null,
          areaM2: child.areaM2 ?? 0,
          x: 0,
          y: 0,
          width: 1,
          height: 1,
        })
      }
      walk(child)
    }
  }
  walk(node)
  const areaM2 = rooms.reduce((sum, room) => sum + room.areaM2, 0)
  return {
    id: node.id,
    code: node.code,
    name: node.name,
    floorNo: node.floorNo ?? 0,
    areaM2,
    rooms: layoutRooms(rooms),
    spaceIds,
  }
}

/** 2.5D 场景中的设备标记。 */
export interface IsoDevice {
  id: string
  name: string
  value: string
  tone: 'ok' | 'warn' | 'alarm' | 'off'
  /** 房间内归一化坐标（0~1）；缺省时按房间宽度自动排布。 */
  planX?: number
  planY?: number
}

/** 2.5D 场景中的房间体块。 */
export interface IsoRoom {
  id: string
  name: string
  areaM2: number
  usageText: string
  color: string
  alarm: boolean
  /** 归一化布局（0~1），与 3D 楼栋共用同一套切分结果。 */
  x: number
  y: number
  width: number
  height: number
  devices: IsoDevice[]
}

/** 房间用途配色（与 3D、2.5D 场景保持一致）。 */
export const USAGE_COLORS: Record<string, string> = {
  OFFICE: '#38bdf8',
  MEETING: '#fbbf24',
  DATA_CENTER: '#a78bfa',
  STORAGE: '#34d399',
  CORRIDOR: '#94a3b8',
  LAB: '#f472b6',
  PUBLIC: '#22d3ee',
  DEFAULT: '#64748b',
}

export function usageColor(usageType: string | null): string {
  if (usageType == null) {
    return USAGE_COLORS.DEFAULT
  }
  return USAGE_COLORS[usageType] ?? USAGE_COLORS.DEFAULT
}

export const USAGE_LABELS: Record<string, string> = {
  OFFICE: '办公',
  MEETING: '会议',
  DATA_CENTER: '机房',
  STORAGE: '库房',
  CORRIDOR: '走廊',
  LAB: '实验室',
  PUBLIC: '公共',
}

export function usageLabel(usageType: string | null): string {
  if (usageType == null) {
    return '未分类'
  }
  return USAGE_LABELS[usageType] ?? usageType
}
