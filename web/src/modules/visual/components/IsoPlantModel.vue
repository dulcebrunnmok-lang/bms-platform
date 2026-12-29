<template>
  <div ref="hostEl" class="iso-plant">
    <div class="iso-legend">
      <span><i class="dot dot-green"></i>冷水机组</span>
      <span><i class="dot dot-blue"></i>水泵 / 定压罐</span>
      <span><i class="dot dot-orange"></i>冷却塔 / 板换</span>
      <span><i class="dot dot-red"></i>冷冻水供水</span>
      <span><i class="dot dot-cyan"></i>冷冻水回水</span>
      <span><i class="dot dot-amber"></i>冷却水</span>
    </div>
    <p class="iso-hint">拖拽旋转 · 滚轮缩放</p>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import * as THREE from 'three'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js'
import { RoundedBoxGeometry } from 'three/examples/jsm/geometries/RoundedBoxGeometry.js'

const hostEl = ref<HTMLDivElement | null>(null)

let renderer: THREE.WebGLRenderer | null = null

let scene: THREE.Scene | null = null

let camera: THREE.OrthographicCamera | null = null

let controls: OrbitControls | null = null

let observer: ResizeObserver | null = null

let frameHandle: number | null = null

let clock: THREE.Clock | null = null

let isoScene: THREE.Group | null = null

const fans: THREE.Group[] = []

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

/** 闸阀 / 蝶阀：阀体 + 阀杆 + 手轮，axis 为管道走向。 */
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
  const stem = cyl(pipeRadius * 0.16, pipeRadius * 0.16, stemLength, MAT.steel, 0, 0, 0, 8)
  stem.position.copy(base).addScaledVector(upward ? new THREE.Vector3(0, 1, 0) : new THREE.Vector3(0, 0, 1), stemLength / 2)
  if (!upward) {
    stem.rotation.x = Math.PI / 2
  }
  group.add(stem)

  const wheel = new THREE.Mesh(new THREE.TorusGeometry(pipeRadius * 1.05, pipeRadius * 0.2, 6, 16), MAT.markRed)
  wheel.position.copy(base).addScaledVector(upward ? new THREE.Vector3(0, 1, 0) : new THREE.Vector3(0, 0, 1), stemLength + pipeRadius * 0.15)
  if (upward) {
    wheel.rotation.x = Math.PI / 2
  }
  group.add(applyShadow(wheel, false))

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

/** 中文铭牌 Sprite。 */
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
  const sprite = new THREE.Sprite(material)
  sprite.position.set(x, y, z)
  sprite.scale.set(scale, scale * 0.25, 1)
  return sprite
}

/* ------------------------------ 设备 ------------------------------ */

/**
 * 离心式冷水机组（双筒体 + 压缩机 + 就地控制箱）。
 * 局部坐标：筒体沿 x 向，冷冻水接管朝 +z，冷却水接管朝 -z。
 */
function chillerUnit(cx: number, cz: number, tag: string): THREE.Group {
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

  // 就地控制箱
  group.add(box(0.82, 0.98, 0.26, MAT.cabinet, 1.18, 1.34, 1.28))
  group.add(box(0.5, 0.3, 0.02, MAT.screen, 1.18, 1.55, 1.42, false))
  for (const dx of [-0.18, 0, 0.18]) {
    group.add(disc(0.035, 0.015, dx === 0 ? MAT.screen : MAT.mark, 1.18 + dx, 1.2, 1.42))
  }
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
  return group
}

/**
 * 卧式离心水泵组（泵体 + 电机 + 软接头 + 进出口阀门 + 压力表）。
 * 局部坐标：吸入口朝 -z，出口朝上。
 */
function pumpUnit(px: number, pz: number, tag: string): THREE.Group {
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

  group.add(label(`${tag} 水泵`, 0, 2.66, 0.1, '#2f7fc1', 2.0))
  return group
}

/** 定压罐（立式隔膜罐）。 */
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
function coolingTower(tx: number, tz: number, baseY: number, tag: string): THREE.Group {
  const group = new THREE.Group()
  group.position.set(tx, baseY, tz)
  group.add(box(3.7, 0.85, 2.7, MAT.blueDark, 0, 0.42, 0))
  group.add(box(3.4, 0.03, 2.4, MAT.glass, 0, 0.83, 0, false))
  for (const dx of [-1.72, 1.72]) {
    for (const dz of [-1.22, 1.22]) {
      group.add(box(0.14, 1.85, 0.14, MAT.steelDark, dx, 1.76, dz))
    }
  }
  for (let index = 0; index < 6; index += 1) {
    const y = 1.0 + index * 0.24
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
    for (let index = 0; index < 4; index += 1) {
      const blade = box(0.56, 0.035, 0.26, MAT.steel, 0.34, 0.02, 0.08)
      blade.rotation.y = (index / 4) * Math.PI * 2
      blade.rotation.x = 0.32
      fan.add(blade)
    }
    group.add(fan)
    fans.push(fan)
  }
  group.add(cyl(0.16, 0.16, 0.7, MAT.pipeAmber, -1.85, 0.6, 0.6, 16).rotateZ(Math.PI / 2))
  group.add(flange(new THREE.Vector3(-2.24, 0.6, 0.6), 'x', 0.16, MAT.pipeAmber))
  group.add(cyl(0.14, 0.14, 0.6, MAT.pipeOrange, -1.85, 0.55, -0.55, 16).rotateZ(Math.PI / 2))
  group.add(box(0.06, 2.6, 0.06, MAT.steel, 1.9, 1.3, 1.4, false))
  group.add(box(0.06, 2.6, 0.06, MAT.steel, 1.9, 1.3, 1.7, false))
  for (let index = 0; index < 7; index += 1) {
    group.add(box(0.42, 0.04, 0.04, MAT.steel, 1.9, 0.3 + index * 0.36, 1.55, false))
  }
  group.add(label(tag, 0, 3.5, 0, '#d99a3a', 1.9))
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
  const rungs = Math.floor(length / 0.36)
  for (let index = 0; index <= rungs; index += 1) {
    group.add(box(0.04, 0.03, 0.5, MAT.steel, xStart + (length / rungs) * index, y - 0.04, z, false))
  }
  for (let x = xStart + 0.6; x < xEnd; x += 4.4) {
    group.add(box(0.1, y, 0.1, MAT.steelDark, x, y / 2, z + 0.34, false))
    group.add(box(0.1, 0.08, 0.8, MAT.steelDark, x, y - 0.1, z, false))
  }
  return group
}

/** 补水机组：补水箱 + 两台补水泵。 */
function makeupSet(mx: number, mz: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(mx, 0, mz)
  group.add(box(2.6, 0.16, 2.0, MAT.plinth, 0, 0.08, 0))
  group.add(rounded(1.9, 1.3, 1.4, 0.05, MAT.blue, -0.25, 0.82, 0))
  group.add(box(1.96, 0.06, 1.46, MAT.blueDark, -0.25, 1.5, 0, false))
  group.add(cyl(0.1, 0.1, 0.3, MAT.steel, -0.25, 1.66, 0, 12))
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


/* ------------------------------ 场景搭建 ------------------------------ */

const CHILLER_X = [-16.5, -8.7, -0.9]
const CHILLER_Z = -8.6
const PUMP_X = [-18.4, -10.6, -2.8, 5.0]
const SUPPLY_Z = 3.6
const RETURN_Z = 5.15
const HEADER_Y = 2.55
const CWR_Z = -10.6
const CWS_Z = -13.8

function buildIsoScene(): THREE.Group {
  const group = new THREE.Group()

  // 混凝土基座与楼面
  group.add(rounded(54, 1.0, 34, 0.5, MAT.slab, 0, -0.5, 0))
  group.add(rounded(54.8, 0.5, 34.8, 0.4, MAT.slabEdge, 0, -1.25, 0))
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(53.6, 33.6), MAT.floor)
  floor.rotation.x = -Math.PI / 2
  floor.position.y = 0.012
  floor.receiveShadow = true
  group.add(floor)

  // 墙体与构造
  group.add(box(54, 3.6, 0.5, MAT.wall, 0, 1.8, -16.7))
  group.add(box(54.2, 0.14, 0.72, MAT.wallTrim, 0, 3.66, -16.7))
  group.add(box(54, 0.85, 0.05, MAT.wallTrim, 0, 0.44, -16.43, false))
  for (const x of [-26.2, -17.4, -8.6, 0.2, 9, 17.8, 26.2]) {
    group.add(box(0.5, 3.6, 0.64, MAT.wallTrim, x, 1.8, -16.62))
  }
  group.add(box(0.5, 3.6, 20, MAT.wall, -26.75, 1.8, -6.5))
  group.add(box(0.72, 0.14, 20.2, MAT.wallTrim, -26.75, 3.66, -6.5))
  for (const x of [-13.5, 5.5]) {
    group.add(wallDoor(x, -16.4))
  }
  for (const x of [-21.5, 13.2, 21]) {
    group.add(box(2.0, 0.95, 0.1, MAT.steelDark, x, 2.75, -16.42, false))
    group.add(box(1.86, 0.8, 0.06, MAT.glass, x, 2.75, -16.36, false))
    group.add(box(0.06, 0.9, 0.14, MAT.steel, x, 2.75, -16.38, false))
  }
  group.add(hydrantBox(11.4, 1.45, -16.36))

  // 地面标识与排水沟
  group.add(markRect(-8.9, -8.6, 24.6, 4.8))
  group.add(markRect(-7.4, -2.95, 27.4, 3.7))
  group.add(markRect(19.2, -6.7, 1.5, 4.6, MAT.mark))
  for (let index = 0; index < 34; index += 1) {
    group.add(box(0.9, 0.02, 0.1, MAT.mark, -21 + index * 1.25, 0.014, 1.5, false))
  }
  group.add(grating(-12.4, 0.15, 6.2, 0.62))
  group.add(grating(-0.4, 0.15, 6.2, 0.62))
  group.add(grating(9.2, 8.6, 3.4, 0.55))

  // 冷水机组
  CHILLER_X.forEach((x, index) => {
    group.add(chillerUnit(x, CHILLER_Z, `CH-${index + 1}`))
  })

  // 一次泵（三用一备）
  PUMP_X.forEach((x, index) => {
    group.add(pumpUnit(x, -3.0, `P-${index + 1}`))
  })

  // 机组出水低压集管 → 泵吸入
  group.add(pipe([new THREE.Vector3(-20.8, 1.02, -5.4), new THREE.Vector3(6.4, 1.02, -5.4)], 0.17, MAT.pipeRed))
  for (const [index, cx] of CHILLER_X.entries()) {
    const x = cx - 1.9
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 1.02, CHILLER_Z + 1.76),
          new THREE.Vector3(x, 1.02, -5.4),
        ],
        0.16,
        MAT.pipeRed,
      ),
    )
    group.add(valve(new THREE.Vector3(x, 1.02, -6.24), 'z', 0.155, MAT.pipeRed))
    group.add(flange(new THREE.Vector3(x, 1.02, -5.62), 'z', 0.16, MAT.pipeRed))
    group.add(gauge(new THREE.Vector3(x - 0.34, 1.12, -6.7), 0.06))
    if (index === 0) {
      group.add(label('一次泵吸入集管', -21.6, 1.5, -5.4, '#c04a33', 2.0))
    }
  }

  // 泵吸入支管
  for (const x of PUMP_X) {
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 1.02, -5.4),
          new THREE.Vector3(x, 1.02, -4.78),
          new THREE.Vector3(x, 0.84, -4.78),
          new THREE.Vector3(x, 0.84, -4.62),
        ],
        0.13,
        MAT.pipeRed,
      ),
    )
  }

  // 冷冻水供水干管（红）与回水干管（蓝）
  group.add(pipe([new THREE.Vector3(-23, HEADER_Y, SUPPLY_Z), new THREE.Vector3(16.5, HEADER_Y, SUPPLY_Z)], 0.23, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(-23, HEADER_Y, RETURN_Z), new THREE.Vector3(16.5, HEADER_Y, RETURN_Z)], 0.23, MAT.pipeBlue))
  group.add(flange(new THREE.Vector3(16.5, HEADER_Y, SUPPLY_Z), 'x', 0.23, MAT.pipeRed))
  group.add(flange(new THREE.Vector3(16.5, HEADER_Y, RETURN_Z), 'x', 0.23, MAT.pipeBlue))
  group.add(label('冷冻水供水干管', -19.6, 3.15, SUPPLY_Z, '#c04a33', 2.6))
  group.add(label('冷冻水回水干管', -19.6, 3.62, RETURN_Z, '#2f7fc1', 2.6))

  // 泵出口 → 供水干管
  for (const x of PUMP_X) {
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 2.22, -3.3),
          new THREE.Vector3(x, HEADER_Y, -3.3),
          new THREE.Vector3(x, HEADER_Y, SUPPLY_Z),
        ],
        0.14,
        MAT.pipeRed,
      ),
    )
    group.add(valve(new THREE.Vector3(x, 2.22, -2.72), 'y', 0.14, MAT.pipeRed))
    group.add(flange(new THREE.Vector3(x, HEADER_Y, 3.24), 'z', 0.14, MAT.pipeRed))
    group.add(gauge(new THREE.Vector3(x + 0.32, 2.34, -3.1), 0.06))
  }

  // 回水支管：干管跨过泵组接机组蒸发器进口
  CHILLER_X.forEach((cx) => {
    const x = cx + 1.9
    group.add(
      pipe(
        [
          new THREE.Vector3(x, HEADER_Y, RETURN_Z),
          new THREE.Vector3(x, 3.55, RETURN_Z),
          new THREE.Vector3(x, 3.55, -6.2),
          new THREE.Vector3(x, 1.02, -6.2),
          new THREE.Vector3(x, 1.02, CHILLER_Z + 1.76),
        ],
        0.15,
        MAT.pipeBlue,
      ),
    )
    group.add(valve(new THREE.Vector3(x, 3.2, RETURN_Z), 'y', 0.15, MAT.pipeBlue))
    group.add(gauge(new THREE.Vector3(x + 0.3, 1.4, -6.4), 0.06))
  })

  // 管道支吊架
  for (const x of [-21, -16, -11, -6, -1, 4, 9, 14]) {
    group.add(pipeStand(new THREE.Vector3(x, 0, SUPPLY_Z), 2.31))
  }
  for (const x of [-18.5, -13.5, -8.5, -3.5, 1.5, 6.5, 11.5]) {
    group.add(pipeStand(new THREE.Vector3(x, 0, RETURN_Z), 2.31))
  }

  // 冷却水系统：冷凝器供水/回水干管 + 冷却水泵
  group.add(pipe([new THREE.Vector3(-25, 2.15, CWR_Z), new THREE.Vector3(5.4, 2.15, CWR_Z)], 0.2, MAT.pipeOrange))
  group.add(pipe([new THREE.Vector3(-25, 2.85, CWS_Z), new THREE.Vector3(5.4, 2.85, CWS_Z)], 0.2, MAT.pipeAmber))
  group.add(label('冷却水供水', -24.2, 2.62, CWR_Z, '#d08b2c', 2.2))
  group.add(label('冷却水回水', -24.2, 3.32, CWS_Z, '#a9721f', 2.2))
  for (const cx of CHILLER_X) {
    const sx = cx - 1.55
    const rx = cx + 1.55
    group.add(
      pipe(
        [
          new THREE.Vector3(sx, 2.15, CWR_Z),
          new THREE.Vector3(sx, 2.15, -10.95),
          new THREE.Vector3(sx, 2.02, -10.95),
          new THREE.Vector3(sx, 2.02, CHILLER_Z - 1.72),
        ],
        0.14,
        MAT.pipeOrange,
      ),
    )
    group.add(valve(new THREE.Vector3(sx, 2.15, -11.6), 'z', 0.14, MAT.pipeOrange))
    group.add(
      pipe(
        [
          new THREE.Vector3(rx, 2.02, CHILLER_Z - 1.72),
          new THREE.Vector3(rx, 2.02, -11.2),
          new THREE.Vector3(rx, 2.85, -11.2),
          new THREE.Vector3(rx, 2.85, CWS_Z),
        ],
        0.14,
        MAT.pipeAmber,
      ),
    )
  }
  group.add(pumpUnit(-6.6, -12.2, 'CP-1'))
  group.add(pumpUnit(1.4, -12.2, 'CP-2'))
  for (const x of [-6.6, 1.4]) {
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 0.84, -13.64),
          new THREE.Vector3(x, 0.84, -13.0),
          new THREE.Vector3(x, 2.15, -13.0),
          new THREE.Vector3(x, 2.15, CWR_Z),
        ],
        0.12,
        MAT.pipeOrange,
      ),
    )
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 2.22, -12.5),
          new THREE.Vector3(x, 3.25, -12.5),
          new THREE.Vector3(x, 3.25, -14.6),
          new THREE.Vector3(x, 2.85, -14.6),
          new THREE.Vector3(x, 2.85, CWS_Z),
        ],
        0.12,
        MAT.pipeAmber,
      ),
    )
  }
  for (const x of [-19, -11, -3, 3]) {
    group.add(pipeStand(new THREE.Vector3(x, 0, CWR_Z), 1.91))
  }
  for (const x of [-16, -8, 0, 4.4]) {
    group.add(pipeStand(new THREE.Vector3(x, 0, CWS_Z), 2.61))
  }

  // 冷却塔平台与冷却塔
  group.add(steelPlatform(-19, -14.2, 15.2, 4.2, 3.4))
  group.add(coolingTower(-23.2, -14.2, 3.4, 'CT-1'))
  group.add(coolingTower(-17.0, -14.2, 3.4, 'CT-2'))
  for (const x of [-24.4, -19.6]) {
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 2.15, CWR_Z),
          new THREE.Vector3(x, 4.0, CWR_Z),
          new THREE.Vector3(x, 4.0, -13.2),
        ],
        0.16,
        MAT.pipeOrange,
      ),
    )
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 2.85, CWS_Z),
          new THREE.Vector3(x, 2.85, -11.6),
          new THREE.Vector3(x, 4.3, -11.6),
          new THREE.Vector3(x, 4.3, -13.4),
          new THREE.Vector3(x, 3.55, -13.4),
        ],
        0.16,
        MAT.pipeAmber,
      ),
    )
  }

  // 定压罐 + 补水机组
  group.add(expansionTank(7.6, -9.4))
  group.add(
    pipe(
      [
        new THREE.Vector3(8.5, 0.14, -9.0),
        new THREE.Vector3(8.5, 0.14, 1.5),
        new THREE.Vector3(8.5, 1.25, 1.5),
        new THREE.Vector3(8.5, 1.25, RETURN_Z),
        new THREE.Vector3(8.5, HEADER_Y, RETURN_Z),
      ],
      0.1,
      MAT.pipeBlue,
    ),
  )
  group.add(makeupSet(14.4, -9.2))

  // 板式换热器（与冷冻水干管旁通）
  for (const [index, ex] of [10.2, 13.0].entries()) {
    group.add(plateExchanger(ex, 0.2, `HE-${index + 1}`))
    group.add(
      pipe(
        [
          new THREE.Vector3(ex + 0.1, 1.96, 0.62),
          new THREE.Vector3(ex + 0.1, HEADER_Y, 0.62),
          new THREE.Vector3(ex + 0.1, HEADER_Y, SUPPLY_Z),
        ],
        0.11,
        MAT.pipeRed,
      ),
    )
    group.add(
      pipe(
        [
          new THREE.Vector3(ex - 0.24, 1.96, -0.22),
          new THREE.Vector3(ex - 0.24, 3.05, -0.22),
          new THREE.Vector3(ex - 0.24, 3.05, RETURN_Z),
          new THREE.Vector3(ex - 0.24, HEADER_Y, RETURN_Z),
        ],
        0.11,
        MAT.pipeBlue,
      ),
    )
  }

  // 控制柜列 + 电缆桥架
  ;[-8.2, -7.2, -6.2, -5.2].forEach((z, index) => {
    group.add(cabinetUnit(19.2, z, -Math.PI / 2))
    group.add(box(0.1, 0.1, 0.36, MAT.dark, 18.86, 2.24, z, false))
    if (index === 1) {
      group.add(label('控制柜 / 低压配电', 20.4, 2.95, -6.7, '#2f7fc1', 2.2))
    }
  })
  group.add(box(1.0, 0.1, 4.2, MAT.dark, 19.2, 0.05, -6.7, false))
  group.add(cableTray(-21, 5.2, 4.35, -6.4))

  // 组合式空调机组
  group.add(ahuUnit(17.6, 12.4, Math.PI))
  group.add(ahuUnit(21.4, 12.4, Math.PI))
  group.add(grating(19.5, 9.8, 5.2, 0.55))

  // 干管末端立管（接空调末端）
  group.add(
    pipe(
      [
        new THREE.Vector3(-23, HEADER_Y, SUPPLY_Z),
        new THREE.Vector3(-23, 4.7, SUPPLY_Z),
        new THREE.Vector3(-25.6, 4.7, SUPPLY_Z),
      ],
      0.23,
      MAT.pipeRed,
    ),
  )
  group.add(
    pipe(
      [
        new THREE.Vector3(-23, HEADER_Y, RETURN_Z),
        new THREE.Vector3(-23, 4.95, RETURN_Z),
        new THREE.Vector3(-25.6, 4.95, RETURN_Z),
      ],
      0.23,
      MAT.pipeBlue,
    ),
  )
  group.add(flange(new THREE.Vector3(-25.45, 4.7, SUPPLY_Z), 'x', 0.23, MAT.pipeRed))
  group.add(flange(new THREE.Vector3(-25.45, 4.95, RETURN_Z), 'x', 0.23, MAT.pipeBlue))
  group.add(label('至空调末端', -25.4, 5.75, SUPPLY_Z, '#c04a33', 2.2))
  group.add(label('末端回水', -25.4, 6.2, RETURN_Z, '#2f7fc1', 2.0))

  return group
}

/* ------------------------------ 渲染生命周期 ------------------------------ */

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
  const key = new THREE.DirectionalLight(0xffffff, 1.3)
  key.position.set(30, 40, 26)
  key.castShadow = true
  key.shadow.mapSize.set(2048, 2048)
  key.shadow.camera.left = -38
  key.shadow.camera.right = 38
  key.shadow.camera.top = 38
  key.shadow.camera.bottom = -38
  key.shadow.camera.near = 1
  key.shadow.camera.far = 160
  key.shadow.bias = -0.0005
  scene.add(key)

  const fill = new THREE.DirectionalLight(0x9ecbff, 0.45)
  fill.position.set(-30, 22, -18)
  scene.add(fill)

  isoScene = buildIsoScene()
  scene.add(isoScene)

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.enablePan = false
  controls.minZoom = 0.55
  controls.maxZoom = 2.8
  controls.maxPolarAngle = Math.PI * 0.46
  controls.autoRotate = false

  camera.position.set(46, 42, 46)
  camera.zoom = 0.92
  controls.target.set(0, 1.4, 0)
  camera.updateProjectionMatrix()
  controls.update()

  clock = new THREE.Clock()
  resize()
  animate()
  observer = new ResizeObserver(() => resize())
  observer.observe(host)
}

function animate(): void {
  frameHandle = requestAnimationFrame(animate)
  if (renderer == null || scene == null || camera == null) {
    return
  }
  const elapsed = clock?.getElapsedTime() ?? 0
  for (const [index, fan] of fans.entries()) {
    fan.rotation.y = elapsed * (1.4 + index * 0.12)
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
  camera.updateProjectionMatrix()
  renderer.setSize(width, height)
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
  fans.length = 0
  if (scene != null) {
    scene.traverse((child) => {
      const mesh = child as THREE.Mesh
      mesh.geometry?.dispose()
    })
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
}

onMounted(() => {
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
}

.iso-legend {
  position: absolute;
  left: 12px;
  top: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  color: #93a4b8;
  font-size: 11px;
  z-index: 2;
}

.iso-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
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

.dot-orange {
  background: #d99a3a;
}

.dot-red {
  background: #c04a33;
}

.dot-cyan {
  background: #2d7fc4;
}

.dot-amber {
  background: #a9721f;
}

.iso-hint {
  position: absolute;
  right: 10px;
  bottom: 8px;
  margin: 0;
  color: #4b5f75;
  font-size: 11px;
  z-index: 2;
}
</style>
