<template>
  <div class="ev">
    <div ref="hostEl" class="ev-canvas"></div>
    <p class="ev-hint">拖拽旋转 · 滚轮缩放</p>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as THREE from 'three'
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'

import { buildEquipment, type EquipmentKind, type EquipmentScene } from '../three/equipment'
import { loadEquipmentAsset } from '../three/gltfAssets'

const props = defineProps<{
  kind: EquipmentKind
  autoRotate?: boolean
}>()

const hostEl = ref<HTMLDivElement | null>(null)

let renderer: THREE.WebGLRenderer | null = null

let scene: THREE.Scene | null = null

let camera: THREE.PerspectiveCamera | null = null

let controls: OrbitControls | null = null

let current: EquipmentScene | null = null

let observer: ResizeObserver | null = null

let frameHandle: number | null = null

let clock: THREE.Clock | null = null

onMounted(() => {
  init()
})

onBeforeUnmount(() => {
  dispose()
})

watch(
  () => props.kind,
  () => {
    dispose()
    init()
  },
)

watch(
  () => props.autoRotate,
  (value) => {
    if (controls != null) {
      controls.autoRotate = value === true
    }
  },
)

function init(): void {
  const host = hostEl.value
  if (host == null) {
    return
  }
  const width = Math.max(1, host.clientWidth)
  const height = Math.max(1, host.clientHeight)

  for (const node of [...host.querySelectorAll('canvas')]) {
    node.remove()
  }

  scene = new THREE.Scene()
  scene.fog = new THREE.Fog(0x0a1424, 70, 160)

  camera = new THREE.PerspectiveCamera(40, width / height, 0.1, 400)

  try {
    renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
  } catch {
    renderer = null
    return
  }
  renderer.setPixelRatio(Math.min(2, window.devicePixelRatio))
  renderer.setSize(width, height)
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.15
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  host.appendChild(renderer.domElement)

  // 室内环境贴图：让金属与漆面有真实反射
  const pmrem = new THREE.PMREMGenerator(renderer)
  const environment = new RoomEnvironment()
  scene.environment = pmrem.fromScene(environment, 0.04).texture
  environment.dispose()
  pmrem.dispose()

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.enablePan = false
  controls.minDistance = 12
  controls.maxDistance = 130
  controls.maxPolarAngle = Math.PI * 0.49
  controls.minPolarAngle = Math.PI * 0.12
  controls.autoRotateSpeed = 0.5
  controls.autoRotate = props.autoRotate === true

  scene.add(new THREE.HemisphereLight(0xcfe4ff, 0x0a121c, 0.9))

  const key = new THREE.DirectionalLight(0xffffff, 2.4)
  key.position.set(22, 32, 18)
  key.castShadow = true
  key.shadow.mapSize.set(2048, 2048)
  key.shadow.camera.near = 1
  key.shadow.camera.far = 120
  key.shadow.camera.left = -32
  key.shadow.camera.right = 32
  key.shadow.camera.top = 32
  key.shadow.camera.bottom = -32
  key.shadow.bias = -0.0005
  scene.add(key)

  const fill = new THREE.DirectionalLight(0x7dd3fc, 0.9)
  fill.position.set(-24, 14, -18)
  scene.add(fill)

  const rim = new THREE.PointLight(0x22d3ee, 30, 70)
  rim.position.set(0, 10, 18)
  scene.add(rim)

  const ground = new THREE.Mesh(
    new THREE.CircleGeometry(40, 64),
    new THREE.MeshStandardMaterial({ color: 0x0b1624, roughness: 0.9, metalness: 0.2 }),
  )
  ground.rotation.x = -Math.PI / 2
  ground.position.y = -0.34
  ground.receiveShadow = true
  scene.add(ground)

  const grid = new THREE.GridHelper(80, 40, 0x1d3a5f, 0x11263b)
  const gridMaterial = grid.material as THREE.Material
  gridMaterial.transparent = true
  gridMaterial.opacity = 0.35
  grid.position.y = -0.32
  scene.add(grid)

  current = buildEquipment(props.kind)
  scene.add(current.group)

  clock = new THREE.Clock()
  fit()
  animate()
  void tryAttachAsset()

  observer = new ResizeObserver(() => resize())
  observer.observe(host)
}

/** 若 public/models/equipment 下放了同名 GLB，则用专业模型替换程序化模型。 */
async function tryAttachAsset(): Promise<void> {
  const asset = await loadEquipmentAsset(props.kind)
  if (asset == null || scene == null) {
    return
  }
  if (current != null) {
    scene.remove(current.group)
    disposeObject(current.group)
  }
  const box = new THREE.Box3().setFromObject(asset.scene)
  const size = box.getSize(new THREE.Vector3())
  const center = box.getCenter(new THREE.Vector3())
  const mixer = asset.animations.length > 0 ? new THREE.AnimationMixer(asset.scene) : null
  if (mixer != null) {
    for (const clip of asset.animations) {
      mixer.clipAction(clip).play()
    }
  }
  current = {
    group: asset.scene,
    center,
    radius: Math.max(size.x, size.y, size.z) * 0.62,
    update: () => mixer?.update(1 / 60),
  }
  scene.add(asset.scene)
  fit()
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

function fit(): void {
  if (current == null || camera == null || controls == null) {
    return
  }
  const distance = current.radius * 1.7
  controls.target.copy(current.center)
  camera.position.set(
    current.center.x + distance * 0.6,
    current.center.y + distance * 0.42,
    current.center.z + distance * 0.75,
  )
  camera.near = 0.1
  camera.far = distance * 6
  camera.updateProjectionMatrix()
  controls.update()
}

function animate(): void {
  frameHandle = requestAnimationFrame(animate)
  if (renderer == null || scene == null || camera == null) {
    return
  }
  controls?.update()
  current?.update(clock?.getElapsedTime() ?? 0)
  renderer.render(scene, camera)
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
  if (scene != null) {
    scene.traverse((child) => {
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
  current = null
}
</script>

<style scoped>
.ev {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 420px;
  overflow: hidden;
  border-radius: 10px;
  background:
    radial-gradient(ellipse at 50% 4%, rgba(56, 189, 248, 0.16), transparent 62%),
    linear-gradient(170deg, #0a1220 0%, #081120 60%, #0a1728 100%);
}

.ev-canvas {
  position: absolute;
  inset: 0;
}

.ev-canvas :deep(canvas) {
  display: block;
}

.ev-hint {
  position: absolute;
  right: 10px;
  bottom: 8px;
  margin: 0;
  color: #475569;
  font-size: 11px;
  letter-spacing: 0.04em;
}
</style>
