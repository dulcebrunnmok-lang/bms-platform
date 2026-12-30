<template>
  <div ref="hostEl" class="iso-plant">
    <div class="iso-legend">
      <span><i class="dot dot-green"></i>冷水机组 ×{{ runtime.chillers.length }}</span>
      <span><i class="dot dot-blue"></i>冷冻水泵 ×{{ runtime.frozenPumps.length }}</span>
      <span><i class="dot dot-cyan"></i>冷却水泵 ×{{ runtime.coolingPumps.length }}</span>
      <span><i class="dot dot-orange"></i>冷却塔 ×{{ towers }}</span>
      <span><i class="dot dot-red"></i>冷冻水供水</span>
      <span><i class="dot dot-return"></i>冷冻水回水</span>
      <span><i class="dot dot-amber"></i>冷却水</span>
    </div>

    <div class="iso-tools">
      <button type="button" class="iso-tool" :class="{ active: panelOpen }" @click="panelOpen = !panelOpen">
        运行控制
      </button>
      <button type="button" class="iso-tool" @click="openSettings">模板设置</button>
    </div>

    <aside v-if="panelOpen" class="iso-panel">
      <header class="panel-head">
        <span>运行控制</span>
        <button type="button" class="panel-close" @click="panelOpen = false">×</button>
      </header>
      <div class="panel-scroll">
        <section v-if="showItem('chiller')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('chiller') }}</span>
            <em>{{ runningText(runtime.chillers) }}</em>
          </p>
          <div class="chip-row">
            <button
              v-for="(on, index) in runtime.chillers"
              :key="`ch-${index}`"
              type="button"
              class="chip"
              :class="{ on }"
              @click="toggleDevice('chiller', index)"
            >
              CH-{{ index + 1 }}
            </button>
          </div>
        </section>

        <section v-if="showItem('frozenPump')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('frozenPump') }}</span>
            <em>{{ runningText(runtime.frozenPumps) }}</em>
          </p>
          <div class="chip-row">
            <button
              v-for="(on, index) in runtime.frozenPumps"
              :key="`fp-${index}`"
              type="button"
              class="chip"
              :class="{ on }"
              @click="toggleDevice('frozenPump', index)"
            >
              FP-{{ index + 1 }}
            </button>
          </div>
        </section>

        <section v-if="showItem('coolingPump')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('coolingPump') }}</span>
            <em>{{ runningText(runtime.coolingPumps) }}</em>
          </p>
          <div class="chip-row">
            <button
              v-for="(on, index) in runtime.coolingPumps"
              :key="`cp-${index}`"
              type="button"
              class="chip"
              :class="{ on }"
              @click="toggleDevice('coolingPump', index)"
            >
              CP-{{ index + 1 }}
            </button>
          </div>
        </section>

        <section v-if="showItem('coolingFan')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('coolingFan') }}</span>
            <em>{{ runtime.towerFan }}{{ unitOf('coolingFan') }}</em>
          </p>
          <el-slider v-model="runtime.towerFan" :min="0" :max="100" :step="5" size="small" />
          <p class="panel-note">
            风机频率 {{ Math.round((runtime.towerFan / 100) * 50) }} Hz ·
            {{ runtime.towerFan > 0 ? '冷却塔散热中' : '风机已停止' }}
          </p>
        </section>

        <section v-if="showItem('pipeValve')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('pipeValve') }}</span>
            <em>{{ runtime.valveOpen }}{{ unitOf('pipeValve') }}</em>
          </p>
          <el-slider v-model="runtime.valveOpen" :min="0" :max="100" :step="5" size="small" />
          <p class="panel-note">{{ runtime.valveOpen >= 95 ? '阀门全开' : runtime.valveOpen <= 5 ? '阀门全关' : '阀门调节中' }}</p>
        </section>

        <section v-if="showItem('makeup')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('makeup') }}</span>
            <el-switch v-model="runtime.makeup" size="small" />
          </p>
          <p class="panel-note">{{ runtime.makeup ? '补水泵运行 · 定压 0.42 MPa' : '补水泵停止 · 定压保持' }}</p>
        </section>

        <section v-if="showItem('tankLevel')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('tankLevel') }}</span>
            <em>{{ metrics.level.toFixed(0) }}{{ unitOf('tankLevel') }}</em>
          </p>
          <div class="level-track"><i :style="{ width: `${metrics.level}%` }"></i></div>
          <p class="panel-note">{{ runtime.makeup ? '液位上升中' : '液位缓慢下降（蒸发损耗）' }}</p>
        </section>

        <section v-if="showItem('supplyTemp')" class="panel-block">
          <p class="panel-title">
            <span>{{ labelOf('supplyTemp') }}</span>
            <em>{{ metrics.supplyTemp.toFixed(1) }}{{ unitOf('supplyTemp') }}</em>
          </p>
          <p class="panel-note">
            回水 {{ metrics.returnTemp.toFixed(1) }} ℃ ·
            {{ chillerRunning ? '机组制冷中' : '机组停机，水温回升' }}
          </p>
        </section>
      </div>
    </aside>

    <div v-if="selected != null" class="iso-card" :style="cardStyle">
      <header class="iso-card-head">
        <span>{{ selected.label }}</span>
        <button type="button" @click="selectedId = null">×</button>
      </header>
      <ul class="iso-card-list">
        <li v-for="row in selectedRows" :key="row.name">
          <span>{{ row.name }}</span>
          <b>{{ row.value }}</b>
        </li>
      </ul>
      <label class="iso-card-switch">
        <el-switch :model-value="selectedOn" size="small" @update:model-value="toggleSelected" />
        <span>{{ selectedOn ? '运行中' : '已停止' }}</span>
      </label>
    </div>

    <p class="iso-hint">拖拽旋转 · 滚轮缩放 · 点选设备查看参数</p>

    <el-dialog v-model="settingsVisible" title="机房模板设置" width="640px" append-to-body>
      <div class="set-counts">
        <label v-for="field in countFields" :key="field.key" class="set-count">
          <span>{{ field.label }}</span>
          <el-input-number
            v-model="draft[field.key]"
            :min="1"
            :max="6"
            size="small"
            controls-position="right"
          />
        </label>
      </div>
      <p class="set-tip">设备数量变化后模型自动重排管路；勾选需要在运行面板中展示并控制的项，名称可自定义。</p>
      <ul class="set-items">
        <li v-for="item in draft.items" :key="item.key">
          <el-checkbox v-model="item.enabled" />
          <span class="set-key">{{ item.label }}</span>
          <el-input v-model="item.label" size="small" maxlength="8" />
          <span class="set-unit">{{ item.unit }}</span>
        </li>
      </ul>
      <template #footer>
        <el-button size="small" @click="restoreDraft">恢复默认</el-button>
        <el-button size="small" @click="settingsVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="applyDraft">保存并应用</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { ElMessage } from 'element-plus'
import * as THREE from 'three'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js'
import { RoundedBoxGeometry } from 'three/examples/jsm/geometries/RoundedBoxGeometry.js'

import {
  clampPlantCount,
  clonePlantConfig,
  DEFAULT_PLANT_CONFIG,
  loadPlantConfig,
  savePlantConfig,
  type PlantConfig,
  type PlantStatusKey,
} from '../plantTemplate'

/* ------------------------------ 组件状态 ------------------------------ */

const hostEl = ref<HTMLDivElement | null>(null)

const panelOpen = ref(true)

const settingsVisible = ref(false)

const selectedId = ref<string | null>(null)

const cardPos = reactive({ x: 18, y: 18 })

/** 模板配置（设备数量 + 状态项），落 localStorage。 */
const config = reactive<PlantConfig>(loadPlantConfig())

/** 设置弹窗中的草稿，确认后才覆盖正式配置。 */
const draft = reactive<PlantConfig>(clonePlantConfig(config))

/** 演示运行态：开关与滑杆直接驱动模型动画与数值。 */
const runtime = reactive({
  chillers: [] as boolean[],
  frozenPumps: [] as boolean[],
  coolingPumps: [] as boolean[],
  towerFan: 68,
  valveOpen: 80,
  makeup: true,
})

const metrics = reactive({ supplyTemp: 27.4, returnTemp: 28.4, level: 62 })

/** 供渲染循环使用的数值（不参与响应式，避免每帧触发重渲染）。 */
const sim = { supplyTemp: 27.4, returnTemp: 28.4, level: 62, syncTimer: 0 }

const towers = computed(() => config.coolingTowerCount)

type DeviceKind = 'chiller' | 'frozenPump' | 'coolingPump' | 'tower'

interface DeviceEntry {
  id: string
  kind: DeviceKind
  index: number
  label: string
  group: THREE.Group
  light: THREE.MeshStandardMaterial
}

const selected = shallowRef<DeviceEntry | null>(null)

const countFields: { key: 'chillerCount' | 'frozenPumpCount' | 'coolingPumpCount' | 'coolingTowerCount'; label: string }[] = [
  { key: 'chillerCount', label: '冷水机组' },
  { key: 'frozenPumpCount', label: '冷冻水泵' },
  { key: 'coolingPumpCount', label: '冷却水泵' },
  { key: 'coolingTowerCount', label: '冷却塔' },
]

/* ------------------------------ 面板计算 ------------------------------ */

const chillerRunning = computed(() => runtime.chillers.some((on) => on))

const selectedOn = computed(() => {
  const item = selected.value
  if (item == null) {
    return false
  }
  if (item.kind === 'chiller') {
    return runtime.chillers[item.index] === true
  }
  if (item.kind === 'frozenPump') {
    return runtime.frozenPumps[item.index] === true
  }
  if (item.kind === 'coolingPump') {
    return runtime.coolingPumps[item.index] === true
  }
  return runtime.towerFan > 0
})

const selectedRows = computed<{ name: string; value: string }[]>(() => {
  const item = selected.value
  if (item == null) {
    return []
  }
  const on = selectedOn.value
  if (item.kind === 'chiller') {
    return [
      { name: '运行状态', value: on ? '制冷中' : '停机' },
      { name: '负载率', value: on ? `${58 + item.index * 6}%` : '0%' },
      { name: '出水温度', value: `${(on ? metrics.supplyTemp : metrics.returnTemp).toFixed(1)} ℃` },
      { name: '冷冻水流量', value: on ? `${176 - item.index * 9} m³/h` : '0 m³/h' },
    ]
  }
  if (item.kind === 'tower') {
    return [
      { name: '运行状态', value: on ? '风机运行' : '风机停止' },
      { name: '风机频率', value: `${Math.round((runtime.towerFan / 100) * 50)} Hz` },
      { name: '出塔水温', value: `${(metrics.returnTemp + 3.4).toFixed(1)} ℃` },
      { name: '补水阀', value: runtime.makeup ? '开启' : '关闭' },
    ]
  }
  const isFrozen = item.kind === 'frozenPump'
  return [
    { name: '运行状态', value: on ? '运行' : '停止' },
    { name: '运行频率', value: on ? '50.0 Hz' : '0.0 Hz' },
    { name: '出口压力', value: on ? (isFrozen ? '0.42 MPa' : '0.31 MPa') : '0.00 MPa' },
    { name: '电机电流', value: on ? (isFrozen ? '86.4 A' : '62.8 A') : '0.0 A' },
  ]
})

const cardStyle = computed(() => ({ left: `${cardPos.x}px`, top: `${cardPos.y}px` }))

function showItem(key: PlantStatusKey): boolean {
  return config.items.find((item) => item.key === key)?.enabled ?? true
}

function labelOf(key: PlantStatusKey): string {
  return config.items.find((item) => item.key === key)?.label ?? ''
}

function unitOf(key: PlantStatusKey): string {
  return config.items.find((item) => item.key === key)?.unit ?? ''
}

function runningText(flags: boolean[]): string {
  return `${flags.filter((on) => on).length}/${flags.length} 台运行`
}

function toggleDevice(kind: DeviceKind, index: number): void {
  if (kind === 'chiller') {
    runtime.chillers[index] = !runtime.chillers[index]
  } else if (kind === 'frozenPump') {
    runtime.frozenPumps[index] = !runtime.frozenPumps[index]
  } else if (kind === 'coolingPump') {
    runtime.coolingPumps[index] = !runtime.coolingPumps[index]
  }
  syncSelectedLight()
}

function toggleSelected(value: boolean | string | number): void {
  const item = selected.value
  if (item == null) {
    return
  }
  const on = value === true
  if (item.kind === 'chiller') {
    runtime.chillers[item.index] = on
  } else if (item.kind === 'frozenPump') {
    runtime.frozenPumps[item.index] = on
  } else if (item.kind === 'coolingPump') {
    runtime.coolingPumps[item.index] = on
  } else {
    runtime.towerFan = on ? 68 : 0
  }
  syncSelectedLight()
}

function syncSelectedLight(): void {
  const item = selected.value
  if (item == null) {
    return
  }
  const on = selectedOn.value
  item.light.emissive.setHex(on ? 0x3ddc84 : 0x2b3843)
  item.light.emissiveIntensity = on ? 1.4 : 0.08
}

/* ------------------------------ 模板设置 ------------------------------ */

function openSettings(): void {
  Object.assign(draft, clonePlantConfig(config))
  settingsVisible.value = true
}

function restoreDraft(): void {
  Object.assign(draft, clonePlantConfig(DEFAULT_PLANT_CONFIG))
}

function applyDraft(): void {
  config.chillerCount = clampPlantCount(draft.chillerCount)
  config.frozenPumpCount = clampPlantCount(draft.frozenPumpCount)
  config.coolingPumpCount = clampPlantCount(draft.coolingPumpCount)
  config.coolingTowerCount = clampPlantCount(draft.coolingTowerCount)
  config.items = draft.items.map((item) => ({
    key: item.key,
    label: item.label.trim() === '' ? (DEFAULT_PLANT_CONFIG.items.find((base) => base.key === item.key)?.label ?? item.label) : item.label.trim().slice(0, 8),
    unit: item.unit,
    enabled: item.enabled,
  }))
  savePlantConfig(config)
  syncRuntimeArrays()
  rebuildScene()
  settingsVisible.value = false
  ElMessage.success('机房模板已保存')
}

function resizeFlags(source: boolean[], count: number): boolean[] {
  return Array.from({ length: count }, (_, index) => source[index] ?? index < Math.max(1, count - 1))
}

function syncRuntimeArrays(): void {
  runtime.chillers = resizeFlags(runtime.chillers, config.chillerCount)
  runtime.frozenPumps = resizeFlags(runtime.frozenPumps, config.frozenPumpCount)
  runtime.coolingPumps = resizeFlags(runtime.coolingPumps, config.coolingPumpCount)
}

/* ------------------------------ 渲染器状态 ------------------------------ */

let renderer: THREE.WebGLRenderer | null = null

let scene: THREE.Scene | null = null

let camera: THREE.OrthographicCamera | null = null

let controls: OrbitControls | null = null

let observer: ResizeObserver | null = null

let frameHandle: number | null = null

let clock: THREE.Clock | null = null

let isoScene: THREE.Group | null = null

let keyLight: THREE.DirectionalLight | null = null

let sceneWidth = 54

let selectionRing: THREE.Mesh | null = null

/** 控制面板展开时为模型让出的水平位移（世界单位）。 */
let appliedShift = 0

let towerFans: THREE.Group[] = []

let valveSpins: THREE.Group[] = []

let tankGauges: { fill: THREE.Mesh; height: number }[] = []

let flowArrows: FlowArrow[] = []

let devices: DeviceEntry[] = []

/* ------------------------------ 程序化贴图 ------------------------------ */

function canvasTexture(size: number, draw: (ctx: CanvasRenderingContext2D, s: number) => void): THREE.CanvasTexture {
  const canvas = document.createElement('canvas')
  canvas.width = size
  canvas.height = size
  const ctx = canvas.getContext('2d')
  if (ctx != null) {
    draw(ctx, size)
  }
  const texture = new THREE.CanvasTexture(canvas)
  texture.colorSpace = THREE.SRGBColorSpace
  texture.wrapS = THREE.RepeatWrapping
  texture.wrapT = THREE.RepeatWrapping
  return texture
}

/** 混凝土楼面：底色 + 颗粒噪点 + 油污 + 分格缝。 */
const floorTexture = canvasTexture(512, (ctx, s) => {
  ctx.fillStyle = '#7c8592'
  ctx.fillRect(0, 0, s, s)
  for (let index = 0; index < 5200; index += 1) {
    const alpha = Math.random() * 0.1
    ctx.fillStyle = Math.random() > 0.5 ? `rgba(255,255,255,${alpha})` : `rgba(20,24,30,${alpha})`
    ctx.fillRect(Math.random() * s, Math.random() * s, 2, 2)
  }
  for (let index = 0; index < 7; index += 1) {
    const x = Math.random() * s
    const y = Math.random() * s
    const r = 24 + Math.random() * 78
    const gradient = ctx.createRadialGradient(x, y, 0, x, y, r)
    gradient.addColorStop(0, 'rgba(38,44,54,0.18)')
    gradient.addColorStop(1, 'rgba(38,44,54,0)')
    ctx.fillStyle = gradient
    ctx.beginPath()
    ctx.arc(x, y, r, 0, Math.PI * 2)
    ctx.fill()
  }
  ctx.strokeStyle = 'rgba(46,52,62,0.5)'
  ctx.lineWidth = 3
  for (let index = 0; index <= 4; index += 1) {
    const p = (s / 4) * index
    ctx.beginPath()
    ctx.moveTo(p, 0)
    ctx.lineTo(p, s)
    ctx.stroke()
    ctx.beginPath()
    ctx.moveTo(0, p)
    ctx.lineTo(s, p)
    ctx.stroke()
  }
})
floorTexture.repeat.set(7, 5)

/** 墙面：浅灰混凝土 + 模板拼缝。 */
const wallTexture = canvasTexture(512, (ctx, s) => {
  ctx.fillStyle = '#9aa4b0'
  ctx.fillRect(0, 0, s, s)
  for (let index = 0; index < 3600; index += 1) {
    const alpha = Math.random() * 0.12
    ctx.fillStyle = Math.random() > 0.5 ? `rgba(255,255,255,${alpha})` : `rgba(30,36,44,${alpha})`
    ctx.fillRect(Math.random() * s, Math.random() * s, 3, 3)
  }
  ctx.strokeStyle = 'rgba(60,68,78,0.35)'
  ctx.lineWidth = 2
  for (let index = 1; index < 4; index += 1) {
    const p = (s / 4) * index
    ctx.beginPath()
    ctx.moveTo(0, p)
    ctx.lineTo(s, p)
    ctx.stroke()
  }
})
wallTexture.repeat.set(5, 2)

/* ------------------------------ 材质 ------------------------------ */

const MAT = {
  floor: new THREE.MeshStandardMaterial({ map: floorTexture, roughness: 0.94, metalness: 0.04 }),
  wall: new THREE.MeshStandardMaterial({ map: wallTexture, roughness: 0.93, metalness: 0.02 }),
  wallTrim: new THREE.MeshStandardMaterial({ color: 0x5b6673, roughness: 0.9, metalness: 0.08 }),
  slab: new THREE.MeshStandardMaterial({ color: 0x6b7683, roughness: 0.96, metalness: 0.02 }),
  slabEdge: new THREE.MeshStandardMaterial({ color: 0x49535f, roughness: 0.9, metalness: 0.08 }),
  plinth: new THREE.MeshStandardMaterial({ color: 0x8b939e, roughness: 0.95, metalness: 0.02 }),
  green: new THREE.MeshStandardMaterial({ color: 0x3f9c5a, roughness: 0.4, metalness: 0.35 }),
  greenDark: new THREE.MeshStandardMaterial({ color: 0x2a7544, roughness: 0.44, metalness: 0.4 }),
  blue: new THREE.MeshStandardMaterial({ color: 0x2f7fc1, roughness: 0.38, metalness: 0.4 }),
  blueDark: new THREE.MeshStandardMaterial({ color: 0x225d94, roughness: 0.42, metalness: 0.45 }),
  orange: new THREE.MeshStandardMaterial({ color: 0xd99a3a, roughness: 0.44, metalness: 0.3 }),
  orangeDark: new THREE.MeshStandardMaterial({ color: 0xb3781f, roughness: 0.5, metalness: 0.35 }),
  cabinet: new THREE.MeshStandardMaterial({ color: 0xc3ccd6, roughness: 0.5, metalness: 0.25 }),
  steel: new THREE.MeshStandardMaterial({ color: 0xb2bcc8, roughness: 0.32, metalness: 0.85 }),
  steelDark: new THREE.MeshStandardMaterial({ color: 0x7c8794, roughness: 0.38, metalness: 0.8 }),
  dark: new THREE.MeshStandardMaterial({ color: 0x39434f, roughness: 0.56, metalness: 0.55 }),
  rubber: new THREE.MeshStandardMaterial({ color: 0x24282d, roughness: 0.92, metalness: 0.05 }),
  insulation: new THREE.MeshStandardMaterial({ color: 0xb9c3ce, roughness: 0.86, metalness: 0.1 }),
  pipeRed: new THREE.MeshStandardMaterial({ color: 0xc04a33, roughness: 0.42, metalness: 0.35 }),
  pipeBlue: new THREE.MeshStandardMaterial({ color: 0x2d7fc4, roughness: 0.42, metalness: 0.35 }),
  pipeOrange: new THREE.MeshStandardMaterial({ color: 0xd08b2c, roughness: 0.46, metalness: 0.32 }),
  pipeAmber: new THREE.MeshStandardMaterial({ color: 0xa9721f, roughness: 0.48, metalness: 0.32 }),
  gauge: new THREE.MeshStandardMaterial({ color: 0xeef3f8, roughness: 0.5, metalness: 0.1 }),
  screen: new THREE.MeshStandardMaterial({
    color: 0x0a1f2b,
    emissive: 0x1f8fb0,
    emissiveIntensity: 0.75,
    roughness: 0.3,
    metalness: 0.2,
  }),
  mark: new THREE.MeshStandardMaterial({ color: 0xd8b23c, roughness: 0.78, metalness: 0.05 }),
  markRed: new THREE.MeshStandardMaterial({ color: 0xb4483a, roughness: 0.8, metalness: 0.05 }),
  glass: new THREE.MeshStandardMaterial({ color: 0x6da7c7, roughness: 0.15, metalness: 0.3, transparent: true, opacity: 0.55 }),
}

/* ------------------------------ 基础几何 ------------------------------ */

function applyShadow(mesh: THREE.Mesh, cast: boolean): THREE.Mesh {
  mesh.castShadow = cast
  mesh.receiveShadow = true
  return mesh
}

function box(w: number, h: number, d: number, material: THREE.Material, x = 0, y = 0, z = 0, cast = true): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), material)
  mesh.position.set(x, y, z)
  return applyShadow(mesh, cast)
}

function rounded(
  w: number,
  h: number,
  d: number,
  radius: number,
  material: THREE.Material,
  x = 0,
  y = 0,
  z = 0,
): THREE.Mesh {
  const mesh = new THREE.Mesh(new RoundedBoxGeometry(w, h, d, 3, radius), material)
  mesh.position.set(x, y, z)
  return applyShadow(mesh, true)
}

function cyl(
  radiusTop: number,
  radiusBottom: number,
  height: number,
  material: THREE.Material,
  x = 0,
  y = 0,
  z = 0,
  segments = 26,
): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radiusTop, radiusBottom, height, segments), material)
  mesh.position.set(x, y, z)
  return applyShadow(mesh, true)
}

function disc(radius: number, thickness: number, material: THREE.Material, x = 0, y = 0, z = 0): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, thickness, 22), material)
  mesh.position.set(x, y, z)
  return applyShadow(mesh, false)
}

/** 轴向对齐的环形肋 / 法兰凸台。 */
function ring(radius: number, tube: number, material: THREE.Material, x = 0, y = 0, z = 0, axis: 'x' | 'y' | 'z' = 'x'): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.TorusGeometry(radius, tube, 8, 26), material)
  mesh.position.set(x, y, z)
  if (axis === 'x') {
    mesh.rotation.y = Math.PI / 2
  } else if (axis === 'z') {
    mesh.rotation.x = Math.PI / 2
  }
  return applyShadow(mesh, false)
}

/** 两点之间的圆柱（管路直段）。 */
function tube(
  start: THREE.Vector3,
  end: THREE.Vector3,
  radius: number,
  material: THREE.Material,
  cast = true,
  segments = 14,
): THREE.Mesh {
  const direction = new THREE.Vector3().subVectors(end, start)
  const length = direction.length()
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, Math.max(0.001, length), segments), material)
  mesh.position.copy(start).addScaledVector(direction, 0.5)
  mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), direction.clone().normalize())
  return applyShadow(mesh, cast)
}

/**
 * 折线管路：直段 + 四分之一圆弧弯头，弯头半径随管径自动收放，避免出现直角断管。
 */
function pipe(points: THREE.Vector3[], radius: number, material: THREE.Material, cast = true): THREE.Group {
  const group = new THREE.Group()
  const path = points.filter((point, index) => index === 0 || point.distanceTo(points[index - 1]) > 1e-4)
  if (path.length < 2) {
    return group
  }
  const count = path.length
  const dirIn: THREE.Vector3[] = []
  const dirOut: THREE.Vector3[] = []
  for (let index = 0; index < count; index += 1) {
    dirIn[index] =
      index > 0 ? path[index].clone().sub(path[index - 1]).normalize() : new THREE.Vector3()
    dirOut[index] =
      index < count - 1 ? path[index + 1].clone().sub(path[index]).normalize() : new THREE.Vector3()
  }
  const cutIn = path.map((point) => point.clone())
  const cutOut = path.map((point) => point.clone())
  for (let index = 1; index < count - 1; index += 1) {
    const incoming = dirIn[index]
    const outgoing = dirOut[index]
    if (incoming.dot(outgoing) > 0.9995) {
      continue
    }
    const limit =
      Math.min(path[index].distanceTo(path[index - 1]), path[index].distanceTo(path[index + 1])) * 0.45
    const bend = Math.max(radius * 1.6, Math.min(radius * 3.4, limit))
    cutIn[index] = path[index].clone().addScaledVector(incoming, -bend)
    cutOut[index] = path[index].clone().addScaledVector(outgoing, bend)
    const center = cutOut[index].clone().addScaledVector(incoming, -bend)
    const v1 = cutIn[index].clone().sub(center).normalize()
    const v2 = cutOut[index].clone().sub(center).normalize()
    const normal = new THREE.Vector3().crossVectors(v1, v2).normalize()
    const elbow = new THREE.Mesh(new THREE.TorusGeometry(bend, radius, 8, 14, Math.PI / 2), material)
    elbow.quaternion.setFromRotationMatrix(new THREE.Matrix4().makeBasis(v1, v2, normal))
    elbow.position.copy(center)
    group.add(applyShadow(elbow, cast))
  }
  for (let index = 0; index < count - 1; index += 1) {
    if (cutOut[index].distanceTo(cutIn[index + 1]) < 1e-3) {
      continue
    }
    group.add(tube(cutOut[index], cutIn[index + 1], radius, material, cast))
  }
  return group
}

/** 成对法兰。 */
function flange(position: THREE.Vector3, axis: 'x' | 'y' | 'z', pipeRadius: number, material: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  const direction = new THREE.Vector3(
    axis === 'x' ? 1 : 0,
    axis === 'y' ? 1 : 0,
    axis === 'z' ? 1 : 0,
  )
  for (const offset of [-0.05, 0.05]) {
    const plate = disc(pipeRadius * 1.55, 0.07, material)
    plate.position.copy(position).addScaledVector(direction, offset)
    if (axis === 'x') {
      plate.rotation.z = Math.PI / 2
    } else if (axis === 'z') {
      plate.rotation.x = Math.PI / 2
    }
    group.add(plate)
  }
  return group
}

/** 闸阀 / 蝶阀：阀体 + 阀杆 + 手轮，手轮可随开度旋转。 */
function valve(position: THREE.Vector3, axis: 'x' | 'y' | 'z', pipeRadius: number, body: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  const shell = new THREE.Mesh(new THREE.SphereGeometry(pipeRadius * 1.7, 18, 14), body)
  if (axis === 'x') {
    shell.scale.set(1.25, 1, 1)
  } else if (axis === 'y') {
    shell.scale.set(1, 1.25, 1)
  } else {
    shell.scale.set(1, 1, 1.25)
  }
  group.add(applyShadow(shell, false))

  // 阀杆垂直于管道，手轮朝上（水平管）或朝侧面（立管）
  const stemLength = pipeRadius * 3.4
  const upward = axis !== 'y'
  const base = upward
    ? new THREE.Vector3(0, pipeRadius * 1.3, 0)
    : new THREE.Vector3(0, 0, pipeRadius * 1.3)

  const pivot = new THREE.Group()
  pivot.position.copy(base)
  if (!upward) {
    pivot.rotation.x = Math.PI / 2
  }
  group.add(pivot)

  const spin = new THREE.Group()
  pivot.add(spin)
  valveSpins.push(spin)

  const stem = cyl(pipeRadius * 0.16, pipeRadius * 0.16, stemLength, MAT.steel, 0, stemLength / 2, 0, 8)
  spin.add(stem)

  const wheelY = stemLength + pipeRadius * 0.15
  const wheel = new THREE.Mesh(new THREE.TorusGeometry(pipeRadius * 1.05, pipeRadius * 0.2, 6, 16), MAT.markRed)
  wheel.position.y = wheelY
  wheel.rotation.x = Math.PI / 2
  spin.add(applyShadow(wheel, false))

  // 手轮横杆：让开度旋转可见
  const handle = box(pipeRadius * 2.1, pipeRadius * 0.16, pipeRadius * 0.16, MAT.steel, 0, wheelY, 0, false)
  spin.add(handle)

  const offset = pipeRadius * 1.75
  for (const sign of [1, -1]) {
    const spot = new THREE.Vector3(
      axis === 'x' ? sign * offset : 0,
      axis === 'y' ? sign * offset : 0,
      axis === 'z' ? sign * offset : 0,
    )
    group.add(flange(spot, axis, pipeRadius, body))
  }
  group.position.copy(position)
  return group
}

/** 压力表：立管 + 表盘（朝等距视角）。 */
function gauge(position: THREE.Vector3, radius = 0.075): THREE.Group {
  const group = new THREE.Group()
  group.add(cyl(0.018, 0.018, 0.34, MAT.steel, 0, 0.17, 0, 8))
  const dial = disc(radius, 0.035, MAT.gauge, 0, 0.36, 0)
  dial.rotation.set(0, 0, 0)
  dial.lookAt(new THREE.Vector3(1, 0.45, 1))
  dial.rotateX(Math.PI / 2)
  group.add(dial)
  const bezel = ring(radius, 0.012, MAT.dark, 0, 0.365, 0, 'y')
  bezel.lookAt(new THREE.Vector3(1, 0.45, 1))
  group.add(bezel)
  group.position.copy(position)
  return group
}

/** 管道支吊架：立柱 + 鞍座（axis 为管道走向）。 */
function pipeStand(position: THREE.Vector3, height: number, axis: 'x' | 'z' = 'x'): THREE.Group {
  const group = new THREE.Group()
  const post = box(0.12, height, 0.12, MAT.steelDark, 0, height / 2, 0)
  group.add(post)
  const base = box(0.34, 0.06, 0.34, MAT.steelDark, 0, 0.03, 0)
  group.add(base)
  const saddle = box(axis === 'x' ? 0.34 : 0.5, 0.08, axis === 'x' ? 0.5 : 0.34, MAT.steelDark, 0, height, 0)
  group.add(saddle)
  group.position.copy(position)
  return group
}

/** 地面格栅（排水沟盖板）。 */
function grating(x: number, z: number, width: number, depth: number): THREE.Group {
  const group = new THREE.Group()
  group.add(box(width, 0.06, 0.1, MAT.steelDark, 0, 0.05, -depth / 2 + 0.05, false))
  group.add(box(width, 0.06, 0.1, MAT.steelDark, 0, 0.05, depth / 2 - 0.05, false))
  group.add(box(0.1, 0.06, depth, MAT.steelDark, -width / 2 + 0.05, 0.05, 0, false))
  group.add(box(0.1, 0.06, depth, MAT.steelDark, width / 2 - 0.05, 0.05, 0, false))
  const bars = Math.max(6, Math.floor(width / 0.14))
  for (let index = 1; index < bars; index += 1) {
    const px = -width / 2 + (width / bars) * index
    group.add(box(0.035, 0.045, depth - 0.16, MAT.steel, px, 0.06, 0, false))
  }
  group.position.set(x, 0, z)
  return group
}

/** 地面标识线（黄色安全通道）。 */
function markRect(x: number, z: number, width: number, depth: number, material: THREE.Material = MAT.mark): THREE.Group {
  const group = new THREE.Group()
  const thickness = 0.09
  group.add(box(width, 0.02, thickness, material, 0, 0.012, -depth / 2, false))
  group.add(box(width, 0.02, thickness, material, 0, 0.012, depth / 2, false))
  group.add(box(thickness, 0.02, depth, material, -width / 2, 0.012, 0, false))
  group.add(box(thickness, 0.02, depth, material, width / 2, 0.012, 0, false))
  group.position.set(x, 0, z)
  return group
}

/** 中文铭牌 Sprite（材质标记为临时对象，重建场景时释放）。 */
function label(text: string, x: number, y: number, z: number, tone = '#1c6ea4', scale = 2.2): THREE.Sprite {
  const canvas = document.createElement('canvas')
  canvas.width = 512
  canvas.height = 128
  const ctx = canvas.getContext('2d')
  if (ctx != null) {
    ctx.clearRect(0, 0, 512, 128)
    ctx.fillStyle = 'rgba(12,24,38,0.86)'
    ctx.fillRect(6, 6, 500, 116)
    ctx.strokeStyle = tone
    ctx.lineWidth = 5
    ctx.strokeRect(6, 6, 500, 116)
    ctx.fillStyle = '#eaf3fb'
    ctx.font = 'bold 56px "Microsoft YaHei", "PingFang SC", sans-serif'
    ctx.textAlign = 'center'
    ctx.textBaseline = 'middle'
    ctx.fillText(text, 256, 68)
  }
  const texture = new THREE.CanvasTexture(canvas)
  texture.colorSpace = THREE.SRGBColorSpace
  const material = new THREE.SpriteMaterial({ map: texture, transparent: true, depthWrite: false })
  material.userData.transient = true
  const sprite = new THREE.Sprite(material)
  sprite.position.set(x, y, z)
  sprite.scale.set(scale, scale * 0.25, 1)
  return sprite
}

/** 设备运行指示灯（材质独立，便于逐台控制）。 */
function indicator(): { mesh: THREE.Mesh; material: THREE.MeshStandardMaterial } {
  const material = new THREE.MeshStandardMaterial({
    color: 0x22303a,
    emissive: 0x2b3843,
    emissiveIntensity: 0.08,
    roughness: 0.4,
    metalness: 0.25,
  })
  material.userData.transient = true
  const mesh = new THREE.Mesh(new THREE.SphereGeometry(0.055, 10, 8), material)
  mesh.castShadow = false
  return { mesh, material }
}

/** 液位计：视镜 + 可缩放液柱，随水箱液位变化。 */
function levelGauge(x: number, baseY: number, z: number, height: number, width = 0.16): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, baseY, z)
  group.add(box(width + 0.06, height + 0.08, 0.035, MAT.steelDark, 0, height / 2, 0, false))
  group.add(box(width, height, 0.02, MAT.glass, 0, height / 2, 0.03, false))
  const fillMaterial = new THREE.MeshStandardMaterial({
    color: 0x2f8fd0,
    emissive: 0x1d6fa8,
    emissiveIntensity: 0.45,
    roughness: 0.35,
    metalness: 0.15,
  })
  fillMaterial.userData.transient = true
  const liquidHeight = height - 0.04
  const fill = box(width - 0.03, liquidHeight, 0.02, fillMaterial, 0, liquidHeight / 2, 0.045, false)
  group.add(fill)
  tankGauges.push({ fill, height: liquidHeight })
  for (let index = 1; index < 4; index += 1) {
    group.add(box(width + 0.12, 0.018, 0.02, MAT.steel, 0, (height / 4) * index, 0.05, false))
  }
  return group
}

/* ------------------------------ 设备 ------------------------------ */

/**
 * 离心式冷水机组（双筒体 + 压缩机 + 就地控制箱）。
 * 局部坐标：筒体沿 x 向，冷冻水接管朝 +z，冷却水接管朝 -z。
 */
function chillerUnit(cx: number, cz: number, tag: string, index: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(cx, 0, cz)

  // 混凝土基础 + 减振垫 + 型钢底盘
  group.add(rounded(6.5, 0.16, 3.5, 0.05, MAT.plinth, 0, 0.08, 0))
  for (const dx of [-2.55, 0, 2.55]) {
    for (const dz of [-0.95, 0.95]) {
      group.add(cyl(0.13, 0.13, 0.16, MAT.rubber, dx, 0.24, dz, 12))
    }
  }
  for (const dz of [-1.0, 1.0]) {
    group.add(box(5.95, 0.26, 0.26, MAT.greenDark, 0, 0.42, dz))
  }
  for (const dx of [-2.55, 0, 2.55]) {
    group.add(box(0.24, 0.2, 2.26, MAT.greenDark, dx, 0.4, 0))
  }

  // 蒸发器筒体（前）
  const evaporator = cyl(0.62, 0.62, 4.4, MAT.green, 0, 1.02, 0.64, 28)
  evaporator.rotation.z = Math.PI / 2
  group.add(evaporator)
  for (const dx of [-2.28, 2.28]) {
    const cap = cyl(0.66, 0.66, 0.14, MAT.greenDark, dx, 1.02, 0.64, 28)
    cap.rotation.z = Math.PI / 2
    group.add(cap)
    const waterBox = cyl(0.7, 0.7, 0.42, MAT.greenDark, dx * 1.1, 1.02, 0.64, 28)
    waterBox.rotation.z = Math.PI / 2
    group.add(waterBox)
    group.add(ring(0.64, 0.055, MAT.steel, dx * 1.06, 1.02, 0.64, 'x'))
  }
  for (const dx of [-1.7, -1.05, 1.05, 1.7]) {
    group.add(ring(0.635, 0.035, MAT.steelDark, dx, 1.02, 0.64, 'x'))
  }

  // 冷凝器筒体（后，略高）
  const condenser = cyl(0.56, 0.56, 4.4, MAT.green, 0, 2.02, -0.52, 28)
  condenser.rotation.z = Math.PI / 2
  group.add(condenser)
  for (const dx of [-2.28, 2.28]) {
    const cap = cyl(0.6, 0.6, 0.14, MAT.greenDark, dx, 2.02, -0.52, 28)
    cap.rotation.z = Math.PI / 2
    group.add(cap)
    const waterBox = cyl(0.62, 0.62, 0.38, MAT.greenDark, dx * 1.1, 2.02, -0.52, 28)
    waterBox.rotation.z = Math.PI / 2
    group.add(waterBox)
    group.add(ring(0.58, 0.05, MAT.steel, dx * 1.06, 2.02, -0.52, 'x'))
  }
  for (const dx of [-1.2, 1.2]) {
    group.add(ring(0.575, 0.03, MAT.steelDark, dx, 2.02, -0.52, 'x'))
  }

  // 压缩机组 + 电机
  const compressor = cyl(0.42, 0.42, 1.5, MAT.dark, -0.42, 2.8, -0.52, 22)
  compressor.rotation.z = Math.PI / 2
  group.add(compressor)
  group.add(ring(0.44, 0.06, MAT.steel, -1.18, 2.8, -0.52, 'x'))
  const motor = cyl(0.34, 0.34, 1.02, MAT.steel, 0.92, 2.8, -0.52, 22)
  motor.rotation.z = Math.PI / 2
  group.add(motor)
  group.add(box(0.3, 0.24, 0.3, MAT.dark, 0.6, 3.16, -0.52))
  group.add(box(0.9, 0.3, 0.62, MAT.greenDark, -0.42, 2.42, -0.52))

  // 就地控制箱 + 运行指示灯
  group.add(box(0.82, 0.98, 0.26, MAT.cabinet, 1.18, 1.34, 1.28))
  group.add(box(0.5, 0.3, 0.02, MAT.screen, 1.18, 1.55, 1.42, false))
  for (const dx of [-0.18, 0, 0.18]) {
    group.add(disc(0.035, 0.015, dx === 0 ? MAT.screen : MAT.mark, 1.18 + dx, 1.2, 1.42))
  }
  const light = indicator()
  light.mesh.position.set(1.5, 1.36, 1.43)
  group.add(light.mesh)
  group.add(box(0.3, 0.26, 0.24, MAT.dark, -1.85, 1.68, 0.64))
  group.add(cyl(0.09, 0.09, 0.3, MAT.steel, -2.3, 1.45, 1.05, 12))

  // 接管：蒸发器进出水（+z）、冷凝器进出水（-z）
  group.add(pipe([new THREE.Vector3(1.9, 1.02, 1.18), new THREE.Vector3(1.9, 1.02, 1.72)], 0.16, MAT.pipeBlue))
  group.add(flange(new THREE.Vector3(1.9, 1.02, 1.74), 'z', 0.16, MAT.pipeBlue))
  group.add(pipe([new THREE.Vector3(-1.9, 1.02, 1.18), new THREE.Vector3(-1.9, 1.02, 1.72)], 0.16, MAT.pipeRed))
  group.add(flange(new THREE.Vector3(-1.9, 1.02, 1.74), 'z', 0.16, MAT.pipeRed))
  for (const [dx, material] of [
    [-1.55, MAT.pipeOrange],
    [1.55, MAT.pipeAmber],
  ] as [number, THREE.Material][]) {
    group.add(pipe([new THREE.Vector3(dx, 2.02, -1.02), new THREE.Vector3(dx, 2.02, -1.68)], 0.15, material))
    group.add(flange(new THREE.Vector3(dx, 2.02, -1.7), 'z', 0.15, material))
  }

  group.add(label(`${tag} 冷水机组`, 0, 3.95, 0.2, '#3f9c5a', 2.9))

  const id = `chiller-${index}`
  group.userData.deviceId = id
  devices.push({ id, kind: 'chiller', index, label: `${tag} 冷水机组`, group, light: light.material })
  return group
}

/**
 * 卧式离心水泵组（泵体 + 电机 + 软接头 + 进出口阀门 + 压力表）。
 * 局部坐标：吸入口朝 -z，出口朝上。
 */
function pumpUnit(px: number, pz: number, tag: string, title: string, kind: 'frozenPump' | 'coolingPump', index: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(px, 0, pz)

  group.add(box(2.7, 0.18, 1.7, MAT.plinth, 0, 0.09, 0))
  group.add(box(2.3, 0.12, 1.1, MAT.blueDark, 0, 0.27, 0))
  for (const dx of [-0.95, 0.95]) {
    for (const dz of [-0.42, 0.42]) {
      group.add(cyl(0.12, 0.12, 0.14, MAT.rubber, dx, 0.2, dz, 10))
    }
  }

  // 蜗壳与吸入口
  const volute = cyl(0.4, 0.4, 0.6, MAT.blue, 0, 0.84, -0.3, 24)
  volute.rotation.x = Math.PI / 2
  group.add(volute)
  group.add(ring(0.42, 0.05, MAT.blueDark, 0, 0.84, -0.62, 'z'))
  const inlet = cyl(0.25, 0.25, 0.5, MAT.blueDark, 0, 0.84, -0.9, 20)
  inlet.rotation.x = Math.PI / 2
  group.add(inlet)
  // 出口
  group.add(cyl(0.18, 0.18, 0.38, MAT.blueDark, 0, 1.32, -0.3, 18))
  group.add(flange(new THREE.Vector3(0, 1.5, -0.3), 'y', 0.18, MAT.blueDark))

  // 轴承座、联轴器护罩、电机
  const bracket = cyl(0.2, 0.2, 0.34, MAT.steel, 0, 0.84, 0.12, 18)
  bracket.rotation.x = Math.PI / 2
  group.add(bracket)
  group.add(box(0.4, 0.42, 0.34, MAT.steel, 0, 0.84, 0.42))
  for (const dy of [-0.12, 0, 0.12]) {
    group.add(box(0.34, 0.03, 0.3, MAT.dark, 0, 0.84 + dy, 0.42, false))
  }
  const motor = cyl(0.31, 0.31, 1.05, MAT.blueDark, 0, 0.84, 0.86, 22)
  motor.rotation.x = Math.PI / 2
  group.add(motor)
  for (const dz of [0.66, 0.82, 0.98]) {
    group.add(ring(0.32, 0.028, MAT.steelDark, 0, 0.84, dz, 'z'))
  }
  group.add(box(0.3, 0.22, 0.3, MAT.dark, 0, 1.18, 0.78))
  const fanCover = cyl(0.3, 0.3, 0.12, MAT.steel, 0, 0.84, 1.44, 20)
  fanCover.rotation.x = Math.PI / 2
  group.add(fanCover)

  const light = indicator()
  light.mesh.position.set(0, 1.36, 0.78)
  group.add(light.mesh)

  // 进口橡胶软接头 + 闸阀
  for (const dz of [-1.02, -1.09, -1.16]) {
    group.add(ring(0.27, 0.045, MAT.rubber, 0, 0.84, dz, 'z'))
  }
  group.add(cyl(0.22, 0.22, 0.22, MAT.rubber, 0, 0.84, -1.09, 16))
  group.add(valve(new THREE.Vector3(0, 0.84, -1.44), 'z', 0.155, MAT.blueDark))

  // 出口止回阀 + 蝶阀 + 压力表
  group.add(valve(new THREE.Vector3(0, 1.66, -0.3), 'y', 0.175, MAT.steel))
  group.add(box(0.26, 0.2, 0.26, MAT.steelDark, 0, 1.98, -0.3))
  group.add(pipe([new THREE.Vector3(0, 1.98, -0.3), new THREE.Vector3(0, 2.18, -0.3)], 0.175, MAT.pipeRed))
  group.add(flange(new THREE.Vector3(0, 2.2, -0.3), 'y', 0.175, MAT.pipeRed))
  group.add(gauge(new THREE.Vector3(0.42, 1.36, -0.3), 0.075))
  group.add(pipe([new THREE.Vector3(0, 1.36, -0.3), new THREE.Vector3(0.42, 1.36, -0.3)], 0.03, MAT.steel))
  group.add(gauge(new THREE.Vector3(-0.4, 0.98, -0.72), 0.065))

  group.add(label(`${tag} ${title}`, 0, 2.66, 0.1, '#2f7fc1', 2.0))

  const id = `${kind}-${index}`
  group.userData.deviceId = id
  devices.push({ id, kind, index, label: `${tag} ${title}`, group, light: light.material })
  return group
}

/** 定压罐（立式隔膜罐），带液位视镜。 */
function expansionTank(tx: number, tz: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(tx, 0, tz)
  for (const dx of [-0.42, 0.42]) {
    for (const dz of [-0.42, 0.42]) {
      group.add(box(0.12, 0.5, 0.12, MAT.steelDark, dx, 0.25, dz))
    }
  }
  group.add(cyl(0.5, 0.72, 0.32, MAT.blueDark, 0, 0.62, 0, 26))
  group.add(cyl(0.72, 0.72, 2.0, MAT.blue, 0, 1.78, 0, 26))
  const dome = new THREE.Mesh(new THREE.SphereGeometry(0.72, 26, 14, 0, Math.PI * 2, 0, Math.PI / 2), MAT.blueDark)
  dome.position.y = 2.78
  group.add(applyShadow(dome, true))
  group.add(ring(0.73, 0.04, MAT.steelDark, 0, 1.02, 0, 'y'))
  group.add(ring(0.73, 0.04, MAT.steelDark, 0, 2.52, 0, 'y'))
  group.add(cyl(0.09, 0.09, 0.34, MAT.steel, 0, 3.0, 0, 12))
  group.add(gauge(new THREE.Vector3(0.22, 3.0, 0), 0.09))
  group.add(levelGauge(0, 0.78, 0.74, 1.94, 0.18))
  group.add(pipe([new THREE.Vector3(0, 0.5, 0.4), new THREE.Vector3(0, 0.14, 0.4), new THREE.Vector3(0.9, 0.14, 0.4)], 0.07, MAT.pipeRed))
  group.add(valve(new THREE.Vector3(0.62, 0.14, 0.4), 'x', 0.07, MAT.steel))
  group.add(label('定压罐', 0, 3.5, 0, '#2f7fc1', 1.7))
  return group
}

/** 板式换热器：框架 + 板片组 + 拉杆 + 四只接管。 */
function plateExchanger(ex: number, ez: number, tag: string): THREE.Group {
  const group = new THREE.Group()
  group.position.set(ex, 0, ez)
  group.add(box(2.1, 0.16, 1.5, MAT.plinth, 0, 0.08, 0))
  group.add(box(1.9, 0.12, 1.24, MAT.dark, 0, 0.22, 0))
  group.add(box(0.16, 1.62, 1.2, MAT.dark, -0.62, 1.1, 0))
  group.add(box(0.16, 1.62, 1.2, MAT.steelDark, 0.62, 1.1, 0))
  for (let index = 0; index < 11; index += 1) {
    group.add(box(0.035, 1.42, 1.04, index % 2 === 0 ? MAT.steel : MAT.insulation, -0.46 + index * 0.075, 1.1, 0, false))
  }
  for (const dy of [0.5, 1.72]) {
    for (const dz of [-0.44, 0.44]) {
      const rod = cyl(0.045, 0.045, 1.5, MAT.steel, 0, dy, dz, 10)
      rod.rotation.z = Math.PI / 2
      group.add(rod)
    }
  }
  group.add(cyl(0.14, 0.14, 0.42, MAT.pipeRed, 0.1, 1.72, 0.42, 16))
  group.add(flange(new THREE.Vector3(0.1, 1.94, 0.42), 'y', 0.14, MAT.pipeRed))
  group.add(cyl(0.14, 0.14, 0.36, MAT.pipeRed, 0.1, 0.5, 0.42, 16))
  group.add(cyl(0.13, 0.13, 0.4, MAT.pipeBlue, -0.24, 1.72, -0.42, 16))
  group.add(flange(new THREE.Vector3(-0.24, 1.94, -0.42), 'y', 0.13, MAT.pipeBlue))
  group.add(cyl(0.13, 0.13, 0.34, MAT.pipeBlue, -0.24, 0.5, -0.42, 16))
  group.add(label(tag, 0, 2.42, 0, '#d99a3a', 1.9))
  return group
}

/** 单台控制柜（双门、指示灯、散热格栅）。 */
function cabinetUnit(cx: number, cz: number, rotation = 0, width = 0.9): THREE.Group {
  const group = new THREE.Group()
  group.position.set(cx, 0, cz)
  group.rotation.y = rotation
  group.add(box(width + 0.1, 0.12, 0.72, MAT.dark, 0, 0.06, 0))
  group.add(rounded(width, 2.05, 0.66, 0.03, MAT.cabinet, 0, 1.14, 0))
  group.add(box(width - 0.06, 1.95, 0.02, MAT.cabinet, 0, 1.14, 0.34, false))
  group.add(box(0.012, 1.9, 0.02, MAT.steelDark, 0, 1.14, 0.35, false))
  for (const dx of [-width * 0.22, width * 0.22]) {
    group.add(box(0.05, 0.2, 0.06, MAT.steel, dx, 1.1, 0.37, false))
  }
  for (let index = 0; index < 5; index += 1) {
    group.add(box(width * 0.5, 0.022, 0.02, MAT.dark, 0, 0.42 + index * 0.07, 0.36, false))
  }
  group.add(disc(0.035, 0.015, MAT.screen, -0.14, 1.86, 0.36))
  group.add(disc(0.035, 0.015, MAT.mark, 0, 1.86, 0.36))
  group.add(disc(0.035, 0.015, MAT.dark, 0.14, 1.86, 0.36))
  group.add(box(width - 0.1, 0.06, 0.7, MAT.steelDark, 0, 2.18, 0))
  return group
}

/** 冷却塔：集水盘 + 百叶 + 顶部风机。 */
function coolingTower(tx: number, tz: number, baseY: number, tag: string, index: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(tx, baseY, tz)
  group.add(box(3.7, 0.85, 2.7, MAT.blueDark, 0, 0.42, 0))
  group.add(box(3.4, 0.03, 2.4, MAT.glass, 0, 0.83, 0, false))
  for (const dx of [-1.72, 1.72]) {
    for (const dz of [-1.22, 1.22]) {
      group.add(box(0.14, 1.85, 0.14, MAT.steelDark, dx, 1.76, dz))
    }
  }
  for (let index2 = 0; index2 < 6; index2 += 1) {
    const y = 1.0 + index2 * 0.24
    for (const dz of [-1.22, 1.22]) {
      const slat = box(3.3, 0.16, 0.03, MAT.steel, 0, y, dz, false)
      slat.rotation.x = dz > 0 ? 0.42 : -0.42
      group.add(slat)
    }
    for (const dx of [-1.72, 1.72]) {
      const slat = box(0.03, 0.16, 2.3, MAT.steel, dx, y, 0, false)
      slat.rotation.z = dx > 0 ? 0.42 : -0.42
      group.add(slat)
    }
  }
  group.add(box(3.7, 0.1, 2.7, MAT.steelDark, 0, 2.72, 0))
  for (const dx of [-0.88, 0.88]) {
    const fan = new THREE.Group()
    fan.position.set(dx, 2.86, 0)
    const shroud = new THREE.Mesh(new THREE.CylinderGeometry(0.8, 0.8, 0.26, 26, 1, true), MAT.steelDark)
    shroud.position.y = -0.05
    fan.add(applyShadow(shroud, false))
    const guard = new THREE.Mesh(new THREE.TorusGeometry(0.78, 0.035, 8, 26), MAT.steel)
    guard.rotation.x = Math.PI / 2
    fan.add(guard)
    const hub = cyl(0.12, 0.12, 0.18, MAT.dark, 0, 0.05, 0, 12)
    fan.add(hub)
    for (let bladeIndex = 0; bladeIndex < 4; bladeIndex += 1) {
      const blade = box(0.56, 0.035, 0.26, MAT.steel, 0.34, 0.02, 0.08)
      blade.rotation.y = (bladeIndex / 4) * Math.PI * 2
      blade.rotation.x = 0.32
      fan.add(blade)
    }
    group.add(fan)
    towerFans.push(fan)
  }
  const light = indicator()
  light.mesh.position.set(1.9, 2.24, 1.55)
  group.add(light.mesh)
  group.add(cyl(0.16, 0.16, 0.7, MAT.pipeAmber, -1.85, 0.6, 0.6, 16).rotateZ(Math.PI / 2))
  group.add(flange(new THREE.Vector3(-2.24, 0.6, 0.6), 'x', 0.16, MAT.pipeAmber))
  group.add(cyl(0.14, 0.14, 0.6, MAT.pipeOrange, -1.85, 0.55, -0.55, 16).rotateZ(Math.PI / 2))
  group.add(box(0.06, 2.6, 0.06, MAT.steel, 1.9, 1.3, 1.4, false))
  group.add(box(0.06, 2.6, 0.06, MAT.steel, 1.9, 1.3, 1.7, false))
  for (let rung = 0; rung < 7; rung += 1) {
    group.add(box(0.42, 0.04, 0.04, MAT.steel, 1.9, 0.3 + rung * 0.36, 1.55, false))
  }
  group.add(label(tag, 0, 3.5, 0, '#d99a3a', 1.9))

  const id = `tower-${index}`
  group.userData.deviceId = id
  devices.push({ id, kind: 'tower', index, label: `${tag} 冷却塔`, group, light: light.material })
  return group
}

/** 组合式空调机组（含检修门、过滤段、出风管）。 */
function ahuUnit(ax: number, az: number, rotation = 0): THREE.Group {
  const group = new THREE.Group()
  group.position.set(ax, 0, az)
  group.rotation.y = rotation
  group.add(box(3.6, 0.22, 2.2, MAT.plinth, 0, 0.11, 0))
  group.add(rounded(3.4, 1.7, 2.0, 0.06, MAT.orange, 0, 1.06, 0))
  for (const dx of [-1.05, 0, 1.05]) {
    group.add(box(0.94, 1.5, 0.03, MAT.orangeDark, dx, 1.06, 1.02, false))
    group.add(box(0.06, 0.22, 0.05, MAT.steel, dx + 0.38, 1.0, 1.05, false))
  }
  group.add(box(0.9, 0.8, 0.02, MAT.dark, 1.05, 0.9, 1.04, false))
  for (let index = 0; index < 6; index += 1) {
    group.add(box(0.8, 0.025, 0.02, MAT.steel, 1.05, 0.6 + index * 0.12, 1.05, false))
  }
  group.add(box(1.0, 0.55, 0.9, MAT.orangeDark, 0.95, 2.16, 0))
  group.add(box(0.86, 1.5, 0.8, MAT.steel, 0.95, 3.15, 0))
  group.add(box(0.86, 0.8, 2.0, MAT.steel, 0.95, 3.6, 1.1))
  group.add(box(0.95, 0.1, 0.12, MAT.steelDark, 0.95, 3.6, 2.1, false))
  group.add(label('AHU 空调机组', 0, 4.3, 0.3, '#d99a3a', 2.4))
  return group
}

/** 电缆桥架（梯级式），沿 x 向。 */
function cableTray(xStart: number, xEnd: number, y: number, z: number): THREE.Group {
  const group = new THREE.Group()
  const length = Math.abs(xEnd - xStart)
  const center = (xStart + xEnd) / 2
  for (const dz of [-0.23, 0.23]) {
    group.add(box(length, 0.11, 0.05, MAT.steelDark, center, y, z + dz, false))
  }
  const rungs = Math.max(4, Math.floor(length / 0.36))
  for (let index = 0; index <= rungs; index += 1) {
    group.add(box(0.04, 0.03, 0.5, MAT.steel, xStart + (length / rungs) * index, y - 0.04, z, false))
  }
  for (let x = xStart + 0.6; x < xEnd; x += 4.4) {
    group.add(box(0.1, y, 0.1, MAT.steelDark, x, y / 2, z + 0.34, false))
    group.add(box(0.1, 0.08, 0.8, MAT.steelDark, x, y - 0.1, z, false))
  }
  return group
}

/** 补水机组：补水箱 + 两台补水泵，箱体带液位视镜。 */
function makeupSet(mx: number, mz: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(mx, 0, mz)
  group.add(box(2.6, 0.16, 2.0, MAT.plinth, 0, 0.08, 0))
  group.add(rounded(1.9, 1.3, 1.4, 0.05, MAT.blue, -0.25, 0.82, 0))
  group.add(box(1.96, 0.06, 1.46, MAT.blueDark, -0.25, 1.5, 0, false))
  group.add(cyl(0.1, 0.1, 0.3, MAT.steel, -0.25, 1.66, 0, 12))
  group.add(levelGauge(-0.25, 0.2, 0.72, 1.24, 0.15))
  for (const dz of [-0.35, 0.35]) {
    const pump = new THREE.Group()
    pump.position.set(1.0, 0, dz)
    pump.add(box(0.7, 0.12, 0.5, MAT.blueDark, 0, 0.22, 0))
    const body = cyl(0.2, 0.2, 0.5, MAT.blue, 0, 0.5, 0, 18)
    body.rotation.x = Math.PI / 2
    pump.add(body)
    const motor = cyl(0.16, 0.16, 0.42, MAT.blueDark, 0, 0.5, 0.5, 16)
    motor.rotation.x = Math.PI / 2
    pump.add(motor)
    pump.add(cyl(0.09, 0.09, 0.5, MAT.steel, 0, 0.78, 0, 12))
    group.add(pump)
  }
  group.add(pipe([new THREE.Vector3(0.7, 0.5, -0.35), new THREE.Vector3(0.3, 0.5, -0.35), new THREE.Vector3(0.3, 0.4, -0.7)], 0.06, MAT.pipeRed))
  group.add(label('补水定压', 0, 2.1, 0, '#2f7fc1', 1.9))
  return group
}

/** 墙面钢制双开门。 */
function wallDoor(dx: number, dz: number, width = 2.6, height = 2.5): THREE.Group {
  const group = new THREE.Group()
  group.position.set(dx, 0, dz)
  group.add(box(width + 0.3, height + 0.2, 0.16, MAT.wallTrim, 0, height / 2, 0, false))
  group.add(box(width, height, 0.1, MAT.steelDark, 0, height / 2, 0.06))
  group.add(box(width / 2 - 0.04, height - 0.16, 0.04, MAT.steel, -width / 4, height / 2, 0.12, false))
  group.add(box(width / 2 - 0.04, height - 0.16, 0.04, MAT.steel, width / 4, height / 2, 0.12, false))
  group.add(box(0.05, 0.34, 0.06, MAT.dark, -0.08, 1.1, 0.16, false))
  group.add(box(0.05, 0.34, 0.06, MAT.dark, 0.08, 1.1, 0.16, false))
  for (let index = 0; index < 3; index += 1) {
    group.add(box(width - 0.3, 0.05, 0.02, MAT.steelDark, 0, 0.5 + index * 0.72, 0.09, false))
  }
  return group
}

/** 消火栓箱。 */
function hydrantBox(hx: number, hy: number, hz: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(hx, hy, hz)
  group.add(box(0.7, 0.9, 0.24, MAT.markRed, 0, 0, 0, false))
  group.add(box(0.6, 0.24, 0.02, MAT.glass, 0, 0.18, 0.13, false))
  group.add(box(0.05, 0.18, 0.03, MAT.steel, 0.2, -0.2, 0.14, false))
  return group
}

/** 冷却塔钢平台。 */
function steelPlatform(cx: number, cz: number, width: number, depth: number, top: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(cx, 0, cz)
  group.add(box(width, 0.16, depth, MAT.steelDark, 0, top, 0))
  for (const dx of [-width / 2 + 0.2, width / 2 - 0.2]) {
    for (const dz of [-depth / 2 + 0.2, depth / 2 - 0.2]) {
      group.add(box(0.16, top, 0.16, MAT.steelDark, dx, top / 2, dz))
    }
  }
  for (let index = 0; index < 6; index += 1) {
    group.add(box(width - 0.4, 0.06, 0.05, MAT.steel, 0, top - 0.14, -depth / 2 + 0.5 + index * (depth - 1) / 5, false))
  }
  group.add(box(width, 0.06, 0.05, MAT.mark, 0, top + 0.11, depth / 2 - 0.1, false))
  return group
}

/* ------------------------------ 布局与场景 ------------------------------ */

const CHILLER_PITCH = 7.9
const PUMP_PITCH = 6.9
const TOWER_PITCH = 4.8
const CHILLER_Z = -8.6
const FROZEN_PUMP_Z = -3.0
const COOLING_PUMP_Z = -12.2
const CWR_Z = -10.6
const CWS_Z = -13.8
const SUPPLY_Z = 3.6
const RETURN_Z = 5.15
const HEADER_Y = 2.55
const TOWER_Z = -14.2
const TOWER_BASE_Y = 3.4

interface PlantLayout {
  width: number
  rowWidth: number
  rowCenter: number
  rowLeft: number
  roomLeft: number
  roomRight: number
  rightStart: number
  chillerXs: number[]
  frozenPumpXs: number[]
  coolingPumpXs: number[]
  towerXs: number[]
  platformX: number
  platformWidth: number
  tankX: number
  makeupX: number
  plateXs: number[]
  cabinetX: number
  ahuXs: number[]
  headerStartX: number
  headerEndX: number
  coolingHeaderEndX: number
}

interface FlowArrow {
  mesh: THREE.Mesh
  start: number
  end: number
  speed: number
  offset: number
  active: () => boolean
}

function centeredXs(count: number, pitch: number, center: number): number[] {
  const span = (count - 1) * pitch
  return Array.from({ length: count }, (_, index) => center - span / 2 + index * pitch)
}

/** 按设备数量推算机房尺寸与各行排布，数量变化时整机重排。 */
function computeLayout(cfg: PlantConfig): PlantLayout {
  const chillerWidth = 6.5 + (cfg.chillerCount - 1) * CHILLER_PITCH
  const pumpWidth = 2.7 + (Math.max(cfg.frozenPumpCount, cfg.coolingPumpCount) - 1) * PUMP_PITCH
  const rowWidth = Math.max(chillerWidth, pumpWidth, 18)
  const towerWidth = 3.7 + (cfg.coolingTowerCount - 1) * TOWER_PITCH
  const width = Math.max(rowWidth + 17.5, towerWidth + 20, 42)
  const roomLeft = -width / 2
  const roomRight = width / 2
  const rowLeft = roomLeft + 3.5
  const rowCenter = rowLeft + rowWidth / 2
  const rightStart = rowLeft + rowWidth + 1

  let cursor = rightStart
  const tankX = cursor + 0.75
  cursor += 2.8
  const plateXs = [cursor + 1.05, cursor + 3.85]
  cursor += 6.9
  const makeupX = cursor + 1.3

  const platformWidth = towerWidth + 1.8
  const platformX = roomLeft + 0.9 + platformWidth / 2

  const chillerXs = centeredXs(cfg.chillerCount, CHILLER_PITCH, rowCenter)
  const frozenPumpXs = centeredXs(cfg.frozenPumpCount, PUMP_PITCH, rowCenter)
  const coolingPumpXs = centeredXs(cfg.coolingPumpCount, PUMP_PITCH, rowCenter)

  return {
    width,
    rowWidth,
    rowCenter,
    rowLeft,
    roomLeft,
    roomRight,
    rightStart,
    chillerXs,
    frozenPumpXs,
    coolingPumpXs,
    towerXs: centeredXs(cfg.coolingTowerCount, TOWER_PITCH, platformX),
    platformX,
    platformWidth,
    tankX,
    makeupX,
    plateXs,
    cabinetX: roomRight - 1.1,
    ahuXs: [roomRight - 11.2, roomRight - 7.1],
    headerStartX: roomLeft + 2.4,
    headerEndX: roomRight - 3.8,
    coolingHeaderEndX: Math.max(rightStart + 1.2, Math.max(...chillerXs) + 3, Math.max(...coolingPumpXs) + 2),
  }
}

/** 管道上方流动箭头：设备运行时沿水流方向循环移动。 */
function addFlowArrows(
  parent: THREE.Group,
  startX: number,
  endX: number,
  y: number,
  z: number,
  color: number,
  active: () => boolean,
): void {
  const material = new THREE.MeshStandardMaterial({
    color,
    emissive: color,
    emissiveIntensity: 0.9,
    roughness: 0.35,
    metalness: 0.1,
    transparent: true,
    opacity: 0.92,
  })
  material.userData.transient = true
  const count = Math.max(4, Math.min(10, Math.round(Math.abs(endX - startX) / 4)))
  const length = Math.abs(endX - startX)
  const step = length / count
  const geometry = new THREE.ConeGeometry(0.11, 0.3, 4)
  for (let index = 0; index < count; index += 1) {
    const mesh = new THREE.Mesh(geometry, material)
    mesh.position.set(startX + Math.sign(endX - startX) * step * (index + 0.5), y, z)
    mesh.rotation.z = endX > startX ? -Math.PI / 2 : Math.PI / 2
    mesh.castShadow = false
    mesh.receiveShadow = false
    parent.add(mesh)
    flowArrows.push({ mesh, start: startX, end: endX, speed: 3.2, offset: step * index, active })
  }
}

function buildIsoScene(cfg: PlantConfig): THREE.Group {
  const layout = computeLayout(cfg)
  sceneWidth = layout.width
  const group = new THREE.Group()
  const v = (x: number, y: number, z: number): THREE.Vector3 => new THREE.Vector3(x, y, z)
  const chillerWidth = 6.5 + (cfg.chillerCount - 1) * CHILLER_PITCH
  const pumpWidth = 2.7 + (Math.max(cfg.frozenPumpCount, cfg.coolingPumpCount) - 1) * PUMP_PITCH

  // 混凝土基座与楼面
  group.add(rounded(layout.width, 1.0, 34, 0.5, MAT.slab, 0, -0.5, 0))
  group.add(rounded(layout.width + 0.8, 0.5, 34.8, 0.4, MAT.slabEdge, 0, -1.25, 0))
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(layout.width - 0.4, 33.6), MAT.floor)
  floor.rotation.x = -Math.PI / 2
  floor.position.y = 0.012
  floor.receiveShadow = true
  group.add(floor)

  // 墙体与构造
  group.add(box(layout.width, 3.6, 0.5, MAT.wall, 0, 1.8, -16.7))
  group.add(box(layout.width + 0.2, 0.14, 0.72, MAT.wallTrim, 0, 3.66, -16.7))
  group.add(box(layout.width, 0.85, 0.05, MAT.wallTrim, 0, 0.44, -16.43, false))
  const ribCount = Math.max(3, Math.round(layout.width / 8.8))
  for (let index = 0; index <= ribCount; index += 1) {
    const x = layout.roomLeft + 0.8 + ((layout.width - 1.6) / ribCount) * index
    group.add(box(0.5, 3.6, 0.64, MAT.wallTrim, x, 1.8, -16.62))
  }
  group.add(box(0.5, 3.6, 20, MAT.wall, layout.roomLeft - 0.25, 1.8, -6.5))
  group.add(box(0.72, 0.14, 20.2, MAT.wallTrim, layout.roomLeft - 0.25, 3.66, -6.5))
  for (const ratio of [0.24, 0.62]) {
    group.add(wallDoor(layout.roomLeft + layout.width * ratio, -16.4))
  }
  for (const ratio of [0.16, 0.46, 0.78]) {
    const x = layout.roomLeft + layout.width * ratio
    group.add(box(2.0, 0.95, 0.1, MAT.steelDark, x, 2.75, -16.42, false))
    group.add(box(1.86, 0.8, 0.06, MAT.glass, x, 2.75, -16.36, false))
    group.add(box(0.06, 0.9, 0.14, MAT.steel, x, 2.75, -16.38, false))
  }
  group.add(hydrantBox(layout.rowLeft + 3.2, 1.45, -16.36))

  // 地面标识与排水沟
  group.add(markRect(layout.rowCenter, CHILLER_Z, chillerWidth + 1.2, 4.8))
  group.add(markRect(layout.rowCenter, -2.95, pumpWidth + 2.4, 3.7))
  group.add(markRect(layout.cabinetX, -6.7, 1.5, 4.6, MAT.mark))
  const dashCount = Math.max(8, Math.floor((layout.headerEndX - layout.headerStartX) / 1.25))
  for (let index = 0; index < dashCount; index += 1) {
    group.add(box(0.9, 0.02, 0.1, MAT.mark, layout.headerStartX + index * 1.25, 0.014, 1.5, false))
  }
  group.add(grating(layout.rowCenter - pumpWidth / 2 - 2.2, 0.15, 6.2, 0.62))
  group.add(grating(layout.rowCenter + pumpWidth / 2 + 2.2, 0.15, 6.2, 0.62))
  group.add(grating(layout.ahuXs[0] + 2.2, 9.8, 5.2, 0.55))

  // 冷水机组
  layout.chillerXs.forEach((x, index) => {
    group.add(chillerUnit(x, CHILLER_Z, `CH-${index + 1}`, index))
  })

  // 冷冻水泵（一次泵）
  layout.frozenPumpXs.forEach((x, index) => {
    group.add(pumpUnit(x, FROZEN_PUMP_Z, `FP-${index + 1}`, '冷冻水泵', 'frozenPump', index))
  })

  // 机组出水低压集管 → 泵吸入
  const suctionStart = Math.min(...layout.chillerXs.map((x) => x - 1.9)) - 1.2
  const suctionEnd = Math.max(...layout.frozenPumpXs) + 1.6
  group.add(pipe([v(suctionStart, 1.02, -5.4), v(suctionEnd, 1.02, -5.4)], 0.17, MAT.pipeRed))
  layout.chillerXs.forEach((cx, index) => {
    const x = cx - 1.9
    group.add(pipe([v(x, 1.02, CHILLER_Z + 1.76), v(x, 1.02, -5.4)], 0.16, MAT.pipeRed))
    group.add(valve(v(x, 1.02, -6.24), 'z', 0.155, MAT.pipeRed))
    group.add(flange(v(x, 1.02, -5.62), 'z', 0.16, MAT.pipeRed))
    group.add(gauge(v(x - 0.34, 1.12, -6.7), 0.06))
    if (index === 0) {
      group.add(label('一次泵吸入集管', suctionStart + 1.4, 1.5, -5.4, '#c04a33', 2.0))
    }
  })

  // 泵吸入支管
  for (const x of layout.frozenPumpXs) {
    group.add(
      pipe(
        [v(x, 1.02, -5.4), v(x, 1.02, -4.78), v(x, 0.84, -4.78), v(x, 0.84, -4.62)],
        0.13,
        MAT.pipeRed,
      ),
    )
  }

  // 冷冻水供水干管（红）与回水干管（蓝）
  group.add(pipe([v(layout.headerStartX, HEADER_Y, SUPPLY_Z), v(layout.headerEndX, HEADER_Y, SUPPLY_Z)], 0.23, MAT.pipeRed))
  group.add(pipe([v(layout.headerStartX, HEADER_Y, RETURN_Z), v(layout.headerEndX, HEADER_Y, RETURN_Z)], 0.23, MAT.pipeBlue))
  group.add(flange(v(layout.headerEndX, HEADER_Y, SUPPLY_Z), 'x', 0.23, MAT.pipeRed))
  group.add(flange(v(layout.headerEndX, HEADER_Y, RETURN_Z), 'x', 0.23, MAT.pipeBlue))
  group.add(label('冷冻水供水干管', layout.headerStartX + 3.4, 3.15, SUPPLY_Z, '#c04a33', 2.6))
  group.add(label('冷冻水回水干管', layout.headerStartX + 3.4, 3.62, RETURN_Z, '#2f7fc1', 2.6))

  // 泵出口 → 供水干管
  for (const x of layout.frozenPumpXs) {
    group.add(
      pipe([v(x, 2.22, -3.3), v(x, HEADER_Y, -3.3), v(x, HEADER_Y, SUPPLY_Z)], 0.14, MAT.pipeRed),
    )
    group.add(valve(v(x, 2.22, -2.72), 'y', 0.14, MAT.pipeRed))
    group.add(flange(v(x, HEADER_Y, 3.24), 'z', 0.14, MAT.pipeRed))
    group.add(gauge(v(x + 0.32, 2.34, -3.1), 0.06))
  }

  // 回水支管：干管跨过泵组接机组蒸发器进口
  layout.chillerXs.forEach((cx) => {
    const x = cx + 1.9
    group.add(
      pipe(
        [
          v(x, HEADER_Y, RETURN_Z),
          v(x, 3.55, RETURN_Z),
          v(x, 3.55, -6.2),
          v(x, 1.02, -6.2),
          v(x, 1.02, CHILLER_Z + 1.76),
        ],
        0.15,
        MAT.pipeBlue,
      ),
    )
    group.add(valve(v(x, 3.2, RETURN_Z), 'y', 0.15, MAT.pipeBlue))
    group.add(gauge(v(x + 0.3, 1.4, -6.4), 0.06))
  })

  // 管道支吊架
  for (let x = layout.headerStartX + 2; x < layout.headerEndX - 1; x += 5) {
    group.add(pipeStand(v(x, 0, SUPPLY_Z), 2.31))
  }
  for (let x = layout.headerStartX + 4.5; x < layout.headerEndX - 1; x += 5) {
    group.add(pipeStand(v(x, 0, RETURN_Z), 2.31))
  }

  // 冷却水系统：冷凝器供水/回水干管 + 冷却水泵
  group.add(pipe([v(layout.headerStartX, 2.15, CWR_Z), v(layout.coolingHeaderEndX, 2.15, CWR_Z)], 0.2, MAT.pipeOrange))
  group.add(pipe([v(layout.headerStartX, 2.85, CWS_Z), v(layout.coolingHeaderEndX, 2.85, CWS_Z)], 0.2, MAT.pipeAmber))
  group.add(label('冷却水供水', layout.headerStartX + 1.6, 2.62, CWR_Z, '#d08b2c', 2.2))
  group.add(label('冷却水回水', layout.headerStartX + 1.6, 3.32, CWS_Z, '#a9721f', 2.2))
  for (const cx of layout.chillerXs) {
    const sx = cx - 1.55
    const rx = cx + 1.55
    group.add(
      pipe(
        [
          v(sx, 2.15, CWR_Z),
          v(sx, 2.15, -10.95),
          v(sx, 2.02, -10.95),
          v(sx, 2.02, CHILLER_Z - 1.72),
        ],
        0.14,
        MAT.pipeOrange,
      ),
    )
    group.add(valve(v(sx, 2.15, -11.6), 'z', 0.14, MAT.pipeOrange))
    group.add(
      pipe(
        [
          v(rx, 2.02, CHILLER_Z - 1.72),
          v(rx, 2.02, -11.2),
          v(rx, 2.85, -11.2),
          v(rx, 2.85, CWS_Z),
        ],
        0.14,
        MAT.pipeAmber,
      ),
    )
  }
  layout.coolingPumpXs.forEach((x, index) => {
    group.add(pumpUnit(x, COOLING_PUMP_Z, `CP-${index + 1}`, '冷却水泵', 'coolingPump', index))
  })
  for (const x of layout.coolingPumpXs) {
    group.add(
      pipe(
        [v(x, 0.84, -13.64), v(x, 0.84, -13.0), v(x, 2.15, -13.0), v(x, 2.15, CWR_Z)],
        0.12,
        MAT.pipeOrange,
      ),
    )
    group.add(
      pipe(
        [v(x, 2.22, -12.5), v(x, 3.25, -12.5), v(x, 3.25, -14.6), v(x, 2.85, -14.6), v(x, 2.85, CWS_Z)],
        0.12,
        MAT.pipeAmber,
      ),
    )
  }
  for (let x = layout.headerStartX + 2; x < layout.coolingHeaderEndX - 1; x += 6) {
    group.add(pipeStand(v(x, 0, CWR_Z), 1.91))
  }
  for (let x = layout.headerStartX + 4; x < layout.coolingHeaderEndX - 1; x += 6) {
    group.add(pipeStand(v(x, 0, CWS_Z), 2.61))
  }

  // 冷却塔平台与冷却塔
  group.add(steelPlatform(layout.platformX, TOWER_Z, layout.platformWidth, 4.2, TOWER_BASE_Y))
  layout.towerXs.forEach((x, index) => {
    group.add(coolingTower(x, TOWER_Z, TOWER_BASE_Y, `CT-${index + 1}`, index))
  })
  for (const tx of layout.towerXs) {
    for (const [x, fromZ, fromY, toZ, material] of [
      [tx - 1.3, CWR_Z, 2.15, -13.2, MAT.pipeOrange],
      [tx + 1.3, CWS_Z, 2.85, -13.4, MAT.pipeAmber],
    ] as [number, number, number, number, THREE.Material][]) {
      group.add(
        pipe([v(x, fromY, fromZ), v(x, 4.05, fromZ), v(x, 4.05, toZ)], 0.16, material),
      )
    }
  }

  // 定压罐 + 补水机组
  group.add(expansionTank(layout.tankX, -9.4))
  group.add(
    pipe(
      [
        v(layout.tankX + 0.9, 0.14, -9.0),
        v(layout.tankX + 0.9, 0.14, 1.5),
        v(layout.tankX + 0.9, 1.25, 1.5),
        v(layout.tankX + 0.9, 1.25, RETURN_Z),
        v(layout.tankX + 0.9, HEADER_Y, RETURN_Z),
      ],
      0.1,
      MAT.pipeBlue,
    ),
  )
  group.add(makeupSet(layout.makeupX, -9.2))

  // 板式换热器（与冷冻水干管旁通）
  layout.plateXs.forEach((ex, index) => {
    group.add(plateExchanger(ex, 0.2, `HE-${index + 1}`))
    group.add(pipe([v(ex + 0.1, 1.96, 0.62), v(ex + 0.1, HEADER_Y, 0.62), v(ex + 0.1, HEADER_Y, SUPPLY_Z)], 0.11, MAT.pipeRed))
    group.add(
      pipe(
        [v(ex - 0.24, 1.96, -0.22), v(ex - 0.24, 3.05, -0.22), v(ex - 0.24, 3.05, RETURN_Z), v(ex - 0.24, HEADER_Y, RETURN_Z)],
        0.11,
        MAT.pipeBlue,
      ),
    )
  })

  // 控制柜列 + 电缆桥架
  ;[-8.2, -7.2, -6.2, -5.2].forEach((z, index) => {
    group.add(cabinetUnit(layout.cabinetX, z, -Math.PI / 2))
    group.add(box(0.1, 0.1, 0.36, MAT.dark, layout.cabinetX - 0.34, 2.24, z, false))
    if (index === 1) {
      group.add(label('控制柜 / 低压配电', layout.cabinetX + 1.2, 2.95, -6.7, '#2f7fc1', 2.2))
    }
  })
  group.add(box(1.0, 0.1, 4.2, MAT.dark, layout.cabinetX, 0.05, -6.7, false))
  group.add(cableTray(layout.headerStartX, layout.rightStart, 4.35, -6.4))

  // 组合式空调机组
  layout.ahuXs.forEach((x) => {
    group.add(ahuUnit(x, 12.4, Math.PI))
  })

  // 干管末端立管（接空调末端）
  const riserX = layout.headerStartX + 0.4
  group.add(pipe([v(riserX, HEADER_Y, SUPPLY_Z), v(riserX, 4.7, SUPPLY_Z), v(riserX - 2.0, 4.7, SUPPLY_Z)], 0.23, MAT.pipeRed))
  group.add(pipe([v(riserX, HEADER_Y, RETURN_Z), v(riserX, 4.95, RETURN_Z), v(riserX - 2.0, 4.95, RETURN_Z)], 0.23, MAT.pipeBlue))
  group.add(flange(v(riserX - 1.85, 4.7, SUPPLY_Z), 'x', 0.23, MAT.pipeRed))
  group.add(flange(v(riserX - 1.85, 4.95, RETURN_Z), 'x', 0.23, MAT.pipeBlue))
  group.add(label('至空调末端', riserX - 1.8, 5.75, SUPPLY_Z, '#c04a33', 2.2))
  group.add(label('末端回水', riserX - 1.8, 6.2, RETURN_Z, '#2f7fc1', 2.0))

  // 水流方向箭头
  const frozenFlow = (): boolean =>
    runtime.chillers.some((on) => on) && runtime.frozenPumps.some((on) => on) && runtime.valveOpen > 5
  const coolingFlow = (): boolean =>
    runtime.coolingPumps.some((on) => on) && runtime.towerFan > 0 && runtime.valveOpen > 5
  addFlowArrows(group, layout.headerStartX + 1, layout.headerEndX - 1, HEADER_Y + 0.42, SUPPLY_Z, 0xff8164, frozenFlow)
  addFlowArrows(group, layout.headerEndX - 1, layout.headerStartX + 1, HEADER_Y + 0.42, RETURN_Z, 0x6cb8ff, frozenFlow)
  addFlowArrows(group, layout.headerStartX + 1, layout.coolingHeaderEndX - 1, 2.57, CWR_Z, 0xffb35c, coolingFlow)
  addFlowArrows(group, layout.coolingHeaderEndX - 1, layout.headerStartX + 1, 3.27, CWS_Z, 0xd79a3f, coolingFlow)

  return group
}

/* ------------------------------ 渲染生命周期 ------------------------------ */

function clearDeviceCollections(): void {
  devices = []
  towerFans = []
  valveSpins = []
  tankGauges = []
  flowArrows = []
}

function disposeMaterial(material: THREE.Material | THREE.Material[] | undefined): void {
  if (material == null) {
    return
  }
  if (Array.isArray(material)) {
    material.forEach((item) => disposeMaterial(item))
    return
  }
  if (material.userData.transient !== true) {
    return
  }
  const mapped = material as THREE.MeshStandardMaterial
  mapped.map?.dispose()
  material.dispose()
}

function disposeObject(root: THREE.Object3D): void {
  root.traverse((child) => {
    if ((child as THREE.Sprite).isSprite) {
      disposeMaterial((child as THREE.Sprite).material)
      return
    }
    const mesh = child as THREE.Mesh
    mesh.geometry?.dispose()
    disposeMaterial(mesh.material)
  })
}

function deviceOn(device: DeviceEntry): boolean {
  if (device.kind === 'chiller') {
    return runtime.chillers[device.index] === true
  }
  if (device.kind === 'frozenPump') {
    return runtime.frozenPumps[device.index] === true
  }
  if (device.kind === 'coolingPump') {
    return runtime.coolingPumps[device.index] === true
  }
  return runtime.towerFan > 0
}

function updateShadowBounds(): void {
  if (keyLight == null) {
    return
  }
  const span = Math.max(38, sceneWidth * 0.62)
  keyLight.shadow.camera.left = -span
  keyLight.shadow.camera.right = span
  keyLight.shadow.camera.top = span
  keyLight.shadow.camera.bottom = -span
  keyLight.shadow.camera.updateProjectionMatrix()
}

/** 设备数量或模板变化后重建整场景，旧几何与临时材质一并释放。 */
function rebuildScene(): void {
  if (scene == null) {
    return
  }
  if (isoScene != null) {
    scene.remove(isoScene)
    disposeObject(isoScene)
    isoScene = null
  }
  clearDeviceCollections()
  selected.value = null
  selectedId.value = null
  if (selectionRing != null) {
    selectionRing.visible = false
  }
  isoScene = buildIsoScene(config)
  scene.add(isoScene)
  resize()
}

function updateRuntime(dt: number): void {
  const chillersOn = runtime.chillers.filter((on) => on).length
  const chillersTotal = Math.max(1, runtime.chillers.length)
  const load = chillersOn / chillersTotal

  // 设备指示灯
  for (const device of devices) {
    const on = deviceOn(device)
    const target = on ? 1.35 : 0.06
    device.light.emissiveIntensity += (target - device.light.emissiveIntensity) * Math.min(1, dt * 8)
    if (device.light.userData.on !== on) {
      device.light.userData.on = on
      device.light.emissive.setHex(on ? 0x3ddc84 : 0x2b3843)
    }
  }

  // 冷却塔风机转速跟随控制值
  const fanRatio = runtime.towerFan / 100
  for (const fan of towerFans) {
    fan.rotation.y += dt * (0.4 + fanRatio * 9)
  }

  // 阀门手轮随开度旋转
  const openRatio = runtime.valveOpen / 100
  for (const spin of valveSpins) {
    spin.rotation.y = openRatio * Math.PI * 1.5
  }

  // 水箱液位：定压补水运行时上升，停止时缓慢下降
  sim.level = THREE.MathUtils.clamp(sim.level + (runtime.makeup ? 0.85 : -0.16) * dt, 12, 97)
  for (const gaugeItem of tankGauges) {
    const ratio = sim.level / 100
    gaugeItem.fill.scale.y = Math.max(0.02, ratio)
    gaugeItem.fill.position.y = (gaugeItem.height * ratio) / 2
  }

  // 供回水温度随冷机负载缓慢趋近
  const supplyTarget = chillersOn > 0 && runtime.valveOpen > 5 ? 6.8 + (1 - load) * 3.4 : 26.8
  sim.supplyTemp += (supplyTarget - sim.supplyTemp) * Math.min(1, dt * 0.35)
  const returnTarget = sim.supplyTemp + (chillersOn > 0 ? 4.2 + (1 - load) * 1.6 : 0.8)
  sim.returnTemp += (returnTarget - sim.returnTemp) * Math.min(1, dt * 0.35)

  // 水流方向箭头
  for (const arrow of flowArrows) {
    const active = arrow.active()
    arrow.mesh.visible = active
    if (!active) {
      continue
    }
    const length = Math.abs(arrow.end - arrow.start)
    arrow.offset = (arrow.offset + dt * arrow.speed) % length
    arrow.mesh.position.x = arrow.start + Math.sign(arrow.end - arrow.start) * arrow.offset
  }

  // 面板读数节流刷新，避免每帧触发重渲染
  sim.syncTimer += dt
  if (sim.syncTimer > 0.3) {
    sim.syncTimer = 0
    metrics.supplyTemp = sim.supplyTemp
    metrics.returnTemp = sim.returnTemp
    metrics.level = sim.level
  }
}

function animate(): void {
  frameHandle = requestAnimationFrame(animate)
  if (renderer == null || scene == null || camera == null) {
    return
  }
  const dt = Math.min(0.05, clock?.getDelta() ?? 0)
  const elapsed = clock?.elapsedTime ?? 0
  updateRuntime(dt)
  if (selectionRing != null && selectionRing.visible) {
    selectionRing.rotation.z = elapsed * 0.9
    const material = selectionRing.material as THREE.MeshStandardMaterial
    material.emissiveIntensity = 0.6 + Math.sin(elapsed * 3) * 0.25
  }
  controls?.update()
  renderer.render(scene, camera)
}

function resize(): void {
  const host = hostEl.value
  if (host == null || renderer == null || camera == null) {
    return
  }
  const width = Math.max(1, host.clientWidth)
  const height = Math.max(1, host.clientHeight)
  const aspect = width / height
  const halfHeight = 12.4
  camera.left = -halfHeight * aspect
  camera.right = halfHeight * aspect
  camera.top = halfHeight
  camera.bottom = -halfHeight
  const zoomByWidth = (2 * halfHeight * aspect) / (sceneWidth * 1.12)
  const zoomByHeight = (2 * halfHeight) / 28.8
  camera.zoom = THREE.MathUtils.clamp(Math.min(zoomByWidth, zoomByHeight), 0.5, 1.02)
  camera.updateProjectionMatrix()
  renderer.setSize(width, height)
  updateShadowBounds()
  applyPanelShift()
}

/** 面板展开时把模型整体左移，位移不超过画布余量，避免左侧被裁切。 */
function applyPanelShift(): void {
  const host = hostEl.value
  if (host == null || camera == null || controls == null) {
    return
  }
  const aspect = Math.max(1, host.clientWidth) / Math.max(1, host.clientHeight)
  const visibleWidth = (2 * 12.4 * aspect) / camera.zoom
  const worldPerPixel = visibleWidth / Math.max(1, host.clientWidth)
  const desired = panelOpen.value ? Math.min(232, host.clientWidth * 0.34) * 0.5 * worldPerPixel : 0
  const margin = Math.max(0, (visibleWidth - sceneWidth) / 2 - 2.5)
  const targetShift = Math.min(desired, margin)
  const delta = targetShift - appliedShift
  appliedShift = targetShift
  if (Math.abs(delta) < 1e-4) {
    return
  }
  controls.target.x += delta
  camera.position.x += delta
  controls.update()
}

/* ------------------------------ 设备点选 ------------------------------ */

let pointerDown: { x: number; y: number } | null = null

function onPointerDown(event: PointerEvent): void {
  pointerDown = { x: event.clientX, y: event.clientY }
}

function onClick(event: MouseEvent): void {
  if (pointerDown != null) {
    const moved = Math.hypot(event.clientX - pointerDown.x, event.clientY - pointerDown.y)
    pointerDown = null
    if (moved > 6) {
      return
    }
  }
  pickDevice(event)
}

function pickDevice(event: MouseEvent): void {
  const host = hostEl.value
  if (host == null || renderer == null || camera == null) {
    return
  }
  const rect = renderer.domElement.getBoundingClientRect()
  const ndc = new THREE.Vector2(
    ((event.clientX - rect.left) / Math.max(1, rect.width)) * 2 - 1,
    -((event.clientY - rect.top) / Math.max(1, rect.height)) * 2 + 1,
  )
  const raycaster = new THREE.Raycaster()
  raycaster.setFromCamera(ndc, camera)
  const hits = raycaster.intersectObjects(devices.map((item) => item.group), true)
  const hit = hits[0]
  if (hit == null) {
    selectedId.value = null
    selected.value = null
    if (selectionRing != null) {
      selectionRing.visible = false
    }
    return
  }
  let node: THREE.Object3D | null = hit.object
  let deviceId: string | null = null
  while (node != null && deviceId == null) {
    const value = node.userData.deviceId
    deviceId = typeof value === 'string' ? value : null
    node = node.parent
  }
  const device = devices.find((item) => item.id === deviceId)
  if (device == null) {
    return
  }
  selectedId.value = device.id
  selected.value = device
  const hostRect = host.getBoundingClientRect()
  cardPos.x = THREE.MathUtils.clamp(event.clientX - hostRect.left + 14, 12, Math.max(12, hostRect.width - 240))
  cardPos.y = THREE.MathUtils.clamp(event.clientY - hostRect.top + 14, 12, Math.max(12, hostRect.height - 216))
  if (selectionRing != null) {
    const scale = device.kind === 'chiller' ? 1.4 : device.kind === 'tower' ? 0.88 : 0.62
    selectionRing.position.set(device.group.position.x, 0.06, device.group.position.z)
    selectionRing.scale.setScalar(scale)
    selectionRing.visible = true
  }
}

/* ------------------------------ 初始化与销毁 ------------------------------ */

function init(): void {
  const host = hostEl.value
  if (host == null) {
    return
  }
  for (const node of [...host.querySelectorAll('canvas')]) {
    node.remove()
  }
  const width = Math.max(1, host.clientWidth)
  const height = Math.max(1, host.clientHeight)

  scene = new THREE.Scene()
  camera = new THREE.OrthographicCamera(-20, 20, 14, -14, 0.1, 400)

  try {
    renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
  } catch {
    renderer = null
    return
  }
  renderer.setPixelRatio(Math.min(2, window.devicePixelRatio))
  renderer.setSize(width, height)
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 0.86
  host.appendChild(renderer.domElement)

  const pmrem = new THREE.PMREMGenerator(renderer)
  const environment = new RoomEnvironment()
  scene.environment = pmrem.fromScene(environment, 0.04).texture
  scene.environmentIntensity = 0.5
  environment.dispose()
  pmrem.dispose()

  scene.add(new THREE.HemisphereLight(0xe8f4ff, 0x1a222c, 0.5))
  scene.add(new THREE.AmbientLight(0xdfeaf5, 0.22))
  keyLight = new THREE.DirectionalLight(0xffffff, 1.3)
  keyLight.position.set(30, 40, 26)
  keyLight.castShadow = true
  keyLight.shadow.mapSize.set(2048, 2048)
  keyLight.shadow.camera.near = 1
  keyLight.shadow.camera.far = 160
  keyLight.shadow.bias = -0.0005
  scene.add(keyLight)

  const fill = new THREE.DirectionalLight(0x9ecbff, 0.45)
  fill.position.set(-30, 22, -18)
  scene.add(fill)

  clearDeviceCollections()
  isoScene = buildIsoScene(config)
  scene.add(isoScene)

  const ringMaterial = new THREE.MeshStandardMaterial({
    color: 0x2eccd0,
    emissive: 0x2eccd0,
    emissiveIntensity: 0.8,
    roughness: 0.3,
    metalness: 0.2,
    transparent: true,
    opacity: 0.85,
  })
  ringMaterial.userData.transient = true
  selectionRing = new THREE.Mesh(new THREE.TorusGeometry(2.6, 0.07, 8, 64), ringMaterial)
  selectionRing.rotation.x = -Math.PI / 2
  selectionRing.position.y = 0.06
  selectionRing.visible = false
  scene.add(selectionRing)

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.enablePan = false
  controls.minZoom = 0.5
  controls.maxZoom = 2.8
  controls.maxPolarAngle = Math.PI * 0.46
  controls.autoRotate = false

  camera.position.set(46, 42, 46)
  camera.zoom = 0.92
  controls.target.set(0, 1.4, 0)
  camera.updateProjectionMatrix()
  controls.update()

  renderer.domElement.addEventListener('pointerdown', onPointerDown)
  renderer.domElement.addEventListener('click', onClick)

  clock = new THREE.Clock()
  resize()
  animate()
  observer = new ResizeObserver(() => resize())
  observer.observe(host)
}

function dispose(): void {
  if (frameHandle != null) {
    cancelAnimationFrame(frameHandle)
    frameHandle = null
  }
  observer?.disconnect()
  observer = null
  controls?.dispose()
  controls = null
  if (renderer != null) {
    renderer.domElement.removeEventListener('pointerdown', onPointerDown)
    renderer.domElement.removeEventListener('click', onClick)
  }
  if (scene != null) {
    disposeObject(scene)
    scene = null
  }
  if (renderer != null) {
    renderer.forceContextLoss()
    renderer.dispose()
    renderer.domElement.remove()
    renderer = null
  }
  camera = null
  clock = null
  isoScene = null
  keyLight = null
  selectionRing = null
  pointerDown = null
  appliedShift = 0
  selected.value = null
  clearDeviceCollections()
}

watch(panelOpen, () => {
  applyPanelShift()
})

onMounted(() => {
  syncRuntimeArrays()
  init()
})

onBeforeUnmount(() => {
  dispose()
})

</script>

<style scoped>
.iso-plant {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 420px;
  overflow: hidden;
  border-radius: 10px;
  background:
    radial-gradient(ellipse at 50% 0%, rgba(56, 189, 248, 0.14), transparent 58%),
    linear-gradient(165deg, #0c1728 0%, #0a1420 55%, #0b1a2c 100%);
}

.iso-plant :deep(canvas) {
  display: block;
  cursor: pointer;
}

.iso-legend {
  position: absolute;
  left: 12px;
  bottom: 26px;
  max-width: 58%;
  display: flex;
  flex-wrap: wrap;
  gap: 2px 10px;
  padding: 4px 8px;
  border: 1px solid rgba(70, 108, 143, 0.28);
  border-radius: 6px;
  background: rgba(7, 18, 30, 0.6);
  color: #93a4b8;
  font-size: 11px;
  line-height: 1.7;
  z-index: 2;
  pointer-events: none;
}

.iso-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  white-space: nowrap;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 2px;
}

.dot-green {
  background: #3f9c5a;
}

.dot-blue {
  background: #2f7fc1;
}

.dot-cyan {
  background: #2ea8c9;
}

.dot-orange {
  background: #d99a3a;
}

.dot-red {
  background: #c04a33;
}

.dot-return {
  background: #2d7fc4;
}

.dot-amber {
  background: #a9721f;
}

.iso-tools {
  position: absolute;
  right: 10px;
  top: 8px;
  display: flex;
  gap: 6px;
  z-index: 4;
}

.iso-tool {
  padding: 3px 10px;
  border: 1px solid rgba(94, 143, 190, 0.45);
  border-radius: 5px;
  background: rgba(12, 28, 45, 0.78);
  color: #a9c2da;
  font-size: 11px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.iso-tool:hover {
  border-color: rgba(86, 176, 235, 0.85);
  color: #dff1ff;
}

.iso-tool.active {
  border-color: rgba(63, 196, 214, 0.85);
  background: rgba(24, 76, 104, 0.85);
  color: #d7f6ff;
}

.iso-panel {
  position: absolute;
  right: 10px;
  top: 42px;
  bottom: 34px;
  width: 212px;
  display: flex;
  flex-direction: column;
  border: 1px solid rgba(72, 118, 158, 0.35);
  border-radius: 8px;
  background: rgba(9, 21, 34, 0.82);
  backdrop-filter: blur(6px);
  box-shadow: 0 10px 26px rgba(3, 10, 18, 0.45);
  z-index: 3;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 8px 6px 10px;
  border-bottom: 1px solid rgba(70, 108, 143, 0.3);
  color: #d3e4f4;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.05em;
}

.panel-close {
  border: none;
  background: transparent;
  color: #7c95ac;
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
}

.panel-close:hover {
  color: #d3e4f4;
}

.panel-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 6px 10px 10px;
}

.panel-scroll::-webkit-scrollbar {
  width: 4px;
}

.panel-scroll::-webkit-scrollbar-thumb {
  border-radius: 2px;
  background: rgba(89, 132, 170, 0.45);
}

.panel-block {
  padding: 7px 0 8px;
  border-bottom: 1px dashed rgba(70, 108, 143, 0.22);
}

.panel-block:last-child {
  border-bottom: none;
}

.panel-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin: 0 0 5px;
  color: #b8ccdf;
  font-size: 11px;
}

.panel-title em {
  color: #63d0e0;
  font-style: normal;
  font-size: 11px;
}

.panel-note {
  margin: 4px 0 0;
  color: #6c839a;
  font-size: 10px;
  line-height: 1.5;
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.chip {
  padding: 2px 7px;
  border: 1px solid rgba(86, 116, 143, 0.5);
  border-radius: 4px;
  background: rgba(28, 42, 56, 0.7);
  color: #8ba1b6;
  font-size: 10px;
  cursor: pointer;
  transition: all 0.18s ease;
}

.chip:hover {
  border-color: rgba(110, 176, 220, 0.75);
}

.chip.on {
  border-color: rgba(58, 200, 140, 0.8);
  background: rgba(24, 92, 68, 0.75);
  color: #7ff0bd;
}

.level-track {
  position: relative;
  height: 7px;
  overflow: hidden;
  border-radius: 4px;
  background: rgba(38, 58, 78, 0.85);
}

.level-track i {
  display: block;
  height: 100%;
  border-radius: 4px;
  background: linear-gradient(90deg, #1f7fb8, #45c5e8);
  transition: width 0.35s linear;
}

.iso-panel :deep(.el-slider) {
  padding: 0 4px;
}

.iso-panel :deep(.el-slider__runway) {
  height: 4px;
  margin: 8px 0;
  background: rgba(44, 66, 88, 0.9);
}

.iso-panel :deep(.el-slider__bar) {
  height: 4px;
  background: linear-gradient(90deg, #2e8fc0, #43c7dd);
}

.iso-panel :deep(.el-slider__button) {
  width: 10px;
  height: 10px;
  border: 1px solid #43c7dd;
  background: #0d2233;
}

.iso-card {
  position: absolute;
  width: 226px;
  padding: 8px 10px 9px;
  border: 1px solid rgba(84, 160, 205, 0.5);
  border-radius: 8px;
  background: rgba(8, 22, 35, 0.94);
  box-shadow: 0 12px 28px rgba(2, 8, 16, 0.55);
  z-index: 5;
}

.iso-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
  color: #dcecfa;
  font-size: 12px;
  font-weight: 600;
}

.iso-card-head button {
  border: none;
  background: transparent;
  color: #7c95ac;
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
}

.iso-card-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.iso-card-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 2px 0;
  color: #8fa6ba;
  font-size: 11px;
}

.iso-card-list b {
  color: #7fe0e8;
  font-weight: 500;
}

.iso-card-switch {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px dashed rgba(70, 108, 143, 0.3);
  color: #a9c2da;
  font-size: 11px;
}

.iso-hint {
  position: absolute;
  right: 10px;
  bottom: 8px;
  margin: 0;
  color: #4b5f75;
  font-size: 11px;
  z-index: 2;
  pointer-events: none;
}

.set-counts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
}

.set-count {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  color: #c6d3e0;
  font-size: 12px;
}

.set-tip {
  margin: 14px 0 8px;
  color: #8b9bb0;
  font-size: 12px;
  line-height: 1.6;
}

.set-items {
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 300px;
  overflow-y: auto;
}

.set-items li {
  display: grid;
  grid-template-columns: 28px 86px 1fr 36px;
  align-items: center;
  gap: 8px;
  padding: 3px 0;
}

.set-key {
  color: #c6d3e0;
  font-size: 12px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.set-unit {
  color: #8b9bb0;
  font-size: 12px;
}

</style>
