<template>
  <div class="bm">
    <div ref="hostEl" class="bm-canvas"></div>

    <div class="bm-labels">
      <button
        v-for="item in labels"
        :key="item.id"
        type="button"
        class="bm-label"
        :class="{ active: item.id === selectedId, alarm: item.alarm, compact }"
        :style="{ left: `${item.x}px`, top: `${item.y}px` }"
        @click="select(item.id)"
      >
        <span class="bm-label-title">{{ item.title }}</span>
        <span class="bm-label-meta">{{ item.meta }}</span>
      </button>
    </div>

    <p v-if="floors.length === 0" class="bm-empty">
      尚未配置楼层：到「资产与点位 → 空间树」新增建筑与楼层节点后即可生成 3D 楼栋
    </p>

    <p class="bm-hint">拖拽旋转 · 滚轮缩放 · 点击楼层</p>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as THREE from 'three'
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'

import type { FloorModel, FloorStats } from '../model/buildingModel'
import { usageColor } from '../model/buildingModel'

const props = defineProps<{
  floors: FloorModel[]
  selectedId: string | null
  stats: Record<string, FloorStats>
  autoRotate?: boolean
  /** 是否绘制电梯井与楼梯核心筒（虚拟楼栋的走廊中部预留了核心筒空间）。 */
  showCore?: boolean
}>()

const emit = defineEmits<{ (event: 'select', id: string): void }>()

/** 楼栋体量：宽 / 进深 / 层高 / 楼板厚度（世界坐标单位，1 单位约等于 1 米）。 */
const BUILDING_W = 26

const BUILDING_D = 18

const FLOOR_H = 3.6

const SLAB = 0.36

interface LabelItem {
  id: string
  title: string
  meta: string
  alarm: boolean
  x: number
  y: number
  anchor: THREE.Vector3
}

/** 每层需要随选中/告警刷新外观的部件。 */
interface FloorVisual {
  id: string
  slab: THREE.Mesh
  rooms: THREE.Mesh[]
  edges: THREE.LineSegments[]
  caps: THREE.Mesh[]
  glow: THREE.Mesh
  light: THREE.PointLight
  baseY: number
}

/** 告警等级配色：1 紧急 / 2 重要 / 3 次要 / 4 提示。 */
const LEVEL_COLORS: Record<number, number> = {
  1: 0xef4444,
  2: 0xf59e0b,
  3: 0x38bdf8,
  4: 0x94a3b8,
}

const hostEl = ref<HTMLDivElement | null>(null)

const labels = ref<LabelItem[]>([])

/** 楼层较多时标签压缩为单行，避免互相重叠。 */
const compact = computed(() => props.floors.length > 5)

let renderer: THREE.WebGLRenderer | null = null

let scene: THREE.Scene | null = null

let camera: THREE.PerspectiveCamera | null = null

let controls: OrbitControls | null = null

let raycaster: THREE.Raycaster | null = null

let observer: ResizeObserver | null = null

let frameHandle: number | null = null

let clock: THREE.Clock | null = null

let pickables: THREE.Mesh[] = []

let visuals: FloorVisual[] = []

/** 楼层告警光晕共用的径向渐变贴图（白色，按材质颜色着色）。 */
let glowTexture: THREE.CanvasTexture | null = null

/** 生成柔和的环形径向渐变：中心透明、外沿渐隐，避免硬边光环。 */
function ensureGlowTexture(): THREE.CanvasTexture {
  if (glowTexture != null) {
    return glowTexture
  }
  const size = 256
  const canvas = document.createElement('canvas')
  canvas.width = size
  canvas.height = size
  const context = canvas.getContext('2d')
  if (context != null) {
    const half = size / 2
    const gradient = context.createRadialGradient(half, half, half * 0.32, half, half, half)
    gradient.addColorStop(0, 'rgba(255,255,255,0)')
    gradient.addColorStop(0.5, 'rgba(255,255,255,0.06)')
    gradient.addColorStop(0.74, 'rgba(255,255,255,0.34)')
    gradient.addColorStop(0.84, 'rgba(255,255,255,0.2)')
    gradient.addColorStop(1, 'rgba(255,255,255,0)')
    context.fillStyle = gradient
    context.fillRect(0, 0, size, size)
  }
  const texture = new THREE.CanvasTexture(canvas)
  texture.colorSpace = THREE.SRGBColorSpace
  texture.needsUpdate = true
  glowTexture = texture
  return texture
}

const pointer = new THREE.Vector2()

onMounted(() => {
  buildScene()
  rebuild()
  animate()
})

onBeforeUnmount(() => {
  disposeScene()
})

watch(
  () => props.floors,
  () => rebuild(),
  { deep: true },
)

watch(
  () => props.selectedId,
  () => applyStyles(),
)

watch(
  () => props.stats,
  () => applyStyles(),
  { deep: true },
)

watch(
  () => props.autoRotate,
  (value) => {
    if (controls != null) {
      controls.autoRotate = value === true
    }
  },
)

function buildScene(): void {
  const host = hostEl.value
  if (host == null) {
    return
  }
  const width = Math.max(1, host.clientWidth)
  const height = Math.max(1, host.clientHeight)

  // 路由往返时清掉残留画布，避免同一容器复用不同类型的 2D 上下文
  for (const node of [...host.querySelectorAll('canvas')]) {
    node.remove()
  }

  scene = new THREE.Scene()
  scene.fog = new THREE.Fog(0x0a1424, 120, 260)

  camera = new THREE.PerspectiveCamera(42, width / height, 0.1, 600)

  try {
    renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
  } catch {
    renderer = null
    return
  }
  renderer.setPixelRatio(Math.min(2, window.devicePixelRatio))
  renderer.setSize(width, height)
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.1
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  host.appendChild(renderer.domElement)

  // 室内环境贴图：玻璃幕墙与金属构件产生真实反射
  const pmrem = new THREE.PMREMGenerator(renderer)
  const roomEnvironment = new RoomEnvironment()
  scene.environment = pmrem.fromScene(roomEnvironment, 0.04).texture
  roomEnvironment.dispose()
  pmrem.dispose()

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.enablePan = false
  controls.minDistance = 12
  controls.maxDistance = 140
  controls.maxPolarAngle = Math.PI * 0.48
  controls.minPolarAngle = Math.PI * 0.1
  controls.autoRotateSpeed = 0.55
  controls.autoRotate = props.autoRotate === true

  raycaster = new THREE.Raycaster()
  clock = new THREE.Clock()

  scene.add(createLights())
  scene.add(createGround())

  renderer.domElement.addEventListener('pointerdown', onPointerDown)

  observer = new ResizeObserver(() => resize())
  observer.observe(host)
}

function createLights(): THREE.Group {
  const group = new THREE.Group()
  group.add(new THREE.HemisphereLight(0x9fd6ff, 0x06101d, 0.85))

  const key = new THREE.DirectionalLight(0xffffff, 2.6)
  key.position.set(24, 40, 26)
  key.castShadow = true
  key.shadow.mapSize.set(2048, 2048)
  key.shadow.camera.near = 1
  key.shadow.camera.far = 160
  key.shadow.camera.left = -40
  key.shadow.camera.right = 40
  key.shadow.camera.top = 50
  key.shadow.camera.bottom = -20
  key.shadow.bias = -0.0006
  group.add(key)

  const fill = new THREE.DirectionalLight(0x38bdf8, 1.1)
  fill.position.set(-28, 16, -20)
  group.add(fill)

  const rim = new THREE.PointLight(0x22d3ee, 30, 60)
  rim.position.set(0, 8, 20)
  group.add(rim)
  return group
}

function createGround(): THREE.Group {
  const group = new THREE.Group()

  const platform = new THREE.Mesh(
    new THREE.CylinderGeometry(34, 35, 0.6, 64),
    new THREE.MeshStandardMaterial({ color: 0x081422, roughness: 0.92, metalness: 0.15 }),
  )
  platform.position.y = -0.32
  platform.receiveShadow = true
  group.add(platform)

  const ring = new THREE.Mesh(
    new THREE.RingGeometry(33.2, 34.2, 64),
    new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.3 }),
  )
  ring.rotation.x = -Math.PI / 2
  ring.position.y = 0.02
  group.add(ring)

  const grid = new THREE.GridHelper(68, 34, 0x1d3a5f, 0x112a41)
  const gridMaterial = grid.material as THREE.Material
  gridMaterial.transparent = true
  gridMaterial.opacity = 0.4
  grid.position.y = 0.01
  group.add(grid)
  return group
}

/** 重建整个楼栋模型（楼层或房间变化时调用）。 */
function rebuild(): void {
  if (scene == null) {
    return
  }
  for (const child of [...scene.children]) {
    if (child.userData.building === true) {
      scene.remove(child)
      disposeObject(child)
    }
  }
  pickables = []
  visuals = []
  labels.value = []

  const group = new THREE.Group()
  group.userData.building = true

  const floors = props.floors
  floors.forEach((floor, index) => {
    group.add(buildFloorGroup(floor, index))
  })
  if (floors.length > 0) {
    group.add(buildPodium())
    if (props.showCore === true) {
      group.add(buildCore(floors.length))
    }
    group.add(buildRoof(floors.length))
    fitCamera(floors.length)
  }
  scene.add(group)
  applyStyles()
}

function buildFloorGroup(floor: FloorModel, index: number): THREE.Group {
  const group = new THREE.Group()
  group.userData.building = true
  const baseY = index * FLOOR_H

  const slab = new THREE.Mesh(
    new THREE.BoxGeometry(BUILDING_W, SLAB, BUILDING_D),
    new THREE.MeshStandardMaterial({
      color: 0x102432,
      roughness: 0.6,
      metalness: 0.35,
      emissive: new THREE.Color(0x0b3b52),
      emissiveIntensity: 0.4,
    }),
  )
  slab.position.y = baseY + SLAB / 2
  slab.castShadow = true
  slab.receiveShadow = true
  slab.userData.floorId = floor.id
  group.add(slab)
  pickables.push(slab)

  group.add(buildFloorFrame(baseY))

  const rooms: THREE.Mesh[] = []
  const edges: THREE.LineSegments[] = []
  const caps: THREE.Mesh[] = []
  const roomH = FLOOR_H - SLAB - 0.5
  for (const room of floor.rooms) {
    const roomW = Math.max(1.2, room.width * (BUILDING_W - 1.8) - 0.35)
    const roomD = Math.max(1.2, room.height * (BUILDING_D - 1.8) - 0.35)
    const centerX = (room.x + room.width / 2) * (BUILDING_W - 1.8) - (BUILDING_W - 1.8) / 2
    const centerZ = (room.y + room.height / 2) * (BUILDING_D - 1.8) - (BUILDING_D - 1.8) / 2
    const color = new THREE.Color(usageColor(room.usageType))

    const body = new THREE.Mesh(
      new THREE.BoxGeometry(roomW, roomH, roomD),
      new THREE.MeshStandardMaterial({
        color: color.clone().multiplyScalar(0.42),
        roughness: 0.55,
        metalness: 0.25,
        emissive: color.clone().multiplyScalar(0.55),
        emissiveIntensity: 0.18,
      }),
    )
    body.position.set(centerX, baseY + SLAB + roomH / 2, centerZ)
    body.castShadow = true
    body.receiveShadow = true
    body.userData.floorId = floor.id
    group.add(body)
    rooms.push(body)
    pickables.push(body)

    const outline = new THREE.LineSegments(
      new THREE.EdgesGeometry(body.geometry),
      new THREE.LineBasicMaterial({ color, transparent: true, opacity: 0.55 }),
    )
    outline.position.copy(body.position)
    group.add(outline)
    edges.push(outline)

    const cap = new THREE.Mesh(
      new THREE.BoxGeometry(roomW * 0.99, 0.08, roomD * 0.99),
      new THREE.MeshStandardMaterial({
        color: color,
        transparent: true,
        opacity: 0.32,
        emissive: color,
        emissiveIntensity: 0.4,
        roughness: 0.4,
      }),
    )
    cap.position.set(centerX, baseY + SLAB + roomH + 0.04, centerZ)
    group.add(cap)
    caps.push(cap)

    group.add(
      buildRoomOpenings(room, {
        centerX,
        centerZ,
        width: roomW,
        depth: roomD,
        height: roomH,
        baseY: baseY + SLAB,
      }),
    )
  }

  if (index === 0) {
    group.add(buildEntrance())
  }

  // 告警光晕：径向渐变贴图 + 楼层点光，按告警等级着色
  const glow = new THREE.Mesh(
    new THREE.PlaneGeometry(45, 45),
    new THREE.MeshBasicMaterial({
      map: ensureGlowTexture(),
      color: 0xef4444,
      transparent: true,
      opacity: 0,
      side: THREE.DoubleSide,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
    }),
  )
  glow.rotation.x = -Math.PI / 2
  glow.position.y = baseY + SLAB + 0.06
  group.add(glow)

  const light = new THREE.PointLight(0xef4444, 0, 34)
  light.position.set(0, baseY + FLOOR_H * 0.7, 0)
  group.add(light)

  visuals.push({ id: floor.id, slab, rooms, edges, caps, glow, light, baseY })
  labels.value.push({
    id: floor.id,
    title: floor.floorNo > 0 ? `${floor.floorNo}F` : floor.name,
    meta: labelMeta(floor.id),
    alarm: (props.stats[floor.id]?.alarmCount ?? 0) > 0,
    x: 0,
    y: 0,
    anchor: new THREE.Vector3(
      BUILDING_W / 2 - 2,
      baseY + FLOOR_H / 2,
      BUILDING_D / 2 + 1.4,
    ),
  })
  return group
}

function labelMeta(floorId: string): string {
  const stat = props.stats[floorId]
  if (stat == null) {
    return '暂无数据'
  }
  const parts = [`${stat.equipCount} 设备`, `${stat.pointCount} 点位`]
  if (stat.alarmCount > 0) {
    parts.push(`${stat.alarmCount} 告警`)
  }
  return parts.join(' · ')
}

/** 楼层四角的竖向立柱与外围横梁，勾勒建筑骨架。 */
function buildFloorFrame(baseY: number): THREE.Group {
  const group = new THREE.Group()
  const halfW = (BUILDING_W - 1.8) / 2
  const halfD = (BUILDING_D - 1.8) / 2
  const columnMaterial = new THREE.MeshStandardMaterial({
    color: 0x2b4a63,
    metalness: 0.75,
    roughness: 0.3,
    emissive: new THREE.Color(0x0e7490),
    emissiveIntensity: 0.25,
  })
  for (const x of [-halfW, halfW]) {
    for (const z of [-halfD, halfD]) {
      const column = new THREE.Mesh(new THREE.BoxGeometry(0.42, FLOOR_H - SLAB, 0.42), columnMaterial)
      column.position.set(x, baseY + SLAB + (FLOOR_H - SLAB) / 2, z)
      column.castShadow = true
      group.add(column)
    }
  }

  const beamMaterial = new THREE.MeshStandardMaterial({
    color: 0x1e3a52,
    metalness: 0.7,
    roughness: 0.35,
  })
  const beams: [number, number, number, number][] = [
    [0, -halfD, BUILDING_W - 1.8, 0.3],
    [0, halfD, BUILDING_W - 1.8, 0.3],
  ]
  for (const [x, z, w, d] of beams) {
    const beam = new THREE.Mesh(new THREE.BoxGeometry(w, 0.3, d), beamMaterial)
    beam.position.set(x, baseY + FLOOR_H - 0.15, z)
    group.add(beam)
  }
  for (const x of [-halfW, halfW]) {
    const beam = new THREE.Mesh(new THREE.BoxGeometry(0.3, 0.3, BUILDING_D - 1.8), beamMaterial)
    beam.position.set(x, baseY + FLOOR_H - 0.15, 0)
    group.add(beam)
  }
  return group
}

/** 房间门窗：外立面开窗，走廊侧开门，用发光面片表现开口。 */
function buildRoomOpenings(
  room: FloorModel['rooms'][number],
  box: { centerX: number; centerZ: number; width: number; depth: number; height: number; baseY: number },
): THREE.Group {
  const group = new THREE.Group()
  const windowMaterial = new THREE.MeshStandardMaterial({
    color: 0x0a2233,
    emissive: new THREE.Color(0x7dd3fc),
    emissiveIntensity: 0.95,
    roughness: 0.15,
    metalness: 0.45,
  })
  const doorMaterial = new THREE.MeshStandardMaterial({
    color: 0x071019,
    emissive: new THREE.Color(0xfbbf24),
    emissiveIntensity: 0.45,
    roughness: 0.7,
  })
  const curtainMaterial = new THREE.MeshStandardMaterial({
    color: 0xa8dcff,
    transparent: true,
    opacity: 0.16,
    metalness: 0.95,
    roughness: 0.06,
    envMapIntensity: 1.6,
    side: THREE.DoubleSide,
    depthWrite: false,
  })

  const faces: { axis: 'x' | 'z'; sign: 1 | -1 }[] = []
  if (room.y <= 0.02) {
    faces.push({ axis: 'z', sign: -1 })
  }
  if (room.y + room.height >= 0.98) {
    faces.push({ axis: 'z', sign: 1 })
  }
  if (room.x <= 0.02) {
    faces.push({ axis: 'x', sign: -1 })
  }
  if (room.x + room.width >= 0.98) {
    faces.push({ axis: 'x', sign: 1 })
  }

  for (const face of faces) {
    const span = face.axis === 'z' ? box.width : box.depth
    const count = Math.max(2, Math.min(4, Math.round(span / 3)))
    for (let index = 0; index < count; index += 1) {
      const offset = ((index + 0.5) / count - 0.5) * (span - 1.4)
      const window = new THREE.Mesh(new THREE.PlaneGeometry(1.5, 1.15), windowMaterial)
      const y = box.baseY + box.height * 0.58
      if (face.axis === 'z') {
        window.position.set(box.centerX + offset, y, box.centerZ + face.sign * (box.depth / 2 + 0.03))
        window.rotation.y = face.sign > 0 ? 0 : Math.PI
      } else {
        window.position.set(box.centerX + face.sign * (box.width / 2 + 0.03), y, box.centerZ + offset)
        window.rotation.y = face.sign > 0 ? Math.PI / 2 : -Math.PI / 2
      }
      group.add(window)
    }

    // 整面玻璃幕墙（带环境反射），窗带嵌在其后
    const curtain = new THREE.Mesh(
      new THREE.PlaneGeometry(Math.max(0.8, span - 0.5), box.height * 0.82),
      curtainMaterial,
    )
    if (face.axis === 'z') {
      curtain.position.set(box.centerX, box.baseY + box.height * 0.55, box.centerZ + face.sign * (box.depth / 2 + 0.07))
      curtain.rotation.y = face.sign > 0 ? 0 : Math.PI
    } else {
      curtain.position.set(box.centerX + face.sign * (box.width / 2 + 0.07), box.baseY + box.height * 0.55, box.centerZ)
      curtain.rotation.y = face.sign > 0 ? Math.PI / 2 : -Math.PI / 2
    }
    group.add(curtain)
  }

  // 上排房间朝 +z 开走廊门，下排房间朝 -z
  const doorOnFront = room.y + room.height <= 0.55
  const door = new THREE.Mesh(new THREE.PlaneGeometry(1.15, box.height * 0.72), doorMaterial)
  door.position.set(
    box.centerX - box.width * 0.22,
    box.baseY + box.height * 0.36,
    box.centerZ + (doorOnFront ? box.depth / 2 + 0.04 : -box.depth / 2 - 0.04),
  )
  door.rotation.y = doorOnFront ? 0 : Math.PI
  group.add(door)
  return group
}

/** 电梯井 + 楼梯核心筒：贯通全楼，走廊中部预留位置。 */
function buildCore(floorCount: number): THREE.Group {
  const group = new THREE.Group()
  group.userData.building = true
  const height = floorCount * FLOOR_H
  const depth = 2.6
  const shaftW = 2.4
  const stairW = 2.2

  const wallMaterial = new THREE.MeshStandardMaterial({
    color: 0x18293a,
    roughness: 0.62,
    metalness: 0.35,
  })
  const shaft = new THREE.Mesh(new THREE.BoxGeometry(shaftW, height, depth), wallMaterial)
  shaft.position.set(-1.2, height / 2, 0)
  shaft.castShadow = true
  shaft.receiveShadow = true
  group.add(shaft)

  const stairMaterial = new THREE.MeshStandardMaterial({
    color: 0x1f3a4e,
    roughness: 0.55,
    metalness: 0.3,
    emissive: new THREE.Color(0x22d3ee),
    emissiveIntensity: 0.12,
  })
  const stair = new THREE.Mesh(new THREE.BoxGeometry(stairW, height, depth), stairMaterial)
  stair.position.set(1.2, height / 2, 0)
  stair.castShadow = true
  group.add(stair)

  const doorMaterial = new THREE.MeshStandardMaterial({
    color: 0x93a7bd,
    metalness: 0.95,
    roughness: 0.18,
    emissive: new THREE.Color(0x38bdf8),
    emissiveIntensity: 0.4,
  })
  for (let index = 0; index < floorCount; index += 1) {
    for (const offset of [-1.95, -0.45]) {
      const door = new THREE.Mesh(new THREE.PlaneGeometry(1.15, 2.2), doorMaterial)
      door.position.set(offset, index * FLOOR_H + SLAB + 1.1, depth / 2 + 0.03)
      group.add(door)
    }
    // 楼梯间每层一道竖向采光缝
    const slit = new THREE.Mesh(
      new THREE.PlaneGeometry(0.28, 1.4),
      new THREE.MeshStandardMaterial({
        color: 0x7dd3fc,
        emissive: new THREE.Color(0x7dd3fc),
        emissiveIntensity: 0.9,
        transparent: true,
        opacity: 0.8,
      }),
    )
    slit.position.set(1.2, index * FLOOR_H + SLAB + 1.6, depth / 2 + 0.03)
    group.add(slit)
  }

  const machineRoom = new THREE.Mesh(new THREE.BoxGeometry(shaftW + stairW + 0.6, 1.8, depth + 0.6), wallMaterial)
  machineRoom.position.set(0, height + 0.9, 0)
  machineRoom.castShadow = true
  group.add(machineRoom)

  const beacon = new THREE.Mesh(
    new THREE.SphereGeometry(0.22, 14, 14),
    new THREE.MeshStandardMaterial({
      color: 0x22d3ee,
      emissive: new THREE.Color(0x22d3ee),
      emissiveIntensity: 1.6,
    }),
  )
  beacon.position.set(0, height + 2.1, 0)
  group.add(beacon)
  return group
}

function buildEntrance(): THREE.Group {
  const group = new THREE.Group()
  const canopy = new THREE.Mesh(
    new THREE.BoxGeometry(9, 0.28, 5),
    new THREE.MeshStandardMaterial({ color: 0x1e293b, metalness: 0.7, roughness: 0.35 }),
  )
  canopy.position.set(0, FLOOR_H - 0.5, BUILDING_D / 2 + 2.2)
  canopy.castShadow = true
  group.add(canopy)

  const columnMaterial = new THREE.MeshStandardMaterial({
    color: 0x334155,
    metalness: 0.8,
    roughness: 0.3,
  })
  for (const x of [-4, 4]) {
    const column = new THREE.Mesh(new THREE.CylinderGeometry(0.22, 0.22, FLOOR_H - 0.8, 14), columnMaterial)
    column.position.set(x, (FLOOR_H - 0.8) / 2, BUILDING_D / 2 + 4.2)
    column.castShadow = true
    group.add(column)
  }
  return group
}

/** 基座：把楼栋托起，增加层次感。 */
function buildPodium(): THREE.Group {
  const group = new THREE.Group()
  const podium = new THREE.Mesh(
    new THREE.BoxGeometry(BUILDING_W + 4, 1.1, BUILDING_D + 4),
    new THREE.MeshStandardMaterial({ color: 0x0b1b2b, roughness: 0.85, metalness: 0.2 }),
  )
  podium.position.y = -0.55
  podium.receiveShadow = true
  group.add(podium)

  const edge = new THREE.LineSegments(
    new THREE.EdgesGeometry(podium.geometry),
    new THREE.LineBasicMaterial({ color: 0x2dd4bf, transparent: true, opacity: 0.45 }),
  )
  edge.position.copy(podium.position)
  group.add(edge)

  // 台阶
  const stepMaterial = new THREE.MeshStandardMaterial({ color: 0x16324a, roughness: 0.7, metalness: 0.3 })
  for (let index = 0; index < 3; index += 1) {
    const step = new THREE.Mesh(new THREE.BoxGeometry(12 - index * 1.6, 0.18, 1.1), stepMaterial)
    step.position.set(0, -0.15 + index * 0.18, BUILDING_D / 2 + 2.6 + index * 0.9)
    step.receiveShadow = true
    group.add(step)
  }

  // 绿化与庭院灯
  const hedgeMaterial = new THREE.MeshStandardMaterial({ color: 0x14532d, roughness: 0.95 })
  for (const [hx, hz] of [
    [-14, 7.5],
    [14, 7.5],
    [-14, -7.5],
    [14, -7.5],
  ]) {
    const hedge = new THREE.Mesh(new THREE.BoxGeometry(6, 0.7, 1.4), hedgeMaterial)
    hedge.position.set(hx, 0.35, hz)
    hedge.castShadow = true
    group.add(hedge)
  }

  const poleMaterial = new THREE.MeshStandardMaterial({ color: 0x334155, metalness: 0.8, roughness: 0.3 })
  const lampMaterial = new THREE.MeshStandardMaterial({
    color: 0xfff3c4,
    emissive: new THREE.Color(0xfde68a),
    emissiveIntensity: 1.4,
  })
  for (const [lx, lz] of [
    [-16, 12],
    [16, 12],
    [-16, -12],
    [16, -12],
  ]) {
    const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.11, 0.14, 4.2, 10), poleMaterial)
    pole.position.set(lx, 1.8, lz)
    group.add(pole)
    const lamp = new THREE.Mesh(new THREE.SphereGeometry(0.26, 14, 14), lampMaterial)
    lamp.position.set(lx, 3.95, lz)
    group.add(lamp)
    const glowLight = new THREE.PointLight(0xfde68a, 4, 12)
    glowLight.position.set(lx, 3.9, lz)
    group.add(glowLight)
  }
  return group
}

function buildRoof(floorCount: number): THREE.Group {
  const group = new THREE.Group()
  const y = floorCount * FLOOR_H
  const deck = new THREE.Mesh(
    new THREE.BoxGeometry(BUILDING_W * 0.97, 0.3, BUILDING_D * 0.97),
    new THREE.MeshStandardMaterial({ color: 0x0f2740, roughness: 0.7, metalness: 0.4 }),
  )
  deck.position.y = y + 0.15
  deck.receiveShadow = true
  deck.castShadow = true
  group.add(deck)

  // 屋顶女儿墙
  const parapetMaterial = new THREE.MeshStandardMaterial({
    color: 0x24435c,
    roughness: 0.6,
    metalness: 0.4,
  })
  const halfW = (BUILDING_W * 0.97) / 2
  const halfD = (BUILDING_D * 0.97) / 2
  const parapets: [number, number, number, number][] = [
    [0, -halfD, BUILDING_W * 0.97, 0.24],
    [0, halfD, BUILDING_W * 0.97, 0.24],
  ]
  for (const [x, z, w, d] of parapets) {
    const wall = new THREE.Mesh(new THREE.BoxGeometry(w, 0.9, d), parapetMaterial)
    wall.position.set(x, y + 0.75, z)
    wall.castShadow = true
    group.add(wall)
  }
  for (const x of [-halfW, halfW]) {
    const wall = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.9, BUILDING_D * 0.97), parapetMaterial)
    wall.position.set(x, y + 0.75, 0)
    wall.castShadow = true
    group.add(wall)
  }

  const equipmentMaterial = new THREE.MeshStandardMaterial({
    color: 0x1f4e6b,
    metalness: 0.6,
    roughness: 0.35,
    emissive: new THREE.Color(0x0e7490),
    emissiveIntensity: 0.22,
  })
  const units: [number, number, number, number, number][] = [
    [-6, -3, 5.4, 2.4, 2.2],
    [0.5, -3, 3.2, 1.8, 2.2],
    [6.2, -2.4, 3.6, 1.6, 1.8],
    [7.4, 3.2, 2.6, 2.6, 1.4],
  ]
  for (const [x, z, w, h, d] of units) {
    const unit = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), equipmentMaterial)
    unit.position.set(x, y + h / 2 + 0.3, z)
    unit.castShadow = true
    group.add(unit)
  }

  const mast = new THREE.Mesh(
    new THREE.CylinderGeometry(0.08, 0.08, 5, 8),
    new THREE.MeshStandardMaterial({ color: 0x94a3b8, metalness: 0.85, roughness: 0.25 }),
  )
  mast.position.set(-9.5, y + 3, -5)
  group.add(mast)

  const beacon = new THREE.Mesh(
    new THREE.SphereGeometry(0.26, 16, 16),
    new THREE.MeshStandardMaterial({
      color: 0xf87171,
      emissive: new THREE.Color(0xf87171),
      emissiveIntensity: 1.8,
    }),
  )
  beacon.position.set(-9.5, y + 5.6, -5)
  group.add(beacon)

  const beaconLight = new THREE.PointLight(0xf87171, 6, 14)
  beaconLight.position.copy(beacon.position)
  group.add(beaconLight)
  return group
}

/** 按楼层数与画布比例自适应相机距离，保证楼栋填满画面。 */
function fitCamera(floorCount: number): void {
  const host = hostEl.value
  if (camera == null || controls == null || host == null) {
    return
  }
  const aspect = Math.max(0.6, host.clientWidth / Math.max(1, host.clientHeight))
  const buildingHeight = floorCount * FLOOR_H
  const radius = Math.sqrt(BUILDING_W * BUILDING_W + BUILDING_D * BUILDING_D) / 2
  const fov = (camera.fov * Math.PI) / 180
  const distanceByHeight = (buildingHeight + BUILDING_D) / 2 / Math.tan(fov / 2)
  const distanceByWidth = radius / Math.tan(fov / 2) / aspect
  const distance = Math.max(distanceByHeight, distanceByWidth) * 1.15

  controls.target.set(0, Math.max(1.4, buildingHeight * 0.45), 0)
  const direction = new THREE.Vector3(0.62, 0.52, 0.98).normalize()
  camera.position.copy(direction.multiplyScalar(Math.max(26, distance)))
  camera.near = 0.1
  camera.far = distance * 6
  camera.updateProjectionMatrix()
  controls.update()
}

/** 选中楼层时提亮该层体块，未选中的楼层降噪处理。 */
function applyStyles(): void {
  for (const visual of visuals) {
    const selected = visual.id === props.selectedId
    const slabMaterial = visual.slab.material as THREE.MeshStandardMaterial
    slabMaterial.emissiveIntensity = selected ? 0.95 : 0.4
    slabMaterial.emissive.setHex(selected ? 0x38bdf8 : 0x0b3b52)

    for (const room of visual.rooms) {
      const material = room.material as THREE.MeshStandardMaterial
      material.emissiveIntensity = selected ? 0.42 : 0.16
    }
    for (const cap of visual.caps) {
      const material = cap.material as THREE.MeshStandardMaterial
      material.opacity = selected ? 0.5 : 0.28
      material.emissiveIntensity = selected ? 0.75 : 0.35
    }
    for (const edge of visual.edges) {
      const material = edge.material as THREE.LineBasicMaterial
      material.opacity = selected ? 0.95 : 0.4
    }
  }
  for (const label of labels.value) {
    label.alarm = (props.stats[label.id]?.alarmCount ?? 0) > 0
    label.meta = labelMeta(label.id)
  }
  labels.value = [...labels.value]
}

function onPointerDown(event: PointerEvent): void {
  const host = hostEl.value
  if (host == null || camera == null || raycaster == null) {
    return
  }
  const rect = host.getBoundingClientRect()
  pointer.x = ((event.clientX - rect.left) / rect.width) * 2 - 1
  pointer.y = -(((event.clientY - rect.top) / rect.height) * 2 - 1)
  raycaster.setFromCamera(pointer, camera)
  const hits = raycaster.intersectObjects(pickables, false)
  if (hits.length === 0) {
    return
  }
  const floorId = hits[0].object.userData.floorId
  if (typeof floorId === 'string') {
    select(floorId)
  }
}

function select(id: string): void {
  emit('select', id)
}

function animate(): void {
  frameHandle = requestAnimationFrame(animate)
  if (renderer == null || scene == null || camera == null) {
    return
  }
  controls?.update()
  const elapsed = clock?.getElapsedTime() ?? 0
  applyAlarmPulse(elapsed)
  renderer.render(scene, camera)
  updateLabels()
}

/** 告警光晕：等级越高越亮，选中楼层不覆盖告警提示。 */
function applyAlarmPulse(elapsed: number): void {
  const wave = (Math.sin(elapsed * 2.2) + 1) / 2
  for (const visual of visuals) {
    const stat = props.stats[visual.id]
    const level = stat?.alarmLevel ?? 0
    const glowMaterial = visual.glow.material as THREE.MeshBasicMaterial
    if (level <= 0) {
      glowMaterial.opacity = 0
      visual.light.intensity = 0
      continue
    }
    const color = LEVEL_COLORS[level] ?? LEVEL_COLORS[4]
    glowMaterial.color.setHex(color)
    const strength = level === 1 ? 1 : level === 2 ? 0.75 : level === 3 ? 0.5 : 0.3
    glowMaterial.opacity = (0.5 + wave * 0.35) * strength
    visual.light.color.setHex(color)
    visual.light.intensity = (5 + wave * 5) * strength
    if (visual.id !== props.selectedId) {
      const slabMaterial = visual.slab.material as THREE.MeshStandardMaterial
      slabMaterial.emissive.setHex(color)
      slabMaterial.emissiveIntensity = (0.45 + wave * 0.35) * strength
    }
  }
}

function updateLabels(): void {
  const host = hostEl.value
  if (host == null || camera == null) {
    return
  }
  const width = host.clientWidth
  const height = host.clientHeight
  let changed = false
  for (const label of labels.value) {
    const projected = label.anchor.clone().project(camera)
    if (projected.z > 1) {
      continue
    }
    const x = Math.round((projected.x * 0.5 + 0.5) * width)
    const y = Math.round((-projected.y * 0.5 + 0.5) * height)
    if (Math.abs(label.x - x) > 1 || Math.abs(label.y - y) > 1) {
      label.x = x
      label.y = y
      changed = true
    }
  }
  if (changed) {
    labels.value = [...labels.value]
  }
}

function resize(): void {
  const host = hostEl.value
  if (host == null || renderer == null || camera == null) {
    return
  }
  const width = Math.max(1, host.clientWidth)
  const height = Math.max(1, host.clientHeight)
  renderer.setSize(width, height)
  camera.aspect = width / height
  camera.updateProjectionMatrix()
  fitCamera(Math.max(1, props.floors.length))
}

function disposeScene(): void {
  if (frameHandle != null) {
    cancelAnimationFrame(frameHandle)
    frameHandle = null
  }
  observer?.disconnect()
  observer = null
  if (renderer != null) {
    renderer.domElement.removeEventListener('pointerdown', onPointerDown)
    renderer.forceContextLoss()
    renderer.dispose()
    renderer.domElement.remove()
    renderer = null
  }
  controls?.dispose()
  controls = null
  if (scene != null) {
    disposeObject(scene)
    scene = null
  }
  camera = null
  raycaster = null
  clock = null
  pickables = []
  visuals = []
  if (glowTexture != null) {
    glowTexture.dispose()
    glowTexture = null
  }
}

function disposeObject(object: THREE.Object3D): void {
  object.traverse((child) => {
    const mesh = child as THREE.Mesh
    mesh.geometry?.dispose()
    const material = mesh.material
    if (Array.isArray(material)) {
      for (const item of material) {
        item.dispose()
      }
    } else if (material != null) {
      material.dispose()
    }
  })
}
</script>

<style scoped>
.bm {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 420px;
  overflow: hidden;
  border-radius: 10px;
  background:
    radial-gradient(ellipse at 50% 6%, rgba(56, 189, 248, 0.2), transparent 60%),
    linear-gradient(172deg, #0a1220 0%, #081120 55%, #0a1728 100%);
}

.bm-canvas {
  position: absolute;
  inset: 0;
}

.bm-canvas :deep(canvas) {
  display: block;
}

.bm-labels {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.bm-label {
  position: absolute;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 74px;
  padding: 4px 8px;
  border-radius: 8px;
  border: 1px solid rgba(125, 211, 252, 0.35);
  background: rgba(8, 18, 32, 0.82);
  box-shadow: 0 6px 16px rgba(2, 6, 23, 0.55);
  color: #e2e8f0;
  font-size: 11px;
  line-height: 1.3;
  cursor: pointer;
  pointer-events: auto;
  transition: border-color 0.2s, background 0.2s, transform 0.15s;
}

.bm-label:hover {
  transform: translate(-50%, -50%) scale(1.04);
  border-color: rgba(125, 211, 252, 0.8);
}

.bm-label.active {
  border-color: rgba(251, 191, 36, 0.95);
  background: rgba(52, 39, 12, 0.9);
  box-shadow: 0 8px 20px rgba(251, 191, 36, 0.28);
}

.bm-label.alarm {
  border-color: rgba(248, 113, 113, 0.75);
}

.bm-label-title {
  font-weight: 600;
  font-size: 12px;
  letter-spacing: 0.03em;
}

.bm-label-meta {
  color: #94a3b8;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.bm-label.compact {
  padding: 2px 6px;
  min-width: 0;
}

.bm-label.compact .bm-label-meta {
  display: none;
}

.bm-label.compact:hover .bm-label-meta,
.bm-label.compact.active .bm-label-meta {
  display: block;
}

.bm-label.active .bm-label-meta {
  color: #fcd34d;
}

.bm-hint {
  position: absolute;
  right: 10px;
  bottom: 8px;
  margin: 0;
  color: #475569;
  font-size: 11px;
  letter-spacing: 0.04em;
}

.bm-empty {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  margin: 0;
  max-width: 300px;
  color: #94a3b8;
  font-size: 12px;
  line-height: 1.7;
  text-align: center;
}
</style>
