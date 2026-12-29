<template>
  <div ref="hostEl" class="iso-plant">
    <div class="iso-legend">
      <span><i class="dot dot-green"></i>冷水机组</span>
      <span><i class="dot dot-blue"></i>水泵 / 水箱</span>
      <span><i class="dot dot-orange"></i>空调机组</span>
      <span><i class="dot dot-red"></i>供水管路</span>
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

/* ------------------------------ 材质 ------------------------------ */

const MAT = {
  slab: new THREE.MeshStandardMaterial({ color: 0x6e7885, roughness: 0.96, metalness: 0.02 }),
  slabEdge: new THREE.MeshStandardMaterial({ color: 0x4e5967, roughness: 0.92, metalness: 0.05 }),
  green: new THREE.MeshStandardMaterial({ color: 0x3f9c5a, roughness: 0.42, metalness: 0.35 }),
  greenDark: new THREE.MeshStandardMaterial({ color: 0x2c7746, roughness: 0.45, metalness: 0.4 }),
  blue: new THREE.MeshStandardMaterial({ color: 0x2f7fc1, roughness: 0.4, metalness: 0.4 }),
  blueDark: new THREE.MeshStandardMaterial({ color: 0x245f96, roughness: 0.42, metalness: 0.45 }),
  orange: new THREE.MeshStandardMaterial({ color: 0xd99a3a, roughness: 0.45, metalness: 0.3 }),
  orangeDark: new THREE.MeshStandardMaterial({ color: 0xb87c26, roughness: 0.5, metalness: 0.35 }),
  steel: new THREE.MeshStandardMaterial({ color: 0xa8b3bf, roughness: 0.3, metalness: 0.9 }),
  dark: new THREE.MeshStandardMaterial({ color: 0x3b4753, roughness: 0.55, metalness: 0.6 }),
  pipeRed: new THREE.MeshStandardMaterial({ color: 0xb4442f, roughness: 0.45, metalness: 0.35 }),
  pipeBlue: new THREE.MeshStandardMaterial({ color: 0x2f7fc1, roughness: 0.45, metalness: 0.35 }),
  pipeOrange: new THREE.MeshStandardMaterial({ color: 0xc98a2e, roughness: 0.5, metalness: 0.3 }),
}

function box(w: number, h: number, d: number, material: THREE.Material, x = 0, y = 0, z = 0): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), material)
  mesh.position.set(x, y, z)
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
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
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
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
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
}

/** 折线管路：分段圆柱 + 球型弯头，形成等距场景里连续的管路走向。 */
function pipe(points: THREE.Vector3[], radius: number, material: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  for (let index = 0; index < points.length - 1; index += 1) {
    const start = points[index]
    const end = points[index + 1]
    const direction = end.clone().sub(start)
    const length = direction.length()
    if (length < 0.001) {
      continue
    }
    const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, length, 12), material)
    mesh.position.copy(start).add(end).multiplyScalar(0.5)
    mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), direction.normalize())
    mesh.castShadow = true
    group.add(mesh)
  }
  for (let index = 1; index < points.length - 1; index += 1) {
    const joint = new THREE.Mesh(new THREE.SphereGeometry(radius * 1.15, 12, 10), material)
    joint.position.copy(points[index])
    joint.castShadow = true
    group.add(joint)
  }
  return group
}

function valve(position: THREE.Vector3, axis: 'x' | 'y' | 'z', material: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  const body = cyl(0.16, 0.16, 0.16, material, 0, 0, 0, 16)
  if (axis === 'x') {
    body.rotation.z = Math.PI / 2
  } else if (axis === 'z') {
    body.rotation.x = Math.PI / 2
  }
  const stem = cyl(0.026, 0.026, 0.22, MAT.steel, 0, 0.14, 0, 8)
  const wheel = new THREE.Mesh(new THREE.TorusGeometry(0.09, 0.02, 6, 14), MAT.pipeOrange)
  wheel.rotation.x = Math.PI / 2
  wheel.position.y = 0.25
  group.add(body, stem, wheel)
  group.position.copy(position)
  return group
}

/* ------------------------------ 设备 ------------------------------ */

/** 离心式冷水机组：钢架 + 三根筒体 + 控制箱。 */
function chillerUnit(x: number, z: number, rotation = 0): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  group.rotation.y = rotation
  // 底架
  for (const dz of [-1.35, 1.35]) {
    group.add(box(6.6, 0.26, 0.32, MAT.greenDark, 0, 0.2, dz))
  }
  for (const dx of [-3.0, 0, 3.0]) {
    group.add(box(0.28, 0.2, 2.7, MAT.greenDark, dx, 0.14, 0))
  }
  // 三根筒体
  for (const [index, dz] of [-1.05, 0, 1.05].entries()) {
    const barrel = cyl(0.44, 0.44, 5.9, index === 1 ? MAT.greenDark : MAT.green, 0, 0.95, dz, 24)
    barrel.rotation.z = Math.PI / 2
    group.add(barrel)
    for (const dx of [-2.95, 2.95]) {
      const cap = cyl(0.5, 0.5, 0.18, MAT.greenDark, dx, 0.95, dz, 24)
      cap.rotation.z = Math.PI / 2
      group.add(cap)
    }
  }
  // 压缩机与接线箱
  group.add(cyl(0.3, 0.3, 1.2, MAT.greenDark, -1.4, 1.55, 0, 18).rotateZ(Math.PI / 2))
  group.add(box(0.9, 0.7, 0.5, MAT.dark, 2.6, 1.5, 1.05))
  // 接管
  group.add(pipe([new THREE.Vector3(-3.1, 0.95, -1.05), new THREE.Vector3(-3.1, 2.1, -1.05)], 0.11, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(3.1, 0.95, 1.05), new THREE.Vector3(3.1, 2.0, 1.05)], 0.11, MAT.pipeBlue))
  return group
}

/** 卧式水泵组：底座 + 泵体 + 电机。 */
function pumpUnit(x: number, z: number, rotation = 0): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  group.rotation.y = rotation
  group.add(box(1.9, 0.2, 1.0, MAT.blueDark, 0, 0.12, 0))
  const volute = cyl(0.34, 0.34, 0.5, MAT.blue, -0.42, 0.55, 0, 20)
  volute.rotation.z = Math.PI / 2
  group.add(volute)
  const motor = cyl(0.28, 0.28, 0.95, MAT.blueDark, 0.55, 0.55, 0, 20)
  motor.rotation.z = Math.PI / 2
  group.add(motor)
  group.add(box(0.22, 0.3, 0.22, MAT.steel, 0.05, 0.4, 0))
  group.add(pipe([new THREE.Vector3(-0.95, 0.55, 0), new THREE.Vector3(-1.4, 0.55, 0), new THREE.Vector3(-1.4, 0.35, 0)], 0.09, MAT.pipeBlue))
  group.add(pipe([new THREE.Vector3(-0.42, 0.9, 0), new THREE.Vector3(-0.42, 1.5, 0)], 0.09, MAT.pipeBlue))
  return group
}

/** 立式水箱。 */
function verticalTank(x: number, z: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  group.add(cyl(0.62, 0.62, 2.4, MAT.blue, 0, 1.35, 0, 26))
  const dome = new THREE.Mesh(new THREE.SphereGeometry(0.62, 24, 12, 0, Math.PI * 2, 0, Math.PI / 2), MAT.blueDark)
  dome.position.y = 2.55
  dome.castShadow = true
  group.add(dome)
  for (const angle of [0.78, 2.35, 3.92, 5.5]) {
    group.add(box(0.12, 0.55, 0.12, MAT.dark, Math.cos(angle) * 0.4, 0.27, Math.sin(angle) * 0.4))
  }
  group.add(pipe([new THREE.Vector3(0.62, 1.6, 0), new THREE.Vector3(1.1, 1.6, 0), new THREE.Vector3(1.1, 0.4, 0)], 0.09, MAT.pipeBlue))
  return group
}

/** 卧式储罐：两个鞍座 + 喷嘴。 */
function horizontalTank(x: number, z: number, length = 6.4): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  const shell = cyl(0.58, 0.58, length, MAT.blue, 0, 1.0, 0, 26)
  shell.rotation.z = Math.PI / 2
  group.add(shell)
  for (const dx of [-length / 2 + 0.2, length / 2 - 0.2]) {
    const cap = cyl(0.64, 0.64, 0.16, MAT.blueDark, dx, 1.0, 0, 26)
    cap.rotation.z = Math.PI / 2
    group.add(cap)
  }
  for (const dx of [-length / 4, length / 4]) {
    group.add(box(0.3, 0.55, 1.1, MAT.dark, dx, 0.4, 0))
  }
  group.add(pipe([new THREE.Vector3(0, 1.58, 0), new THREE.Vector3(0, 2.0, 0)], 0.1, MAT.pipeBlue))
  group.add(pipe([new THREE.Vector3(-length / 2, 1.0, 0.58), new THREE.Vector3(-length / 2, 1.0, 1.3)], 0.09, MAT.pipeBlue))
  return group
}

/** 组合式空调机组（橙色），顶部带风管。 */
function ahuUnit(x: number, z: number, rotation = 0): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  group.rotation.y = rotation
  group.add(box(3.4, 0.2, 2.0, MAT.orangeDark, 0, 0.1, 0))
  group.add(rounded(3.2, 1.5, 1.8, 0.06, MAT.orange, 0, 0.95, 0))
  for (const dx of [-0.8, 0.8]) {
    group.add(box(0.04, 1.5, 0.02, MAT.orangeDark, dx, 0.95, 0.92))
  }
  group.add(box(0.9, 0.5, 0.7, MAT.orangeDark, 0.9, 1.95, 0))
  group.add(pipe([new THREE.Vector3(0.9, 2.2, 0), new THREE.Vector3(0.9, 3.1, 0), new THREE.Vector3(0.9, 3.1, -1.2)], 0.16, MAT.pipeOrange))
  return group
}

/** 屋顶风冷机组（带旋转风机）。 */
function airCooler(x: number, z: number): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  // 支撑平台
  group.add(box(4.2, 0.24, 3.0, MAT.dark, 0, 4.0, 0))
  for (const dx of [-1.8, 1.8]) {
    for (const dz of [-1.2, 1.2]) {
      group.add(box(0.16, 4.0, 0.16, MAT.dark, dx, 2.0, dz))
    }
  }
  group.add(rounded(3.8, 1.2, 2.6, 0.06, MAT.blue, 0, 4.7, 0))
  for (const dz of [-0.9, 0.9]) {
    group.add(box(3.6, 0.9, 0.12, MAT.steel, 0, 4.7, dz))
  }
  for (const dx of [-1.0, 1.0]) {
    const fan = new THREE.Group()
    fan.position.set(dx, 5.4, 0)
    const guard = new THREE.Mesh(new THREE.TorusGeometry(0.72, 0.04, 8, 26), MAT.steel)
    guard.rotation.x = Math.PI / 2
    fan.add(guard)
    const hub = cyl(0.14, 0.14, 0.16, MAT.dark, 0, 0.02, 0, 12)
    fan.add(hub)
    for (let index = 0; index < 3; index += 1) {
      const blade = box(0.62, 0.03, 0.2, MAT.steel, 0.32, 0, 0)
      blade.rotation.y = (index / 3) * Math.PI * 2
      blade.rotation.x = 0.3
      fan.add(blade)
    }
    group.add(fan)
    fans.push(fan)
  }
  return group
}

/** 板式换热器机组（右侧小型设备）。 */
function exchangerUnit(x: number, z: number, material: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  group.position.set(x, 0, z)
  group.add(box(1.5, 0.16, 0.9, MAT.dark, 0, 0.1, 0))
  group.add(rounded(0.9, 1.5, 0.75, 0.05, material, -0.2, 0.9, 0))
  group.add(cyl(0.2, 0.2, 1.2, MAT.steel, 0.62, 0.85, 0, 16))
  group.add(pipe([new THREE.Vector3(-0.6, 1.65, 0), new THREE.Vector3(-0.6, 2.1, 0)], 0.08, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(0.62, 1.45, 0), new THREE.Vector3(0.62, 2.0, 0)], 0.08, MAT.pipeBlue))
  return group
}

/* ------------------------------ 场景搭建 ------------------------------ */

function buildIsoScene(): THREE.Group {
  const group = new THREE.Group()

  // 台面：带圆角的混凝土基座
  group.add(rounded(46, 1.1, 30, 0.5, MAT.slab, 0, -0.55, 0))
  group.add(rounded(46.6, 0.5, 30.6, 0.4, MAT.slabEdge, 0, -1.3, 0))

  // 屋顶风冷机组平台
  for (const [index, x] of [-17, -12.4, -7.8].entries()) {
    group.add(airCooler(x, -11 + (index % 2) * 0.4))
  }

  // 立式水箱
  group.add(verticalTank(-19.5, 3.2))
  group.add(verticalTank(-19.5, 7.4))

  // 卧式储罐
  group.add(horizontalTank(13.5, -3.2, 6.6))
  group.add(horizontalTank(13.5, 6.2, 6.6))

  // 三台冷水机组（绿色，居中纵向排列）
  for (const [index, z] of [-2.6, 1.4, 5.4].entries()) {
    group.add(chillerUnit(-1.5 + index * 0.2, z))
  }

  // 空调机组（橙色）
  group.add(ahuUnit(1.2, -8.2))
  group.add(ahuUnit(1.2, -10.6, Math.PI / 2))

  // 水泵组：两排
  for (const [index, x] of [-13.5, -10.8, -8.1].entries()) {
    group.add(pumpUnit(x, 8.4, index === 1 ? Math.PI : 0))
  }
  for (const [index, x] of [4.6, 7.2, 9.8].entries()) {
    group.add(pumpUnit(x, 9.6, index === 2 ? Math.PI : 0))
  }

  // 板式换热器
  for (const [index, z] of [-9.8, -7.6, -5.4, -3.2].entries()) {
    group.add(exchangerUnit(15.6, z, index % 2 === 0 ? MAT.green : MAT.blueDark))
  }

  // 干管：红（供水）与蓝（回水）沿 x 方向并行
  group.add(pipe([new THREE.Vector3(-21, 2.25, -6.4), new THREE.Vector3(12, 2.25, -6.4)], 0.16, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(-21, 2.25, -5.4), new THREE.Vector3(12, 2.25, -5.4)], 0.16, MAT.pipeBlue))
  // 机组支管：从干管下到设备
  for (const [index, z] of [-2.6, 1.4, 5.4].entries()) {
    const x = -1.5 + index * 0.2
    group.add(
      pipe(
        [
          new THREE.Vector3(x - 0.4, 2.25, -6.4),
          new THREE.Vector3(x - 0.4, 2.25, z - 2.2),
          new THREE.Vector3(x - 0.4, 1.6, z - 2.2),
        ],
        0.1,
        MAT.pipeRed,
      ),
    )
    group.add(
      pipe(
        [
          new THREE.Vector3(x + 0.9, 1.6, z + 2.4),
          new THREE.Vector3(x + 0.9, 2.25, z + 2.4),
          new THREE.Vector3(x + 0.9, 2.25, -5.4),
        ],
        0.1,
        MAT.pipeBlue,
      ),
    )
    group.add(valve(new THREE.Vector3(x - 0.4, 2.05, z - 2.2), 'z', MAT.steel))
  }
  // 水泵支管
  for (const x of [-13.5, -10.8, -8.1, 4.6, 7.2, 9.8]) {
    group.add(
      pipe(
        [
          new THREE.Vector3(x, 1.5, 8.4),
          new THREE.Vector3(x, 2.25, 8.4),
          new THREE.Vector3(x, 2.25, -5.4),
        ],
        0.09,
        MAT.pipeBlue,
      ),
    )
  }
  // 储罐接管
  group.add(pipe([new THREE.Vector3(10.2, 2.25, -3.2), new THREE.Vector3(10.2, 2.25, -6.4)], 0.14, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(13.5, 1.58, -3.2), new THREE.Vector3(13.5, 2.25, -3.2)], 0.1, MAT.pipeRed))
  group.add(pipe([new THREE.Vector3(13.5, 1.58, 6.2), new THREE.Vector3(13.5, 2.6, 6.2), new THREE.Vector3(10.6, 2.6, 6.2)], 0.1, MAT.pipeBlue))
  // 立式水箱接管
  group.add(pipe([new THREE.Vector3(-18.9, 1.6, 3.2), new THREE.Vector3(-16.5, 1.6, 3.2), new THREE.Vector3(-16.5, 2.6, 3.2)], 0.1, MAT.pipeBlue))

  // 管道支墩
  for (let index = 0; index < 8; index += 1) {
    const x = -20 + index * 4.2
    group.add(box(0.26, 2.25, 0.26, MAT.dark, x, 1.12, -5.9))
  }

  return group
}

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
  camera = new THREE.OrthographicCamera(-20, 20, 16, -16, 0.1, 400)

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
  renderer.toneMappingExposure = 0.8
  host.appendChild(renderer.domElement)

  const pmrem = new THREE.PMREMGenerator(renderer)
  const environment = new RoomEnvironment()
  scene.environment = pmrem.fromScene(environment, 0.04).texture
  scene.environmentIntensity = 0.45
  environment.dispose()
  pmrem.dispose()

  scene.add(new THREE.HemisphereLight(0xe8f4ff, 0x1d2733, 0.5))
  const key = new THREE.DirectionalLight(0xffffff, 1.35)
  key.position.set(26, 34, 20)
  key.castShadow = true
  key.shadow.mapSize.set(2048, 2048)
  key.shadow.camera.left = -34
  key.shadow.camera.right = 34
  key.shadow.camera.top = 34
  key.shadow.camera.bottom = -34
  key.shadow.camera.near = 1
  key.shadow.camera.far = 120
  key.shadow.bias = -0.0006
  scene.add(key)

  const fill = new THREE.DirectionalLight(0x9ecbff, 0.4)
  fill.position.set(-24, 18, -16)
  scene.add(fill)

  isoScene = buildIsoScene()
  isoScene.scale.setScalar(1.12)
  scene.add(isoScene)

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.enablePan = false
  controls.minZoom = 0.7
  controls.maxZoom = 2.4
  controls.maxPolarAngle = Math.PI * 0.46
  controls.autoRotate = false

  camera.position.set(42, 38, 42)
  camera.zoom = 1
  camera.lookAt(0, 0, 0)
  controls.target.set(0, 0.5, 0)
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
    fan.rotation.y = elapsed * (1.5 + index * 0.15)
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
  const halfHeight = 10.6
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
  background: #b4442f;
}

.iso-hint {
  position: absolute;
  right: 10px;
  bottom: 8px;
  margin: 0;
  color: #4b5f75;
  font-size: 11px;
}
</style>

