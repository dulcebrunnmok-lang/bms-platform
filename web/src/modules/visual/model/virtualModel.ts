/**
 * 可视化大屏的虚拟楼栋数据。
 *
 * <p>真实空间树通常只有少量楼层与房间，也没有房间多边形/设备坐标，3D 与 2.5D 场景会显得单薄。
 * 这里按「层 → 房间 → 设备 → 点位」生成一套结构稳定（种子固定）、数值随时间波动的演示数据，
 * 用于展示建模与联动效果；页面会明确标注「演示数据」，真实数据通过开关切回。
 */
export interface VirtualPoint {
  id: string
  name: string
  unit: string
  valueType: 'ANALOG' | 'DIGITAL'
  base: number
  amplitude: number
  seed: number
}

export interface VirtualDevice {
  id: string
  code: string
  name: string
  type: string
  /** 房间内归一化坐标（0~1），用于 2.5D 场景摆放设备。 */
  planX: number
  planY: number
  points: VirtualPoint[]
}

export interface VirtualRoom {
  id: string
  code: string
  name: string
  usageType: string
  areaM2: number
  x: number
  y: number
  width: number
  height: number
  devices: VirtualDevice[]
}

export interface VirtualFloor {
  id: string
  code: string
  name: string
  floorNo: number
  areaM2: number
  rooms: VirtualRoom[]
}

interface RoomSeed {
  name: string
  code: string
  usageType: string
  area: number
}

interface FloorSeed {
  floorNo: number
  name: string
  rooms: RoomSeed[]
}

const FLOOR_SEEDS: FloorSeed[] = [
  {
    floorNo: 1,
    name: '首层大堂',
    rooms: [
      { name: '大堂接待', code: 'R101', usageType: 'PUBLIC', area: 260 },
      { name: '会议室 101', code: 'R102', usageType: 'MEETING', area: 120 },
      { name: '物业办公室', code: 'R103', usageType: 'OFFICE', area: 90 },
      { name: '消防控制室', code: 'R104', usageType: 'DATA_CENTER', area: 60 },
      { name: '咖啡吧', code: 'R105', usageType: 'PUBLIC', area: 80 },
    ],
  },
  {
    floorNo: 2,
    name: '二层办公',
    rooms: [
      { name: '开放办公区 201', code: 'R201', usageType: 'OFFICE', area: 320 },
      { name: '开放办公区 202', code: 'R202', usageType: 'OFFICE', area: 260 },
      { name: '会议室 203', code: 'R203', usageType: 'MEETING', area: 90 },
      { name: '经理室 204', code: 'R204', usageType: 'OFFICE', area: 60 },
      { name: '打印区 205', code: 'R205', usageType: 'STORAGE', area: 40 },
    ],
  },
  {
    floorNo: 3,
    name: '三层办公',
    rooms: [
      { name: '开放办公区 301', code: 'R301', usageType: 'OFFICE', area: 300 },
      { name: '开放办公区 302', code: 'R302', usageType: 'OFFICE', area: 240 },
      { name: '会议室 303', code: 'R303', usageType: 'MEETING', area: 100 },
      { name: '档案室 304', code: 'R304', usageType: 'STORAGE', area: 60 },
    ],
  },
  {
    floorNo: 4,
    name: '四层会议',
    rooms: [
      { name: '大会议室 401', code: 'R401', usageType: 'MEETING', area: 220 },
      { name: '培训室 402', code: 'R402', usageType: 'MEETING', area: 160 },
      { name: '洽谈室 403', code: 'R403', usageType: 'MEETING', area: 60 },
      { name: '茶歇区 404', code: 'R404', usageType: 'PUBLIC', area: 70 },
    ],
  },
  {
    floorNo: 5,
    name: '五层研发',
    rooms: [
      { name: '研发办公区 501', code: 'R501', usageType: 'OFFICE', area: 300 },
      { name: '实验室 502', code: 'R502', usageType: 'LAB', area: 150 },
      { name: '设备间 503', code: 'R503', usageType: 'STORAGE', area: 50 },
      { name: '评审室 504', code: 'R504', usageType: 'MEETING', area: 80 },
    ],
  },
  {
    floorNo: 6,
    name: '六层数据机房',
    rooms: [
      { name: '数据机房 601', code: 'R601', usageType: 'DATA_CENTER', area: 220 },
      { name: 'UPS 间 602', code: 'R602', usageType: 'DATA_CENTER', area: 60 },
      { name: '网络间 603', code: 'R603', usageType: 'DATA_CENTER', area: 50 },
      { name: '运维办公 604', code: 'R604', usageType: 'OFFICE', area: 120 },
    ],
  },
  {
    floorNo: 7,
    name: '七层实验',
    rooms: [
      { name: '办公区 701', code: 'R701', usageType: 'OFFICE', area: 280 },
      { name: '实验室 702', code: 'R702', usageType: 'LAB', area: 140 },
      { name: '样品间 703', code: 'R703', usageType: 'STORAGE', area: 60 },
    ],
  },
  {
    floorNo: 8,
    name: '八层行政',
    rooms: [
      { name: '高管办公 801', code: 'R801', usageType: 'OFFICE', area: 200 },
      { name: '董事会议室 802', code: 'R802', usageType: 'MEETING', area: 140 },
      { name: '行政前台 803', code: 'R803', usageType: 'PUBLIC', area: 90 },
    ],
  },
]

const DEVICE_TYPES: Record<string, string[]> = {
  OFFICE: ['ahu', 'fcu', 'vav'],
  MEETING: ['ahu', 'fcu'],
  DATA_CENTER: ['pump', 'ups', 'ahu'],
  LAB: ['pump', 'ahu', 'fcu'],
  STORAGE: ['fcu'],
  PUBLIC: ['ahu', 'fcu'],
}

const DEVICE_LABELS: Record<string, string> = {
  ahu: '空调箱',
  fcu: '风机盘管',
  vav: '变风量末端',
  pump: '冷冻水泵',
  ups: 'UPS 电源',
}

const METER_LABEL = '计量表'

export const VIRTUAL_BUILDING: VirtualFloor[] = buildBuilding()

function buildBuilding(): VirtualFloor[] {
  return FLOOR_SEEDS.map((seed) => buildFloor(seed))
}

function buildFloor(seed: FloorSeed): VirtualFloor {
  const floorId = `vf-${seed.floorNo}`
  const rooms = layoutFloor(seed.rooms)
  const areaM2 = seed.rooms.reduce((sum, room) => sum + room.area, 0)
  return {
    id: floorId,
    code: `VF-${seed.floorNo}F`,
    name: `${seed.floorNo}F ${seed.name}`,
    floorNo: seed.floorNo,
    areaM2,
    rooms: rooms.map((rect, roomIndex) => {
      const roomSeed = seed.rooms[roomIndex]
      const roomId = `${floorId}-r${roomIndex + 1}`
      return {
        id: roomId,
        code: roomSeed.code,
        name: roomSeed.name,
        usageType: roomSeed.usageType,
        areaM2: roomSeed.area,
        x: rect.x,
        y: rect.y,
        width: rect.width,
        height: rect.height,
        devices: buildDevices(roomId, roomSeed, floorId, roomIndex),
      }
    }),
  }
}

interface Rect {
  x: number
  y: number
  width: number
  height: number
}

/** 中间走廊 + 上下两排房间：比纯切分更像真实楼层平面。 */
function layoutFloor(rooms: RoomSeed[]): Rect[] {
  const topCount = Math.ceil(rooms.length / 2)
  const top = rooms.slice(0, topCount)
  const bottom = rooms.slice(topCount)
  const rects: Rect[] = new Array(rooms.length)
  fillRow(top, 0, 0.42, rects, 0)
  fillRow(bottom, 0.58, 0.42, rects, topCount)
  return rects
}

function fillRow(list: RoomSeed[], y: number, height: number, out: Rect[], offset: number): void {
  if (list.length === 0) {
    return
  }
  const total = list.reduce((sum, room) => sum + room.area, 0)
  let cursor = 0.015
  const usable = 0.97
  list.forEach((room, index) => {
    const ratio = total === 0 ? 1 / list.length : room.area / total
    const width = Math.max(0.12, usable * ratio - 0.012)
    out[offset + index] = { x: cursor, y, width, height: height - 0.02 }
    cursor += usable * ratio
  })
}

function buildDevices(
  roomId: string,
  room: RoomSeed,
  floorId: string,
  roomIndex: number,
): VirtualDevice[] {
  const types = DEVICE_TYPES[room.usageType] ?? DEVICE_TYPES.OFFICE
  const count = Math.max(1, Math.min(4, Math.round(room.area / 110)))
  const devices: VirtualDevice[] = []
  for (let index = 0; index < count; index += 1) {
    const type = types[index % types.length]
    const deviceId = `${roomId}-d${index + 1}`
    const label = DEVICE_LABELS[type] ?? '设备'
    devices.push({
      id: deviceId,
      code: `${room.code}-${label}-${index + 1}`,
      name: `${label} ${room.code}-${index + 1}`,
      type,
      planX: 0.24 + (index % 2) * 0.42,
      planY: 0.28 + Math.floor(index / 2) * 0.34,
      points: buildPoints(deviceId, type, floorId, roomIndex, index),
    })
  }
  return devices
}

function buildPoints(
  deviceId: string,
  type: string,
  floorId: string,
  roomIndex: number,
  deviceIndex: number,
): VirtualPoint[] {
  const seedBase = (floorId.length * 13 + roomIndex * 7 + deviceIndex * 3) / 10
  const points: VirtualPoint[] = [
    {
      id: `${deviceId}-temp`,
      name: '送风温度',
      unit: '℃',
      valueType: 'ANALOG',
      base: type === 'ahu' ? 18 : 23,
      amplitude: 2.4,
      seed: seedBase,
    },
    {
      id: `${deviceId}-hum`,
      name: '回风湿度',
      unit: '%RH',
      valueType: 'ANALOG',
      base: 52,
      amplitude: 7,
      seed: seedBase + 0.37,
    },
    {
      id: `${deviceId}-status`,
      name: '运行状态',
      unit: '',
      valueType: 'DIGITAL',
      base: 1,
      amplitude: 1,
      seed: seedBase + 0.71,
    },
  ]
  if (type === 'pump' || type === 'ups') {
    points.push({
      id: `${deviceId}-flow`,
      name: type === 'pump' ? '瞬时流量' : '输出功率',
      unit: type === 'pump' ? 'm³/h' : 'kW',
      valueType: 'ANALOG',
      base: type === 'pump' ? 46 : 32,
      amplitude: type === 'pump' ? 8 : 5,
      seed: seedBase + 1.13,
    })
  }
  if (deviceIndex === 0) {
    points.push({
      id: `${deviceId}-meter`,
      name: '累计电量',
      unit: 'kWh',
      valueType: 'ANALOG',
      base: 1280 + roomIndex * 260,
      amplitude: 12,
      seed: seedBase + 1.51,
    })
  }
  points.push({
    id: `${deviceId}-meter-code`,
    name: METER_LABEL,
    unit: '',
    valueType: 'DIGITAL',
    base: 1,
    amplitude: 1,
    seed: seedBase + 1.9,
  })
  return points
}

/** 数值随时间缓慢波动，让大屏看起来在实时刷新。 */
export function virtualPointValue(point: VirtualPoint, tick: number): number {
  if (point.valueType === 'DIGITAL') {
    return Math.sin((tick + point.seed * 9) / 9) > -0.55 ? 1 : 0
  }
  const wave = Math.sin((tick + point.seed * 12) / 6)
  return point.base + wave * point.amplitude
}

export function virtualPointText(point: VirtualPoint, tick: number): string {
  const value = virtualPointValue(point, tick)
  if (point.valueType === 'DIGITAL') {
    return value > 0 ? '运行' : '停止'
  }
  return `${value.toFixed(1)}${point.unit}`
}

/** 演示告警：挂在具体设备上，用于验证告警楼层染色与联动。 */
export interface VirtualAlarm {
  id: string
  level: number
  title: string
  triggeredAt: string
  occurrenceCount: number
  floorId: string
  deviceId: string
}

function recentTime(minutesAgo: number): string {
  const date = new Date(Date.now() - minutesAgo * 60_000)
  return date.toISOString()
}

export const VIRTUAL_ALARMS: VirtualAlarm[] = [
  {
    id: 'demo-alarm-1',
    level: 1,
    title: '数据机房 601 · 精密空调送风温度过高',
    triggeredAt: recentTime(9),
    occurrenceCount: 3,
    floorId: 'vf-6',
    deviceId: 'vf-6-r1-d1',
  },
  {
    id: 'demo-alarm-2',
    level: 2,
    title: '四层会议 401 · 空调箱过滤器压差报警',
    triggeredAt: recentTime(26),
    occurrenceCount: 1,
    floorId: 'vf-4',
    deviceId: 'vf-4-r1-d1',
  },
  {
    id: 'demo-alarm-3',
    level: 3,
    title: '三层办公 301 · 风机盘管通讯超时',
    triggeredAt: recentTime(58),
    occurrenceCount: 2,
    floorId: 'vf-3',
    deviceId: 'vf-3-r1-d2',
  },
]
