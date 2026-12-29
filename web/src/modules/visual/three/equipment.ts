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
  /** 运行状态变化时下发到模型，用于驱动开关、开度与报警动画。 */
  setState?: (state: Record<string, number | boolean>) => void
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

interface AhuRuntime {
  freshDamper: number
  coilValve: number
  filterAlarm: boolean
  heaterOn: boolean
  fanOn: boolean
  fanSpeed: number
}

/**
 * 组合式空调机组：九段式剖视展示。
 * 运行状态（新风阀开度、冷水阀开度、过滤压差报警、电加热启停、送风机启停）直接驱动模型动画。
 */
function buildAhu(): Omit<EquipmentScene, 'parts'> {
  const runtime: AhuRuntime = {
    freshDamper: 65,
    coilValve: 58,
    filterAlarm: false,
    heaterOn: false,
    fanOn: true,
    fanSpeed: 42,
  }

  const group = new THREE.Group()
  const casing = mat(0xb9c3cc, 0.5, 0.34)
  const casingTop = mat(0xccd5dc, 0.46, 0.36)
  const casingDark = mat(0x8d99a5, 0.5, 0.44)
  const inner = mat(0x545f6a, 0.74, 0.26)
  const frameMat = mat(0x7d8995, 0.3, 0.75)
  const steel = mat(0x8b97a3, 0.28, 0.9)
  const dark = mat(0x242c34, 0.6, 0.6)
  const copper = mat(0xa86c33, 0.32, 0.9)
  const alu = mat(0xb0bbc4, 0.38, 0.82)
  const finMat = mat(0xc6ae7f, 0.44, 0.72)
  const fanShell = mat(0x47525d, 0.5, 0.62)
  const motorMat = mat(0x2f3b46, 0.55, 0.62)
  const ductMat = mat(0xb4bfc9, 0.42, 0.58)
  const cabinetMat = mat(0x8d99a5, 0.45, 0.42)
  const rubber = mat(0x2f363e, 0.86, 0.12)
  const insulation = mat(0xdfe4ea, 0.82, 0.12)
  const filterMat = mat(0xe3e7e3, 0.85, 0.06)
  const filterBagMat = mat(0xb9d3bf, 0.84, 0.08)
  const freshLampMat = emissiveMat(0x22c55e, 1.1)
  const fanLampMat = emissiveMat(0x22c55e, 1.1)
  const heatZoneMat = new THREE.MeshStandardMaterial({
    color: 0xffb066,
    emissive: new THREE.Color(0xff7a1a),
    emissiveIntensity: 0.9,
    transparent: true,
    opacity: 0.16,
    depthWrite: false,
    roughness: 0.9,
    metalness: 0,
  })
  const baseMat = mat(0x1b232c, 0.8, 0.3)
  const yellow = mat(0xc9a227, 0.55, 0.3)
  const screen = emissiveMat(0x22d3ee, 1.1)
  const alarmMat = new THREE.MeshStandardMaterial({
    color: 0x4a1414,
    emissive: new THREE.Color(0xff2d2d),
    emissiveIntensity: 0.06,
    roughness: 0.35,
    metalness: 0.3,
  })
  const heaterMat = new THREE.MeshStandardMaterial({
    color: 0x8a8f96,
    emissive: new THREE.Color(0xff7a1a),
    emissiveIntensity: 0,
    roughness: 0.4,
    metalness: 0.7,
  })
  const dropMat = emissiveMat(0x7dd3fc, 1.5)
  const steamMat = new THREE.MeshStandardMaterial({
    color: 0xe6f2fb,
    emissive: new THREE.Color(0x9fd6ff),
    emissiveIntensity: 0.4,
    transparent: true,
    opacity: 0.26,
    roughness: 0.9,
    metalness: 0,
  })
  const airMat = new THREE.MeshStandardMaterial({
    color: 0xa8e4ff,
    emissive: new THREE.Color(0x38bdf8),
    emissiveIntensity: 0.9,
    transparent: true,
    opacity: 0.42,
  })
  const heatMat = new THREE.MeshStandardMaterial({
    color: 0xffc98a,
    emissive: new THREE.Color(0xff9a3c),
    emissiveIntensity: 0.8,
    transparent: true,
    opacity: 0.3,
  })

  const height = 3.3
  const depth = 3.5
  const baseH = 0.36
  const cy = baseH + height / 2
  const topY = cy + height / 2
  const botY = cy - height / 2

  // 段位：进风 → 送风
  const sections = [
    { id: 'section-fresh', name: '新风段', length: 2.2, accent: 0x3f86b8 },
    { id: 'section-mix', name: '混合段', length: 2.2, accent: 0x3f86b8 },
    { id: 'section-filter', name: '过滤段', length: 2.6, accent: 0x4a9a76 },
    { id: 'section-coil', name: '表冷段', length: 2.9, accent: 0x2f6f9f },
    { id: 'section-heat', name: '电加热段', length: 2.0, accent: 0xd07c33 },
    { id: 'section-humid', name: '加湿段', length: 1.8, accent: 0x4a97a0 },
    { id: 'section-fan', name: '风机段', length: 3.4, accent: 0x5d6b79 },
    { id: 'section-silencer', name: '消声段', length: 2.2, accent: 0x7c8896 },
    { id: 'section-outlet', name: '出风段', length: 2.2, accent: 0x4a9a76 },
  ]
  const totalLength = sections.reduce((sum, item) => sum + item.length, 0)

  // 电加热热区（运行时显示橙色光晕）
  const heatZone = box(1.6, 2.0, depth - 1.15, heatZoneMat, 0, 0, 0)
  heatZone.visible = false

  // 基础：混凝土台 + 槽钢底盘 + 机组就位线
  group.add(box(totalLength + 2.0, 0.14, depth + 2.3, baseMat, 0, 0.07, 0))
  group.add(box(totalLength + 0.4, 0.18, depth + 0.46, dark, 0, baseH - 0.09, 0))
  for (let index = 0; index <= 7; index += 1) {
    const x = -totalLength / 2 + (totalLength / 7) * index
    group.add(box(0.14, 0.2, depth + 0.4, steel, x, baseH - 0.06, 0))
  }
  for (const z of [-depth / 2 - 0.5, depth / 2 + 0.5]) {
    group.add(box(totalLength + 1.2, 0.02, 0.08, yellow, 0, 0.15, z))
  }

  const freshPivots: THREE.Group[] = []
  const returnPivots: THREE.Group[] = []
  const airflow: THREE.Mesh[] = []
  const ductFlow: THREE.Mesh[] = []
  const steam: THREE.Mesh[] = []
  const drops: THREE.Mesh[] = []
  const heatWaves: THREE.Mesh[] = []
  let fanWheel: THREE.Group | null = null
  let coilNeedle: THREE.Group | null = null
  let filterNeedle: THREE.Group | null = null

  const sectionCenter: Record<string, number> = {}

  let cursor = -totalLength / 2
  sections.forEach((section, index) => {
    const left = cursor
    const right = left + section.length
    const cx = (left + right) / 2
    sectionCenter[section.id] = cx
    const shell = new THREE.Group()
    const internals = new THREE.Group()

    // 箱体：镀锌板 + 铝型材框架 + 前部剖视开口
    shell.add(box(section.length, 0.1, depth, casingTop, cx, topY, 0))
    shell.add(box(section.length, 0.1, depth, casing, cx, botY, 0))
    shell.add(box(section.length, height - 0.22, 0.08, inner, cx, cy, -depth / 2 + 0.04))
    shell.add(box(section.length, 0.04, 0.02, casingDark, cx, cy, -depth / 2 + 0.1))
    shell.add(box(section.length, 0.13, 0.15, frameMat, cx, topY - 0.02, depth / 2 - 0.075))
    shell.add(box(section.length, 0.13, 0.15, frameMat, cx, botY + 0.02, depth / 2 - 0.075))
    shell.add(box(section.length - 0.16, 0.11, 0.03, mat(section.accent, 0.5, 0.3), cx, topY - 0.02, depth / 2 + 0.01))
    shell.add(box(section.length, 0.3, 0.06, casingDark, cx, botY + 0.21, depth / 2 - 0.03))
    for (let rivet = 0; rivet < Math.floor(section.length / 0.45); rivet += 1) {
      const pin = cyl(0.024, 0.024, 0.03, steel, left + 0.28 + rivet * 0.45, topY - 0.02, depth / 2 + 0.005, 6)
      pin.rotation.x = Math.PI / 2
      shell.add(pin)
    }
    if (index === 0) {
      shell.add(box(0.14, 0.3, depth - 0.1, frameMat, left + 0.07, topY - 0.2, 0))
      shell.add(box(0.14, 0.3, depth - 0.1, frameMat, left + 0.07, botY + 0.2, 0))
      for (const z of [-depth / 2 + 0.16, depth / 2 - 0.16]) {
        shell.add(box(0.14, height - 0.4, 0.3, frameMat, left + 0.07, cy, z))
      }
    } else {
      shell.add(box(0.14, height, depth - 0.08, frameMat, left + 0.07, cy, 0))
    }
    if (index === sections.length - 1) {
      shell.add(box(0.14, height, depth - 0.08, frameMat, right - 0.07, cy, 0))
    }
    tagPart(shell, section.id, section.name)

    if (index === 0) {
      // 防雨百叶
      for (let slatIndex = 0; slatIndex < 9; slatIndex += 1) {
        const slat = box(0.06, 0.24, depth - 0.6, casingDark, left + 0.22, cy - 1.15 + slatIndex * 0.29, 0)
        slat.rotation.z = 0.45
        internals.add(slat)
      }
      // 新风阀：0% 全关（叶片封堵），100% 全开
      for (let bladeIndex = 0; bladeIndex < 5; bladeIndex += 1) {
        const pivot = new THREE.Group()
        pivot.position.set(left + 0.85, cy - 1.0 + bladeIndex * 0.5, 0)
        pivot.add(box(0.05, 0.46, depth - 1.0, alu, 0, 0, 0))
        internals.add(pivot)
        freshPivots.push(pivot)
      }
      internals.add(box(0.04, 2.3, 0.04, steel, left + 0.85, cy, -depth / 2 + 0.34))
      internals.add(box(0.28, 0.36, 0.28, dark, left + 0.85, cy + 1.38, depth / 2 - 0.34))
      const shaft = cyl(0.045, 0.045, 0.5, steel, left + 0.85, cy + 1.38, depth / 2 - 0.62, 10)
      shaft.rotation.x = Math.PI / 2
      internals.add(shaft)
      const freshLamp = cyl(0.06, 0.06, 0.04, freshLampMat, left + 0.85, cy + 1.6, depth / 2 - 0.34, 12)
      freshLamp.rotation.x = Math.PI / 2
      internals.add(freshLamp)
    }

    if (index === 1) {
      // 回风入口 + 回风阀（与新风阀反向联动）
      internals.add(box(1.2, 0.85, 1.6, casing, cx - 0.15, topY + 0.42, 0))
      internals.add(box(1.32, 0.08, 1.72, frameMat, cx - 0.15, topY + 0.02, 0))
      internals.add(box(1.34, 0.08, 1.74, frameMat, cx - 0.15, topY + 0.86, 0))
      for (let bladeIndex = 0; bladeIndex < 4; bladeIndex += 1) {
        const pivot = new THREE.Group()
        pivot.position.set(cx - 0.15, topY + 0.42, -0.58 + bladeIndex * 0.39)
        pivot.add(box(1.06, 0.05, 0.36, alu, 0, 0, 0))
        internals.add(pivot)
        returnPivots.push(pivot)
      }
      const baffle = box(0.06, 2.1, 2.2, casingDark, left + 0.62, cy, 0.3)
      baffle.rotation.z = 0.4
      internals.add(baffle)
    }

    if (index === 2) {
      // 初效板式过滤器
      for (const z of [-0.95, 0.05, 1.05]) {
        internals.add(box(0.1, 2.3, 0.84, filterMat, left + 0.5, cy, z))
        for (let pleat = 0; pleat < 5; pleat += 1) {
          internals.add(box(0.02, 2.2, 0.05, alu, left + 0.56, cy, z - 0.3 + pleat * 0.15))
        }
      }
      // 中效袋式过滤器
      for (const dz of [-0.68, 0.68]) {
        for (const dy of [-0.58, 0.58]) {
          internals.add(roundedBox(0.52, 1.1, 0.58, 0.02, filterBagMat, left + 1.55, cy + dy, dz))
          internals.add(box(0.05, 1.24, 0.7, frameMat, left + 1.28, cy + dy, dz))
        }
      }
      // 压差表（指针随报警偏转）
      const dialGroup = new THREE.Group()
      dialGroup.position.set(cx + 0.5, cy + 0.95, depth / 2 - 0.02)
      const face = cyl(0.24, 0.24, 0.05, mat(0xeef2f6, 0.4, 0.2), 0, 0, 0, 20)
      face.rotation.x = Math.PI / 2
      dialGroup.add(face)
      dialGroup.add(cyl(0.245, 0.245, 0.03, dark, 0, 0, -0.02, 20))
      const needlePivot = new THREE.Group()
      needlePivot.position.set(0, 0, 0.03)
      needlePivot.add(box(0.026, 0.19, 0.02, mat(0xc02f2f, 0.5, 0.3), 0, 0.075, 0))
      needlePivot.rotation.z = 0.35
      dialGroup.add(needlePivot)
      internals.add(dialGroup)
      filterNeedle = needlePivot
      // 压差开关报警灯
      internals.add(box(0.22, 0.07, 0.22, dark, cx - 0.5, cy + 1.28, depth / 2 - 0.08))
      internals.add(cyl(0.095, 0.095, 0.18, alarmMat, cx - 0.5, cy + 1.4, depth / 2 - 0.08, 16))
      internals.add(cyl(0.1, 0.1, 0.04, mat(0x2f1a1a, 0.4, 0.4), cx - 0.5, cy + 1.5, depth / 2 - 0.08, 16))
      internals.add(box(1.9, 0.1, 0.05, alarmMat, cx + 0.45, topY - 0.18, depth / 2 - 0.03))
    }

    if (index === 3) {
      // 表冷器：铜管铝翅片盘管 + 集管 + 凝水盘 + 挡水板
      for (let row = 0; row < 5; row += 1) {
        for (let pass = 0; pass < 8; pass += 1) {
          const tubeMesh = cyl(0.043, 0.043, depth - 0.7, copper, left + 0.45 + pass * 0.115, cy - 1.0 + row * 0.5, 0, 12)
          tubeMesh.rotation.x = Math.PI / 2
          internals.add(tubeMesh)
        }
      }
      for (let finIndex = 0; finIndex < 15; finIndex += 1) {
        internals.add(box(0.016, 2.54, depth - 0.62, finMat, left + 0.45 + finIndex * 0.062, cy, 0))
      }
      internals.add(box(2.5, 2.35, 0.03, mat(0x3f4a55, 0.78, 0.2), cx + 0.55, cy, -depth / 2 + 0.12))
      for (const z of [-1.42, 1.42]) {
        internals.add(cyl(0.1, 0.1, 2.5, copper, left + 0.55, cy, z, 14))
      }
      internals.add(box(2.5, 0.14, depth - 0.36, steel, cx + 0.35, botY + 0.3, 0))
      internals.add(
        pipePath(
          [
            new THREE.Vector3(cx + 1.25, botY + 0.24, 0.95),
            new THREE.Vector3(cx + 1.25, 0.55, 0.95),
            new THREE.Vector3(cx + 1.25, 0.55, 1.22),
            new THREE.Vector3(cx + 1.25, 0.2, 1.22),
          ],
          0.07,
          dark,
        ),
      )
      for (let vaneIndex = 0; vaneIndex < 6; vaneIndex += 1) {
        const vane = box(0.03, 2.25, depth - 0.9, alu, right - 0.8 + vaneIndex * 0.115, cy, 0)
        vane.rotation.z = 0.55
        internals.add(vane)
      }
      // 冷冻水供回水管 + 电动调节阀（开度指示盘随开度转动）
      internals.add(
        pipePath(
          [
            new THREE.Vector3(left + 0.55, cy + 1.15, 1.42),
            new THREE.Vector3(left + 0.55, cy + 1.15, depth / 2 + 0.45),
            new THREE.Vector3(left + 0.55, 1.0, depth / 2 + 0.45),
          ],
          0.11,
          insulation,
        ),
      )
      internals.add(valve(0.11, mat(0x2f6f9f, 0.4, 0.45), new THREE.Vector3(left + 0.55, cy + 1.15, depth / 2 + 0.02), 'z'))
      const actuator = new THREE.Group()
      actuator.position.set(left + 0.55, cy + 1.15, depth / 2 + 0.24)
      actuator.add(box(0.32, 0.32, 0.26, dark, 0, 0, 0))
      const actuatorFace = cyl(0.16, 0.16, 0.04, mat(0xeef2f6, 0.4, 0.2), 0, 0, 0.15, 18)
      actuatorFace.rotation.x = Math.PI / 2
      actuator.add(actuatorFace)
      const actuatorNeedle = new THREE.Group()
      actuatorNeedle.position.set(0, 0, 0.17)
      actuatorNeedle.add(box(0.022, 0.13, 0.02, mat(0x2f6fd0, 0.5, 0.3), 0, 0.055, 0))
      actuator.add(actuatorNeedle)
      internals.add(actuator)
      coilNeedle = actuatorNeedle
      // 冷凝水滴
      for (let dropIndex = 0; dropIndex < 6; dropIndex += 1) {
        const drop = new THREE.Mesh(new THREE.SphereGeometry(0.05, 8, 8), dropMat)
        drop.userData.offset = dropIndex / 6
        drop.userData.x = left + 0.9 + (dropIndex % 3) * 0.36
        drop.userData.z = -0.8 + (dropIndex % 2) * 1.2
        internals.add(drop)
        drops.push(drop)
      }
    }

    if (index === 4) {
      // 电加热器：翅片电热管 + 接线盒 + 温控与高温保护
      for (let row = 0; row < 3; row += 1) {
        for (let col = 0; col < 5; col += 1) {
          const heaterTube = cyl(0.062, 0.062, depth - 1.1, heaterMat, left + 0.6 + col * 0.3, cy - 0.75 + row * 0.75, 0, 10)
          heaterTube.rotation.x = Math.PI / 2
          internals.add(heaterTube)
        }
        internals.add(box(1.7, 0.12, 0.12, frameMat, left + 1.1, cy - 0.75 + row * 0.75, -depth / 2 + 0.5))
      }
      for (let finIndex = 0; finIndex < 7; finIndex += 1) {
        internals.add(box(1.62, 2.0, 0.016, alu, left + 0.55 + finIndex * 0.24, cy, depth / 2 - 1.2))
      }
      internals.add(box(0.5, 0.42, 0.3, dark, left + 0.55, cy + 1.4, -depth / 2 + 0.35))
      heatZone.position.set(cx, cy, 0)
      internals.add(heatZone)
      internals.add(box(0.34, 0.24, 0.2, casingDark, left + 1.4, botY + 0.5, depth / 2 - 0.12))
      const heaterLamp = cyl(0.03, 0.03, 0.02, screen, left + 1.33, botY + 0.54, depth / 2 - 0.01, 10)
      heaterLamp.rotation.x = Math.PI / 2
      internals.add(heaterLamp)
      for (let waveIndex = 0; waveIndex < 8; waveIndex += 1) {
        const wave = new THREE.Mesh(new THREE.SphereGeometry(0.09, 8, 8), heatMat)
        wave.userData.offset = waveIndex / 8
        wave.userData.x = left + 0.7 + (waveIndex % 4) * 0.3
        wave.userData.z = -0.9 + ((waveIndex * 3) % 5) * 0.45
        internals.add(wave)
        heatWaves.push(wave)
      }
    }

    if (index === 5) {
      // 干蒸汽加湿：喷管 + 蒸汽立管 + 电动阀
      const sprayPipe = cyl(0.09, 0.09, depth - 0.9, steel, cx, cy + 0.3, 0, 14)
      sprayPipe.rotation.x = Math.PI / 2
      internals.add(sprayPipe)
      for (let holeIndex = 0; holeIndex < 8; holeIndex += 1) {
        internals.add(cyl(0.028, 0.028, 0.24, steel, cx, cy + 0.16, -1.2 + holeIndex * 0.34, 8))
      }
      internals.add(
        pipePath(
          [
            new THREE.Vector3(cx, cy + 0.3, -1.35),
            new THREE.Vector3(cx, topY + 0.9, -1.35),
            new THREE.Vector3(cx, topY + 0.9, 0.15),
          ],
          0.1,
          insulation,
        ),
      )
      internals.add(box(0.24, 0.28, 0.24, dark, cx, topY + 0.5, -1.35))
      for (let puffIndex = 0; puffIndex < 8; puffIndex += 1) {
        const puff = new THREE.Mesh(new THREE.SphereGeometry(0.09, 8, 8), steamMat)
        puff.userData.offset = puffIndex / 8
        puff.userData.x = cx + ((puffIndex % 3) - 1) * 0.32
        puff.userData.z = -0.95 + (puffIndex % 4) * 0.6
        internals.add(puff)
        steam.push(puff)
      }
    }

    if (index === 6) {
      // 送风机：双进风离心叶轮 + 电机 + 减振基础 + 帆布软接
      internals.add(box(2.85, 0.14, 2.85, dark, cx, botY + 0.32, 0))
      for (const dx of [-1.15, 1.15]) {
        for (const dz of [-1.15, 1.15]) {
          internals.add(cyl(0.13, 0.13, 0.22, rubber, cx + dx, botY + 0.13, dz, 12))
        }
      }
      for (const dz of [-0.76, 0.76]) {
        const rim = new THREE.Mesh(new THREE.TorusGeometry(1.18, 0.09, 10, 36), fanShell)
        rim.position.set(cx, cy + 0.3, dz)
        rim.castShadow = true
        internals.add(rim)
      }
      const wheel = new THREE.Group()
      wheel.position.set(cx, cy + 0.3, 0)
      const hub = cyl(0.26, 0.26, 1.36, dark, 0, 0, 0, 18)
      hub.rotation.x = Math.PI / 2
      wheel.add(hub)
      for (let bladeIndex = 0; bladeIndex < 14; bladeIndex += 1) {
        const arm = new THREE.Group()
        arm.rotation.z = (bladeIndex / 14) * Math.PI * 2
        const blade = box(0.5, 0.06, 1.24, alu, 0.76, 0, 0)
        blade.rotation.y = 0.42
        arm.add(blade)
        wheel.add(arm)
      }
      internals.add(wheel)
      fanWheel = wheel
      internals.add(box(1.25, 0.14, 0.9, dark, cx + 0.95, botY + 0.94, -0.95))
      const motor = cyl(0.32, 0.32, 1.0, motorMat, cx + 1.1, botY + 1.3, -0.95, 22)
      motor.rotation.x = Math.PI / 2
      internals.add(motor)
      internals.add(box(0.7, 0.48, 0.6, yellow, cx + 0.5, botY + 0.64, -0.95))
      for (let ribIndex = 0; ribIndex < 4; ribIndex += 1) {
        internals.add(box(0.05, height - 0.5, 0.12, rubber, right - 0.16, cy, -1.45 + ribIndex * 0.97))
      }
      const fanLamp = cyl(0.07, 0.07, 0.05, fanLampMat, cx, topY - 0.34, depth / 2 - 0.2, 12)
      fanLamp.rotation.x = Math.PI / 2
      internals.add(fanLamp)
    }

    if (index === 7) {
      // 消声段：四片阻性消声片
      for (let splitterIndex = 0; splitterIndex < 4; splitterIndex += 1) {
        const z = -1.1 + splitterIndex * 0.73
        internals.add(box(section.length - 0.7, 2.6, 0.22, casingDark, cx, cy, z))
        internals.add(box(section.length - 0.7, 2.6, 0.02, dark, cx, cy, z + 0.12))
        internals.add(box(section.length - 0.7, 2.6, 0.02, dark, cx, cy, z - 0.12))
      }
    }

    if (index === 8) {
      // 出风段：均流格栅 + 出风阀
      for (let bladeIndex = 0; bladeIndex < 4; bladeIndex += 1) {
        const pivot = new THREE.Group()
        pivot.position.set(left + 0.65, cy - 0.85 + bladeIndex * 0.57, 0)
        pivot.add(box(0.06, 0.5, depth - 1.0, alu, 0, 0, 0))
        pivot.rotation.z = -0.45
        internals.add(pivot)
      }
      for (let barIndex = 0; barIndex < 7; barIndex += 1) {
        internals.add(box(0.05, 2.5, 0.05, alu, right - 0.3, cy, -1.25 + barIndex * 0.42))
      }
    }

    group.add(shell)
    group.add(internals)
    group.add(nameplate(section.name, new THREE.Vector3(cx, topY - 0.16, depth / 2 + 0.03), 0.34))
    cursor = right
  })

  // 运行状态浮标：随控制项实时刷新
  interface StatusTag {
    ctx: CanvasRenderingContext2D | null
    canvas: HTMLCanvasElement
    texture: THREE.CanvasTexture
    title: string
  }
  const makeStatusTag = (title: string, x: number, z: number): StatusTag => {
    const canvas = document.createElement('canvas')
    canvas.width = 512
    canvas.height = 148
    const ctx = canvas.getContext('2d')
    const texture = new THREE.CanvasTexture(canvas)
    texture.colorSpace = THREE.SRGBColorSpace
    const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: texture, transparent: true, depthWrite: false }))
    sprite.position.set(x, topY + 0.86, z)
    sprite.scale.set(2.25, 0.65, 1)
    group.add(sprite)
    return { ctx, canvas, texture, title }
  }
  const paintTag = (tag: StatusTag, value: string, tone: string): void => {
    const { ctx, canvas, texture, title } = tag
    if (ctx == null) {
      return
    }
    ctx.clearRect(0, 0, canvas.width, canvas.height)
    ctx.fillStyle = 'rgba(8, 18, 30, 0.88)'
    ctx.fillRect(4, 4, canvas.width - 8, canvas.height - 8)
    ctx.strokeStyle = tone
    ctx.lineWidth = 6
    ctx.strokeRect(4, 4, canvas.width - 8, canvas.height - 8)
    ctx.fillStyle = '#8ea6bd'
    ctx.font = '32px "Microsoft YaHei", "PingFang SC", sans-serif'
    ctx.textAlign = 'left'
    ctx.textBaseline = 'middle'
    ctx.fillText(title, 26, 40)
    ctx.fillStyle = '#eef6ff'
    ctx.font = 'bold 56px "Microsoft YaHei", "PingFang SC", sans-serif'
    ctx.fillText(value, 26, 98)
    texture.needsUpdate = true
  }
  const freshTag = makeStatusTag('新风阀', sectionCenter['section-fresh'] ?? 0, -0.4)
  const coilTag = makeStatusTag('冷水阀开度', sectionCenter['section-coil'] ?? 0, -0.4)
  const filterTag = makeStatusTag('过滤压差', sectionCenter['section-filter'] ?? 0, -0.4)
  const heaterTag = makeStatusTag('电加热', sectionCenter['section-heat'] ?? 0, -0.4)
  const fanTag = makeStatusTag('送风机', sectionCenter['section-fan'] ?? 0, -0.4)
  const refreshTags = (): void => {
    paintTag(
      freshTag,
      runtime.freshDamper > 0 ? `开 ${Math.round(runtime.freshDamper)}%` : '关闭',
      runtime.freshDamper > 0 ? '#22c55e' : '#64748b',
    )
    paintTag(coilTag, `${Math.round(runtime.coilValve)}%`, runtime.coilValve > 8 ? '#38bdf8' : '#64748b')
    paintTag(
      filterTag,
      runtime.filterAlarm ? '压差报警' : '压差正常',
      runtime.filterAlarm ? '#ef4444' : '#22c55e',
    )
    paintTag(heaterTag, runtime.heaterOn ? '加热中' : '停止', runtime.heaterOn ? '#f97316' : '#64748b')
    paintTag(
      fanTag,
      runtime.fanOn ? `${Math.round(runtime.fanSpeed)} Hz` : '停止',
      runtime.fanOn ? '#22c55e' : '#64748b',
    )
  }
  refreshTags()

  // 出风管：方变圆 + 法兰 + 出口格栅
  const ductX = totalLength / 2 - 1.05
  group.add(tagPart(box(1.85, 0.85, 2.0, ductMat, ductX, topY + 0.44, 0), 'duct', '出风管'))
  group.add(tagPart(box(0.92, 0.55, 1.05, ductMat, ductX, topY + 1.12, 0), 'duct', '出风管'))
  group.add(tagPart(cyl(0.84, 0.84, 2.0, ductMat, ductX, topY + 2.38, 0, 30), 'duct', '出风管'))
  for (let index = 0; index < 3; index += 1) {
    group.add(box(1.93, 0.06, 2.08, frameMat, ductX, topY + 0.18 + index * 0.29, 0))
  }
  for (const dy of [1.45, 2.9]) {
    group.add(cyl(0.9, 0.9, 0.08, frameMat, ductX, topY + dy, 0, 30))
  }
  group.add(cyl(0.82, 0.82, 0.04, dark, ductX, topY + 3.36, 0, 30))
  for (const angle of [0, Math.PI / 3, (Math.PI * 2) / 3]) {
    const bar = box(1.58, 0.03, 0.05, steel, ductX, topY + 3.39, 0)
    bar.rotation.y = angle
    group.add(bar)
  }
  for (let index = 0; index < 6; index += 1) {
    const puff = new THREE.Mesh(new THREE.SphereGeometry(0.07, 8, 8), airMat)
    puff.userData.offset = index / 6
    group.add(puff)
    ductFlow.push(puff)
  }

  // 机内气流（送风机运行时可见）
  for (let index = 0; index < 18; index += 1) {
    const puff = new THREE.Mesh(new THREE.SphereGeometry(0.06, 8, 8), airMat)
    puff.userData.offset = index / 18
    puff.userData.y = -1.1 + ((index * 7) % 9) * 0.27
    puff.userData.z = -1.3 + ((index * 5) % 7) * 0.4
    group.add(puff)
    airflow.push(puff)
  }

  // 控制柜
  const cabinet = new THREE.Group()
  cabinet.position.set(-totalLength / 2 - 0.9, 0, depth / 2 + 0.1)
  cabinet.add(box(1.2, 2.0, 0.62, cabinetMat, 0, 1.32, 0))
  cabinet.add(box(1.09, 1.86, 0.02, mat(0x697581, 0.44, 0.45), 0, 1.32, 0.32))
  cabinet.add(box(1.28, 0.1, 0.7, dark, 0, 0.28, 0))
  cabinet.add(box(0.7, 0.44, 0.03, screen, 0, 1.68, 0.33))
  cabinet.add(box(0.64, 0.05, 0.02, dark, 0, 1.16, 0.33))
  cabinet.add(box(0.64, 0.05, 0.02, dark, 0, 1.03, 0.33))
  const cabinetLamp = cyl(0.045, 0.045, 0.02, screen, 0.4, 1.4, 0.33, 10)
  cabinetLamp.rotation.x = Math.PI / 2
  cabinet.add(cabinetLamp)
  tagPart(cabinet, 'ahu-panel', '机组控制柜')
  group.add(cabinet)

  let freshAngle = -1.0
  let returnAngle = -0.4
  let fanAngle = 0
  let lastElapsed = 0

  return {
    group,
    center: new THREE.Vector3(0, 2.9, 0),
    radius: 16,
    setState: (state) => {
      Object.assign(runtime, state)
      refreshTags()
    },
    update: (elapsed) => {
      const delta = Math.min(0.06, Math.max(0.001, elapsed - lastElapsed))
      lastElapsed = elapsed
      const ease = Math.min(1, delta * 5)
      const clamp01 = (value: number): number => Math.min(1, Math.max(0, value))

      // 新风阀开度：0% 封堵、100% 全开
      const freshTarget = -1.32 * clamp01(runtime.freshDamper / 100)
      freshAngle += (freshTarget - freshAngle) * ease
      for (const pivot of freshPivots) {
        pivot.rotation.z = freshAngle
      }
      // 回风阀与新风阀反向联动
      const returnTarget = -1.2 * clamp01(1 - runtime.freshDamper / 100)
      returnAngle += (returnTarget - returnAngle) * ease
      for (const pivot of returnPivots) {
        pivot.rotation.x = returnAngle
      }
      // 送风机转速
      if (runtime.fanOn) {
        fanAngle += delta * (3 + runtime.fanSpeed * 0.09)
      }
      if (fanWheel != null) {
        fanWheel.rotation.z = fanAngle
      }
      // 电加热启停
      heaterMat.emissiveIntensity = runtime.heaterOn ? 1.35 + Math.sin(elapsed * 5.2) * 0.25 : 0
      // 过滤网压差报警
      alarmMat.emissiveIntensity = runtime.filterAlarm ? 0.6 + Math.abs(Math.sin(elapsed * 4)) * 2.6 : 0.06
      if (filterNeedle != null) {
        const target = runtime.filterAlarm ? 1.0 : 0.3
        filterNeedle.rotation.z += (target - filterNeedle.rotation.z) * ease
      }
      // 冷水阀开度指示
      if (coilNeedle != null) {
        const target = -1.15 + 2.3 * clamp01(runtime.coilValve / 100)
        coilNeedle.rotation.z += (target - coilNeedle.rotation.z) * ease
      }
      // 气流粒子
      for (const puff of airflow) {
        puff.visible = runtime.fanOn
        const offset = Number(puff.userData.offset ?? 0)
        const t = (elapsed * 0.09 + offset) % 1
        puff.position.set(
          -totalLength / 2 + t * totalLength,
          cy + Number(puff.userData.y ?? 0),
          Number(puff.userData.z ?? 0),
        )
      }
      for (const puff of ductFlow) {
        puff.visible = runtime.fanOn
        const offset = Number(puff.userData.offset ?? 0)
        const t = (elapsed * 0.5 + offset) % 1
        puff.position.set(ductX, topY + 3.4 + t * 1.5, 0)
        puff.scale.setScalar(1 - t * 0.5)
      }
      // 冷凝水：冷水阀开启才有
      const cooling = runtime.coilValve > 8
      for (const drop of drops) {
        drop.visible = cooling
        const t = (elapsed * 0.6 + Number(drop.userData.offset ?? 0)) % 1
        drop.position.set(Number(drop.userData.x ?? 0), cy - 0.5 - t * 1.0, Number(drop.userData.z ?? 0))
      }
      // 加湿蒸汽
      for (const puff of steam) {
        const t = (elapsed * 0.3 + Number(puff.userData.offset ?? 0)) % 1
        puff.position.set(Number(puff.userData.x ?? 0), cy + 0.15 + t * 2.0, Number(puff.userData.z ?? 0))
        puff.scale.setScalar(0.5 + t * 1.4)
      }
      // 电加热热气流
      for (const wave of heatWaves) {
        wave.visible = runtime.heaterOn
        const t = (elapsed * 0.42 + Number(wave.userData.offset ?? 0)) % 1
        wave.position.set(Number(wave.userData.x ?? 0), cy - 0.8 + t * 2.4, Number(wave.userData.z ?? 0))
        wave.scale.setScalar(0.6 + t * 1.2)
      }
      // 指示灯与热区光晕
      freshLampMat.emissiveIntensity = runtime.freshDamper > 0 ? 1.3 : 0.04
      fanLampMat.emissiveIntensity = runtime.fanOn ? 1.3 : 0.04
      heatZone.visible = runtime.heaterOn
      if (runtime.heaterOn) {
        heatZoneMat.opacity = 0.1 + Math.abs(Math.sin(elapsed * 3.2)) * 0.14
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

