import * as THREE from 'three'
import { RoundedBoxGeometry } from 'three/examples/jsm/geometries/RoundedBoxGeometry.js'

/** 可单独展示的设备类型。 */
export type EquipmentKind = 'chiller' | 'ahu' | 'heatpump'

export interface EquipmentPart {
  id: string
  name: string
}

export interface EquipmentScene {
  group: THREE.Group
  /** 相机对准的中心与包围半径，用于自适应取景。 */
  center: THREE.Vector3
  radius: number
  parts: EquipmentPart[]
  update: (elapsed: number) => void
}

/* ------------------------------ 通用构件 ------------------------------ */

function mat(color: number, roughness = 0.45, metalness = 0.6): THREE.MeshStandardMaterial {
  return new THREE.MeshStandardMaterial({ color, roughness, metalness })
}

function emissiveMat(color: number, intensity = 1.2): THREE.MeshStandardMaterial {
  return new THREE.MeshStandardMaterial({
    color: 0x0b1f2c,
    emissive: new THREE.Color(color),
    emissiveIntensity: intensity,
    roughness: 0.3,
    metalness: 0.2,
  })
}

function box(w: number, h: number, d: number, material: THREE.Material, x = 0, y = 0, z = 0): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), material)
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
  segments = 28,
): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radiusTop, radiusBottom, height, segments), material)
  mesh.position.set(x, y, z)
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
}

/** 给部件打上标识，供三维拾取与参数弹窗使用。 */
function tagPart<T extends THREE.Object3D>(object: T, id: string, name: string): T {
  object.traverse((child) => {
    const mesh = child as THREE.Mesh
    if (mesh.isMesh === true) {
      mesh.userData.part = { id, name }
    }
  })
  return object
}

/** 圆角箱体：工业设备外壳的小倒角能显著提升真实感。 */
function roundedBox(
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

/** 任意两点间的圆管。 */
function pipeBetween(
  start: THREE.Vector3,
  end: THREE.Vector3,
  radius: number,
  material: THREE.Material,
): THREE.Mesh {
  const direction = end.clone().sub(start)
  const length = direction.length()
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, length, 18), material)
  mesh.position.copy(start).add(end).multiplyScalar(0.5)
  mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), direction.normalize())
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
}

/** 折线管路：分段圆管 + 球型弯头，视觉上接近焊接弯头。 */
function pipePath(points: THREE.Vector3[], radius: number, material: THREE.Material): THREE.Group {
  const group = new THREE.Group()
  for (let index = 0; index < points.length - 1; index += 1) {
    group.add(pipeBetween(points[index], points[index + 1], radius, material))
  }
  for (let index = 1; index < points.length - 1; index += 1) {
    const joint = new THREE.Mesh(new THREE.SphereGeometry(radius * 1.12, 16, 12), material)
    joint.position.copy(points[index])
    joint.castShadow = true
    group.add(joint)
  }
  return group
}

/** 法兰盘对。 */
function flangePair(radius: number, material: THREE.Material, position: THREE.Vector3, along: 'x' | 'y' | 'z'): THREE.Group {
  const group = new THREE.Group()
  for (const offset of [-0.09, 0.09]) {
    const flange = cyl(radius * 1.42, radius * 1.42, 0.14, material, 0, 0, 0, 24)
    if (along === 'x') {
      flange.rotation.z = Math.PI / 2
      flange.position.set(position.x + offset, position.y, position.z)
    } else if (along === 'z') {
      flange.rotation.x = Math.PI / 2
      flange.position.set(position.x, position.y, position.z + offset)
    } else {
      flange.position.set(position.x, position.y + offset, position.z)
    }
    group.add(flange)
  }
  return group
}

/** 阀门：阀体 + 阀杆 + 手轮，按管道走向摆放。 */
function valve(
  radius: number,
  material: THREE.Material,
  position: THREE.Vector3,
  along: 'x' | 'y' | 'z',
): THREE.Group {
  const group = new THREE.Group()
  const bodyMaterial = mat(0x2f6f9f, 0.35, 0.85)
  const body = cyl(radius * 1.5, radius * 1.5, radius * 2.2, bodyMaterial, 0, 0, 0, 20)
  if (along === 'x') {
    body.rotation.z = Math.PI / 2
  } else if (along === 'z') {
    body.rotation.x = Math.PI / 2
  }
  const stem = cyl(0.055, 0.055, 0.66, material, 0, radius * 1.9, 0, 10)
  const wheel = new THREE.Mesh(new THREE.TorusGeometry(0.24, 0.045, 8, 18), mat(0xc9a227, 0.4, 0.9))
  wheel.rotation.x = Math.PI / 2
  wheel.position.set(0, radius * 2.25, 0)
  group.add(body, stem, wheel)
  group.position.copy(position)
  if (along === 'x') {
    group.rotation.y = 0
  }
  return group
}

/** 压力表：表盘 + 表弯 + 表阀。 */
function gauge(position: THREE.Vector3, face: 'x' | 'z'): THREE.Group {
  const group = new THREE.Group()
  const stem = cyl(0.05, 0.05, 0.42, mat(0x9aa9b8, 0.35, 0.9), 0, -0.21, 0, 10)
  const body = cyl(0.17, 0.17, 0.09, mat(0xe2e8f0, 0.4, 0.4), 0, 0, 0, 20)
  const faceMesh = cyl(0.13, 0.13, 0.02, mat(0xf8fafc, 0.3, 0.2), 0, 0.055, 0, 20)
  const needle = box(0.02, 0.02, 0.11, mat(0xef4444, 0.5, 0.3), 0, 0.07, 0.03)
  needle.rotation.y = 0.7
  group.add(stem, body, faceMesh, needle)
  group.position.copy(position)
  if (face === 'x') {
    group.rotation.z = Math.PI / 2
    group.rotation.y = Math.PI / 2
  }
  return group
}

/** 名称牌：Canvas 贴图精灵，始终朝向相机。 */
function nameplate(text: string, position: THREE.Vector3, scale = 1): THREE.Sprite {
  const canvas = document.createElement('canvas')
  canvas.width = 640
  canvas.height = 150
  const context = canvas.getContext('2d')
  if (context != null) {
    context.fillStyle = 'rgba(7,16,28,0.88)'
    context.fillRect(0, 0, canvas.width, canvas.height)
    context.strokeStyle = 'rgba(56,189,248,0.85)'
    context.lineWidth = 5
    context.strokeRect(4, 4, canvas.width - 8, canvas.height - 8)
    context.fillStyle = '#e2e8f0'
    context.font = 'bold 52px "Microsoft YaHei", "PingFang SC", sans-serif'
    context.textAlign = 'center'
    context.textBaseline = 'middle'
    context.fillText(text, canvas.width / 2, canvas.height / 2 + 4)
  }
  const texture = new THREE.CanvasTexture(canvas)
  texture.colorSpace = THREE.SRGBColorSpace
  const sprite = new THREE.Sprite(
    new THREE.SpriteMaterial({ map: texture, transparent: true, depthWrite: false }),
  )
  sprite.position.copy(position)
  sprite.scale.set(3.6 * scale, 0.84 * scale, 1)
  return sprite
}

/* ------------------------------ 制冷机房 ------------------------------ */

function buildChillerPlant(): Omit<EquipmentScene, 'parts'> {
  const group = new THREE.Group()
  const shell = mat(0xdfe7ef, 0.3, 0.55)
  const shellDark = mat(0x9fb1c2, 0.4, 0.55)
  const steel = mat(0x97a6b6, 0.3, 0.92)
  const dark = mat(0x2b3946, 0.55, 0.65)
  const blue = mat(0x2f6f9f, 0.38, 0.7)
  const red = mat(0xa2402f, 0.38, 0.7)
  const insulation = mat(0xedf1f5, 0.82, 0.1)
  const baseMat = mat(0x15222e, 0.78, 0.35)
  const grate = mat(0x2b3c4a, 0.7, 0.5)
  const yellow = mat(0xd9a520, 0.5, 0.35)
  const screen = emissiveMat(0x22d3ee, 1.3)

  const returnZ = -9.6
  const supplyZ = 6.4
  const headerY = 3.4
  const chillerZ = -4.8
  const pumpZ = 1.2

  // 机房地面、格栅与安全通道线
  group.add(box(38, 0.3, 26, baseMat, 0, -0.15, 0))
  for (let index = 0; index < 11; index += 1) {
    group.add(box(37, 0.02, 0.05, grate, 0, 0.02, -12 + index * 2.4))
  }
  for (const z of [-11.4, 11.4]) {
    group.add(box(37, 0.03, 0.14, yellow, 0, 0.03, z))
  }

  // 供回水干管沿机房两侧布置，带支吊架与端部法兰
  group.add(
    tagPart(
      pipePath([new THREE.Vector3(-16, headerY, supplyZ), new THREE.Vector3(16, headerY, supplyZ)], 0.4, blue),
      'supply-header',
      '供水干管',
    ),
  )
  group.add(
    tagPart(
      pipePath([new THREE.Vector3(-16, headerY, returnZ), new THREE.Vector3(16, headerY, returnZ)], 0.4, red),
      'return-header',
      '回水干管',
    ),
  )
  for (let index = 0; index < 7; index += 1) {
    const x = -15 + index * 5
    for (const z of [supplyZ, returnZ]) {
      group.add(box(0.14, headerY, 0.14, steel, x, headerY / 2, z))
      group.add(box(0.72, 0.1, 0.72, steel, x, headerY, z))
    }
  }
  for (const x of [-16, 16]) {
    for (const z of [supplyZ, returnZ]) {
      group.add(flangePair(0.4, steel, new THREE.Vector3(x, headerY, z), 'x'))
    }
  }

  // 两台离心式冷水机组
  const chillers = [
    { x: -7.5, label: '1# 离心式冷水机组' },
    { x: 2.5, label: '2# 离心式冷水机组' },
  ]
  for (const [index, item] of chillers.entries()) {
    const inletX = item.x - 3.6
    const outletX = item.x + 3.6
    group.add(box(0.2, 0.02, 3.6, yellow, item.x, 0.03, chillerZ + 2.2))
    group.add(box(9.0, 0.32, 3.4, dark, item.x, 0.16, chillerZ))
    // 蒸发器筒体与端盖
    const evaporator = cyl(0.95, 0.95, 7.0, shell, item.x, 1.4, chillerZ, 32)
    evaporator.rotation.z = Math.PI / 2
    group.add(tagPart(evaporator, 'evaporator', '蒸发器'))
    for (const offset of [-3.55, 3.55]) {
      const cap = cyl(1.04, 1.04, 0.26, shellDark, item.x + offset, 1.4, chillerZ, 32)
      cap.rotation.z = Math.PI / 2
      group.add(tagPart(cap, 'evaporator', '蒸发器'))
    }
    // 冷凝器筒体
    const condenser = cyl(0.78, 0.78, 6.2, shell, item.x, 2.55, chillerZ, 32)
    condenser.rotation.z = Math.PI / 2
    group.add(tagPart(condenser, 'condenser', '冷凝器'))
    for (const offset of [-3.1, 3.1]) {
      const cap = cyl(0.86, 0.86, 0.22, shellDark, item.x + offset, 2.55, chillerZ, 32)
      cap.rotation.z = Math.PI / 2
      group.add(tagPart(cap, 'condenser', '冷凝器'))
    }
    // 支座
    for (const offset of [-2.9, 0, 2.9]) {
      group.add(box(0.55, 0.55, 2.9, dark, item.x + offset, 0.7, chillerZ))
    }
    // 压缩机与电机
    const compressor = cyl(0.7, 0.7, 2.0, shellDark, item.x - 1.3, 3.7, chillerZ, 28)
    compressor.rotation.z = Math.PI / 2
    group.add(tagPart(compressor, 'compressor', '压缩机'))
    const motor = cyl(0.48, 0.48, 1.4, steel, item.x - 2.9, 3.7, chillerZ, 24)
    motor.rotation.z = Math.PI / 2
    group.add(tagPart(motor, 'compressor', '压缩机'))
    group.add(tagPart(box(1.6, 1.1, 1.2, shellDark, item.x + 2.4, 3.6, chillerZ), 'compressor', '压缩机'))
    // 机载控制箱与屏幕
    const cabinet = roundedBox(1.1, 1.9, 0.6, 0.05, shell, item.x + 4.3, 1.2, chillerZ + 2.4)
    group.add(tagPart(cabinet, 'cabinet', '机组控制箱'))
    group.add(box(0.6, 0.32, 0.05, screen, item.x + 4.3, 1.55, chillerZ + 2.73))
    // 回水干管 → 蒸发器进水口
    group.add(
      pipePath(
        [
          new THREE.Vector3(inletX, headerY, returnZ),
          new THREE.Vector3(inletX, headerY, chillerZ),
          new THREE.Vector3(inletX, 1.4, chillerZ),
        ],
        0.26,
        insulation,
      ),
    )
    group.add(flangePair(0.26, steel, new THREE.Vector3(inletX, 2.4, chillerZ), 'y'))
    group.add(valve(0.26, steel, new THREE.Vector3(inletX, 2.9, chillerZ), 'y'))
    group.add(gauge(new THREE.Vector3(inletX - 0.4, 2.1, chillerZ + 1.5), 'z'))
    // 蒸发器出水立管
    group.add(
      pipePath(
        [new THREE.Vector3(outletX, 1.4, chillerZ), new THREE.Vector3(outletX, 2.3, chillerZ)],
        0.26,
        insulation,
      ),
    )
    group.add(nameplate(item.label, new THREE.Vector3(item.x, 5.1, chillerZ), 1.0))
    if (index === 0) {
      group.add(box(0.9, 0.5, 0.03, yellow, item.x + 2.6, 4.4, chillerZ + 1.8))
    }
  }

  // 三台冷冻水泵：两台与机组一一对应，一台备用
  const pumps = [
    { x: -7.5, label: '1# 冷冻水泵' },
    { x: 2.5, label: '2# 冷冻水泵' },
    { x: 10.5, label: '3# 冷冻水泵（备用）' },
  ]
  for (const [index, pump] of pumps.entries()) {
    group.add(tagPart(box(3.6, 0.26, 2.2, dark, pump.x, 0.13, pumpZ), 'pump', '冷冻水泵'))
    group.add(tagPart(cyl(0.6, 0.6, 0.85, shell, pump.x, 0.85, pumpZ, 26), 'pump', '冷冻水泵'))
    group.add(tagPart(cyl(0.48, 0.48, 1.3, shellDark, pump.x, 1.95, pumpZ, 24), 'pump', '冷冻水泵'))
    group.add(cyl(0.18, 0.18, 0.28, steel, pump.x, 2.75, pumpZ, 16))
    group.add(box(0.66, 0.34, 0.48, yellow, pump.x, 1.4, pumpZ))
    // 吸入口短管、软接头与阀门
    group.add(
      pipePath(
        [new THREE.Vector3(pump.x - 1.9, 0.9, pumpZ), new THREE.Vector3(pump.x - 0.45, 0.9, pumpZ)],
        0.22,
        blue,
      ),
    )
    for (let ring = 0; ring < 3; ring += 1) {
      const rib = cyl(0.27, 0.27, 0.06, mat(0x4b5b6b, 0.8, 0.2), pump.x - 1.62 + ring * 0.12, 0.9, pumpZ, 18)
      rib.rotation.z = Math.PI / 2
      group.add(rib)
    }
    group.add(valve(0.22, steel, new THREE.Vector3(pump.x - 1.2, 0.9, pumpZ), 'x'))
    // 出口立管、阀门与压力表
    group.add(
      pipePath(
        [new THREE.Vector3(pump.x, 1.05, pumpZ), new THREE.Vector3(pump.x, headerY, pumpZ)],
        0.22,
        blue,
      ),
    )
    group.add(valve(0.22, steel, new THREE.Vector3(pump.x, 2.0, pumpZ), 'y'))
    group.add(gauge(new THREE.Vector3(pump.x + 0.4, 1.7, pumpZ), 'x'))
    if (index < 2) {
      // 出口接入供水干管
      group.add(
        pipePath(
          [
            new THREE.Vector3(pump.x, headerY, pumpZ),
            new THREE.Vector3(pump.x, headerY, supplyZ),
          ],
          0.22,
          blue,
        ),
      )
      // 机组出口 → 水泵吸入口（一次侧环路）
      const outletX = index === 0 ? -3.9 : 6.1
      group.add(
        pipePath(
          [
            new THREE.Vector3(outletX, 2.3, chillerZ),
            new THREE.Vector3(outletX, 2.3, pumpZ),
            new THREE.Vector3(pump.x - 2.4, 2.3, pumpZ),
            new THREE.Vector3(pump.x - 2.4, 0.9, pumpZ),
            new THREE.Vector3(pump.x - 1.9, 0.9, pumpZ),
          ],
          0.22,
          insulation,
        ),
      )
    }
  }
  group.add(nameplate('冷冻水泵组（两用一备）', new THREE.Vector3(-7.5, 3.6, pumpZ + 1.8), 0.8))

  // 定压补水：膨胀水箱 + 补水泵
  group.add(tagPart(cyl(1.1, 1.1, 3.2, shell, 13.6, 1.75, 6.4, 30), 'tank', '膨胀水箱'))
  group.add(cyl(1.2, 1.2, 0.16, steel, 13.6, 3.4, 6.4, 30))
  for (let index = 0; index < 4; index += 1) {
    group.add(
      box(
        0.18,
        1.2,
        0.18,
        steel,
        13.6 + Math.cos(index * 1.57) * 0.8,
        0.6,
        6.4 + Math.sin(index * 1.57) * 0.8,
      ),
    )
  }
  group.add(
    pipePath([new THREE.Vector3(13.6, 1.0, 6.4), new THREE.Vector3(13.6, 1.0, supplyZ)], 0.14, insulation),
  )
  group.add(box(2.2, 0.24, 1.5, dark, 13.6, 0.12, 2.2))
  group.add(cyl(0.42, 0.42, 0.65, shell, 13.6, 0.7, 2.2, 22))
  group.add(cyl(0.32, 0.32, 0.95, shellDark, 13.6, 1.5, 2.2, 20))
  group.add(nameplate('定压补水装置', new THREE.Vector3(13.6, 4.4, 4.4), 0.75))

  // 机房控制柜
  for (const offset of [0, 1.5]) {
    group.add(tagPart(box(1.3, 2.2, 0.7, shell, -13.4, 1.15, -7.2 + offset), 'cabinet', '机房控制柜'))
    group.add(box(0.66, 0.38, 0.04, screen, -13.4, 1.6, -7.2 + offset + 0.37))
  }
  group.add(nameplate('机房控制柜', new THREE.Vector3(-13.4, 3.2, -6.5), 0.75))

  // 供水干管水流粒子
  const flowMaterial = new THREE.MeshStandardMaterial({
    color: 0x7dd3fc,
    emissive: new THREE.Color(0x38bdf8),
    emissiveIntensity: 1.5,
    transparent: true,
    opacity: 0.9,
  })
  const flows: THREE.Mesh[] = []
  for (let index = 0; index < 12; index += 1) {
    const sphere = new THREE.Mesh(new THREE.SphereGeometry(0.1, 10, 10), flowMaterial)
    sphere.userData.offset = index / 12
    group.add(sphere)
    flows.push(sphere)
  }

  return {
    group,
    center: new THREE.Vector3(0, 2.2, -1.0),
    radius: 19,
    update: (elapsed) => {
      for (const sphere of flows) {
        const offset = Number(sphere.userData.offset ?? 0)
        const t = (elapsed * 0.1 + offset) % 1
        sphere.position.set(-15 + t * 30, headerY, supplyZ)
      }
    },
  }
}

/* ------------------------------ 组合式空调机组 ------------------------------ */

function buildAhu(): Omit<EquipmentScene, 'parts'> {
  const group = new THREE.Group()
  const casing = mat(0xe4ebf2, 0.35, 0.45)
  const panel = mat(0xc6d2de, 0.4, 0.42)
  const steel = mat(0x9aa9b8, 0.32, 0.9)
  const dark = mat(0x2c3a48, 0.55, 0.7)
  const copper = mat(0xb87333, 0.32, 0.9)
  const baseMat = mat(0x15222e, 0.78, 0.35)
  const yellow = mat(0xd9a520, 0.5, 0.35)
  const screen = emissiveMat(0x22d3ee, 1.3)
  const glass = new THREE.MeshStandardMaterial({
    color: 0xcfe8ff,
    transparent: true,
    opacity: 0.24,
    roughness: 0.06,
    metalness: 0.35,
    side: THREE.DoubleSide,
  })

  // 段位定义：从左到右（进风 → 送风）
  const sections = [
    { name: '新风混合段', length: 2.6, color: 0x9fb8cc },
    { name: '初效过滤段', length: 2.4, color: 0xa9c4b4 },
    { name: '表冷段', length: 2.8, color: 0x9fb8cc },
    { name: '加热加湿段', length: 2.2, color: 0xc9b39a },
    { name: '风机段', length: 3.2, color: 0x9fb8cc },
    { name: '均流出风段', length: 2.6, color: 0xa9c4b4 },
  ]
  const height = 3.5
  const depth = 3.8
  const totalLength = sections.reduce((sum, item) => sum + item.length, 0)
  const y = height / 2 + 0.4

  // 基础钢架
  const railMaterial = mat(0x1c2a38, 0.6, 0.6)
  group.add(box(totalLength + 0.8, 0.3, depth + 0.7, railMaterial, 0, 0.15, 0))
  for (let index = 0; index <= 6; index += 1) {
    const x = -totalLength / 2 + (totalLength / 6) * index
    group.add(box(0.2, 0.5, depth + 0.6, railMaterial, x, 0.4, 0))
  }
  // 机组地面基座
  group.add(box(totalLength + 3, 0.16, depth + 3, baseMat, 0, 0.02, 0))

  let cursor = -totalLength / 2
  const sectionCenters: number[] = []
  const fanGroups: THREE.Group[] = []
  const sectionIds = [
    'section-mixing',
    'section-filter',
    'section-coil',
    'section-heat',
    'section-fan',
    'section-outlet',
  ]
  for (const [index, section] of sections.entries()) {
    const centerX = cursor + section.length / 2
    sectionCenters.push(centerX)
    const sectionMat = mat(section.color, 0.42, 0.35)
    // 段体：圆角箱体 + 段间框架
    group.add(
      tagPart(
        roundedBox(section.length - 0.12, height, depth, 0.07, sectionMat, centerX, y, 0),
        sectionIds[index] ?? 'section-outlet',
        section.name,
      ),
    )
    for (const cz of [-depth / 2, depth / 2]) {
      group.add(box(0.14, height, 0.14, steel, cursor, y, cz))
      group.add(box(0.14, height, 0.14, steel, cursor + section.length, y, cz))
      group.add(box(section.length, 0.16, 0.16, steel, centerX, y + height / 2 - 0.08, cz))
      group.add(box(section.length, 0.16, 0.16, steel, centerX, y - height / 2 + 0.08, cz))
    }
    // 检修门：门板 + 铰链 + 把手
    const doorWidth = Math.min(section.length - 0.6, 1.9)
    const isGlass = index === 2 || index === 4
    group.add(
      roundedBox(
        doorWidth,
        2.5,
        0.08,
        0.03,
        isGlass ? glass : panel,
        centerX,
        y - 0.15,
        depth / 2 + 0.04,
      ),
    )
    group.add(box(doorWidth + 0.1, 0.08, 0.1, steel, centerX, y + 1.2, depth / 2 + 0.07))
    group.add(box(0.22, 0.06, 0.14, steel, centerX + doorWidth / 2 - 0.18, y - 0.15, depth / 2 + 0.1))
    group.add(cyl(0.05, 0.05, 0.3, steel, centerX - doorWidth / 2 + 0.1, y - 0.15, depth / 2 + 0.1, 8))
    // 段位顶部标识
    group.add(nameplate(section.name, new THREE.Vector3(centerX, y + height / 2 + 0.7, 0), 0.62))
    // 段内构件
    if (index === 0) {
      for (let bladeIndex = 0; bladeIndex < 4; bladeIndex += 1) {
        const blade = box(0.06, 2.4, 2.9, steel, cursor + 0.7 + bladeIndex * 0.5, y, 0)
        blade.rotation.z = (bladeIndex - 1.5) * 0.28
        group.add(blade)
      }
      group.add(cyl(0.14, 0.14, 1.2, dark, cursor + 0.7, y + 1.4, -1.3, 14))
    }
    if (index === 1) {
      for (let filterIndex = 0; filterIndex < 4; filterIndex += 1) {
        group.add(
          box(0.08, 2.9, 3.2, mat(0xbfc9d4, 0.85, 0.1), cursor + 0.55 + filterIndex * 0.5, y, 0),
        )
      }
    }
    if (index === 2) {
      for (let finIndex = 0; finIndex < 22; finIndex += 1) {
        group.add(box(0.045, 3.0, 3.4, copper, cursor + 0.5 + finIndex * 0.1, y, 0))
      }
      for (const cz of [-1.5, 1.5]) {
        const header = cyl(0.14, 0.14, 3.0, steel, cursor + 1.9, y + 1.7, cz, 16)
        header.rotation.z = Math.PI / 2
        group.add(header)
      }
      // 凝水盘
      group.add(box(2.4, 0.16, 3.2, mat(0x93a4b4, 0.7, 0.4), cursor + 1.4, 0.6, 0))
    }
    if (index === 3) {
      group.add(box(1.4, 2.4, 3.0, mat(0xb9c3cd, 0.7, 0.3), cursor + 0.9, y, 0))
      group.add(cyl(0.1, 0.1, 1.4, copper, cursor + 1.9, y - 0.4, 1.2, 12))
    }
    if (index === 4) {
      const fanGroup = new THREE.Group()
      fanGroup.position.set(centerX + 0.2, y, 0)
      const ring = new THREE.Mesh(new THREE.TorusGeometry(1.2, 0.08, 10, 36), steel)
      ring.rotation.x = Math.PI / 2
      fanGroup.add(ring)
      const hub = cyl(0.28, 0.28, 0.5, dark, 0, 0, 0, 18)
      fanGroup.add(hub)
      for (let bladeIndex = 0; bladeIndex < 10; bladeIndex += 1) {
        const blade = box(0.95, 0.05, 0.36, steel, 0.62, 0, 0)
        blade.rotation.x = (bladeIndex / 10) * Math.PI * 2
        blade.rotation.y = 0.42
        fanGroup.add(blade)
      }
      group.add(fanGroup)
      fanGroups.push(fanGroup)
      // 风机电机与皮带罩
      group.add(cyl(0.36, 0.36, 1.0, dark, centerX + 1.5, y + 1.3, -1.2, 20))
      group.add(box(1.2, 0.5, 0.5, yellow, centerX + 1.0, y + 1.0, -1.0))
      const fanLight = new THREE.PointLight(0x9fd6ff, 7, 9)
      fanLight.position.set(centerX, y + 0.4, 1.2)
      group.add(fanLight)
    }
    if (index === 5) {
      for (let guideIndex = 0; guideIndex < 3; guideIndex += 1) {
        group.add(box(0.06, 2.8, 3.2, mat(0xa8b6c4, 0.6, 0.5), cursor + 0.8 + guideIndex * 0.6, y, 0))
      }
    }
    cursor += section.length
  }

  // 出风管：方变圆 + 弯头
  const ductX = totalLength / 2 - 1.0
  group.add(tagPart(box(2.0, 2.2, 2.4, casing, ductX, y + 3.0, 0), 'duct', '出风管'))
  group.add(tagPart(box(1.9, 1.4, 2.2, casing, ductX, y + 4.6, 0), 'duct', '出风管'))
  const roundDuct = tagPart(cyl(0.9, 0.9, 3.4, casing, ductX, y + 6.4, 0, 28), 'duct', '出风管')
  group.add(roundDuct)
  for (let index = 0; index < 4; index += 1) {
    group.add(box(2.05, 0.08, 2.45, steel, ductX, y + 2.2 + index * 0.5, 0))
  }

  // 控制柜、屏幕与铭牌
  group.add(
    tagPart(box(1.5, 2.2, 0.7, panel, -totalLength / 2 - 0.9, 1.35, depth / 2 + 0.5), 'ahu-panel', '机组控制柜'),
  )
  group.add(box(0.72, 0.44, 0.05, screen, -totalLength / 2 - 0.9, 1.75, depth / 2 + 0.86))
  group.add(nameplate('组合式空调机组 AHU-1', new THREE.Vector3(0, y + height / 2 + 2.0, -depth / 2), 1.2))
  group.add(box(0.9, 0.4, 0.03, yellow, -totalLength / 2 + 1.2, y + 1.3, depth / 2 + 0.07))

  return {
    group,
    center: new THREE.Vector3(0, 3.2, 0),
    radius: 13,
    update: (elapsed) => {
      for (const fan of fanGroups) {
        fan.rotation.x = elapsed * 3.2
      }
    },
  }
}

/* ------------------------------ 风冷热泵系统 ------------------------------ */

function buildHeatPump(): Omit<EquipmentScene, 'parts'> {
  const group = new THREE.Group()
  const shell = mat(0xdbe4ec, 0.34, 0.5)
  const steel = mat(0x97a6b6, 0.3, 0.9)
  const dark = mat(0x2b3946, 0.55, 0.65)
  const copper = mat(0xb87333, 0.32, 0.9)
  const insulation = mat(0xedf1f5, 0.82, 0.1)
  const baseMat = mat(0x15222e, 0.78, 0.35)
  const grate = mat(0x2b3c4a, 0.7, 0.5)
  const yellow = mat(0xd9a520, 0.5, 0.35)
  const green = mat(0x1f4d3a, 0.75, 0.2)
  const screen = emissiveMat(0x22d3ee, 1.3)

  group.add(box(40, 0.3, 26, baseMat, 0, -0.15, 0))
  for (let index = 0; index < 11; index += 1) {
    group.add(box(0.06, 0.02, 25, grate, -19 + index * 3.8, 0.02, 0))
  }
  for (const z of [-12.2, 12.2]) {
    group.add(box(39, 0.03, 0.12, yellow, 0, 0.03, z))
  }

  const fans: { group: THREE.Group; speed: number }[] = []

  // 两台 V 型风冷热泵机组
  const units = [
    { x: -9, z: -5.4, label: '1# 风冷热泵机组' },
    { x: 3, z: -5.4, label: '2# 风冷热泵机组' },
  ]
  for (const unit of units) {
    group.add(box(10.4, 0.36, 5.4, dark, unit.x, 0.18, unit.z))
    // 底座支腿
    for (const lx of [-4.6, 4.6]) {
      group.add(box(0.3, 0.6, 5.2, dark, unit.x + lx, 0.5, unit.z))
    }
    // V 型盘管：两片换热器向中心合拢
    for (const side of [-1, 1]) {
      const coil = new THREE.Group()
      coil.position.set(unit.x, 1.9, unit.z + side * 1.15)
      coil.rotation.x = side * 1.02
      coil.add(box(9.6, 3.3, 0.2, copper, 0, 0, 0))
      // 翅片纹理
      for (let index = 0; index < 12; index += 1) {
        coil.add(box(9.5, 0.05, 0.07, steel, 0, -1.45 + index * 0.26, 0.14))
      }
      // 端板
      for (const ex of [-4.7, 4.7]) {
        coil.add(box(0.12, 3.3, 0.22, shell, ex, 0, 0))
      }
      group.add(tagPart(coil, 'hp-coil', 'V 型翅片盘管'))
    }
    // 顶部承板与导流圈
    group.add(box(9.9, 0.18, 4.6, shell, unit.x, 3.35, unit.z))
    for (const fx of [-2.4, 2.4]) {
      const shroud = cyl(1.28, 1.28, 0.5, mat(0x22303f, 0.55, 0.65), unit.x + fx, 3.65, unit.z, 32)
      group.add(shroud)
      const fan = new THREE.Group()
      fan.position.set(unit.x + fx, 3.95, unit.z)
      const guard = new THREE.Mesh(new THREE.TorusGeometry(1.24, 0.045, 8, 36), steel)
      guard.rotation.x = Math.PI / 2
      fan.add(guard)
      for (let spokeIndex = 0; spokeIndex < 6; spokeIndex += 1) {
        const spoke = box(2.4, 0.035, 0.05, steel, 0, -0.02, 0)
        spoke.rotation.y = (spokeIndex / 6) * Math.PI
        fan.add(spoke)
      }
      const hub = cyl(0.26, 0.26, 0.26, dark, 0, 0, 0, 18)
      fan.add(hub)
      for (let bladeIndex = 0; bladeIndex < 4; bladeIndex += 1) {
        const blade = box(1.05, 0.05, 0.34, steel, 0.55, 0, 0)
        blade.rotation.y = (bladeIndex / 4) * Math.PI * 2
        blade.rotation.x = 0.32
        fan.add(blade)
      }
      group.add(tagPart(fan, 'hp-fan', '轴流风机'))
      fans.push({ group: fan, speed: 1.6 + fans.length * 0.35 })
    }
    // 压缩机腔、电控箱与冷媒管
    group.add(tagPart(box(2.6, 1.3, 2.0, dark, unit.x - 3.0, 0.95, unit.z), 'hp-compressor', '涡旋压缩机'))
    group.add(tagPart(box(1.5, 1.8, 0.6, shell, unit.x + 4.2, 1.2, unit.z + 2.2), 'hp-panel', '机组电控箱'))
    group.add(box(0.7, 0.4, 0.04, screen, unit.x + 4.2, 1.55, unit.z + 2.53))
    group.add(pipePath([
      new THREE.Vector3(unit.x - 4.8, 1.2, unit.z),
      new THREE.Vector3(unit.x - 6.2, 1.2, unit.z),
      new THREE.Vector3(unit.x - 6.2, 2.4, unit.z),
      new THREE.Vector3(unit.x - 6.2, 2.4, unit.z + 4.2),
    ], 0.16, copper))
    group.add(nameplate(unit.label, new THREE.Vector3(unit.x, 5.0, unit.z), 1.0))
    group.add(box(0.4, 0.3, 0.03, yellow, unit.x - 4.4, 2.0, unit.z + 2.75))
  }

  // 水力模块：缓冲水箱、两台循环泵、膨胀罐、管路
  const tankX = 12.4
  group.add(tagPart(cyl(1.5, 1.5, 4.6, insulation, tankX, 2.4, -5.0, 32), 'hp-tank', '缓冲水箱'))
  group.add(cyl(1.6, 1.6, 0.18, steel, tankX, 4.75, -5.0, 32))
  group.add(cyl(0.32, 0.32, 0.5, steel, tankX, 5.1, -5.0, 18))
  for (const [lx, lz] of [[-1.1, -1.1], [1.1, -1.1], [-1.1, 1.1], [1.1, 1.1]]) {
    group.add(box(0.2, 1.2, 0.2, steel, tankX + lx, 0.6, -5.0 + lz))
  }
  group.add(nameplate('缓冲水箱', new THREE.Vector3(tankX, 5.9, -5.0), 0.8))

  const pumpPositions = [6.6, 9.4]
  for (const [index, px] of pumpPositions.entries()) {
    const pz = 3.6
    group.add(tagPart(box(2.8, 0.24, 1.8, dark, px, 0.12, pz), 'hp-pump', '循环水泵'))
    group.add(tagPart(cyl(0.5, 0.5, 0.8, shell, px, 0.72, pz, 24), 'hp-pump', '循环水泵'))
    group.add(tagPart(cyl(0.4, 0.4, 1.1, steel, px, 1.6, pz, 22), 'hp-pump', '循环水泵'))
    group.add(box(0.6, 0.3, 0.44, yellow, px, 1.08, pz))
    group.add(pipePath([new THREE.Vector3(px - 1.5, 0.75, pz), new THREE.Vector3(px - 0.4, 0.75, pz)], 0.2, insulation))
    group.add(pipePath([new THREE.Vector3(px, 0.9, pz), new THREE.Vector3(px, 2.2, pz)], 0.2, insulation))
    group.add(valve(0.2, steel, new THREE.Vector3(px - 1.0, 0.75, pz), 'x'))
    group.add(gauge(new THREE.Vector3(px + 0.4, 1.5, pz), 'x'))
    group.add(nameplate(`${index + 1}# 循环水泵`, new THREE.Vector3(px, 2.9, pz), 0.7))
  }
  // 膨胀罐
  const vessel = new THREE.Mesh(new THREE.SphereGeometry(0.95, 26, 20), green)
  vessel.position.set(14.6, 1.5, 2.6)
  vessel.castShadow = true
  group.add(tagPart(vessel, 'hp-vessel', '膨胀罐'))
  group.add(cyl(0.16, 0.16, 1.2, steel, 14.6, 0.6, 2.6, 14))
  group.add(nameplate('膨胀罐', new THREE.Vector3(14.6, 3.0, 2.6), 0.65))

  // 水管路：机组 → 水泵 → 水箱 → 回水
  group.add(pipePath([
    new THREE.Vector3(3.4, 0.9, -2.6),
    new THREE.Vector3(3.4, 0.9, 3.6),
    new THREE.Vector3(5.1, 0.9, 3.6),
  ], 0.22, insulation))
  group.add(pipePath([
    new THREE.Vector3(-14.4, 2.4, -1.2),
    new THREE.Vector3(-14.4, 2.4, 3.6),
    new THREE.Vector3(5.1, 2.4, 3.6),
  ], 0.22, insulation))
  group.add(pipePath([
    new THREE.Vector3(11.8, 2.4, 3.6),
    new THREE.Vector3(12.4, 2.4, 3.6),
    new THREE.Vector3(12.4, 2.4, -3.4),
  ], 0.22, insulation))

  return {
    group,
    center: new THREE.Vector3(1.5, 2.4, -1.0),
    radius: 20,
    update: (elapsed) => {
      for (const item of fans) {
        item.group.rotation.y = elapsed * item.speed
      }
    },
  }
}

export function buildEquipment(kind: EquipmentKind): EquipmentScene {
  const scene = kind === 'ahu' ? buildAhu() : kind === 'heatpump' ? buildHeatPump() : buildChillerPlant()
  return { ...scene, parts: collectParts(scene.group) }
}

/** 汇总模型里已标注的可选部件，供交互列表使用。 */
function collectParts(group: THREE.Group): EquipmentPart[] {
  const found = new Map<string, string>()
  group.traverse((child) => {
    const part = (child as THREE.Mesh).userData.part as EquipmentPart | undefined
    if (part != null && !found.has(part.id)) {
      found.set(part.id, part.name)
    }
  })
  return [...found.entries()].map(([id, name]) => ({ id, name }))
}

