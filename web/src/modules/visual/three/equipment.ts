import * as THREE from 'three'

/** 可单独展示的设备类型。 */
export type EquipmentKind = 'chiller' | 'ahu' | 'heatpump'

export interface EquipmentScene {
  group: THREE.Group
  /** 相机对准的中心与包围半径，用于自适应取景。 */
  center: THREE.Vector3
  radius: number
  update: (elapsed: number) => void
}

const C = {
  shell: 0xdfe7ef,
  shellDark: 0x9fb1c2,
  steel: 0x8b9cb0,
  darkSteel: 0x2f3d4d,
  copper: 0xb87333,
  brass: 0xc9a227,
  pipeBlue: 0x2f6f9f,
  pipeRed: 0xa6402f,
  insulation: 0xe8edf2,
  base: 0x1b2836,
  grate: 0x30414f,
  yellow: 0xeab308,
  green: 0x1f4d3a,
  screen: 0x22d3ee,
}

function standard(color: number, roughness = 0.42, metalness = 0.55): THREE.MeshStandardMaterial {
  return new THREE.MeshStandardMaterial({ color, roughness, metalness })
}

function box(
  w: number,
  h: number,
  d: number,
  material: THREE.Material,
  x = 0,
  y = 0,
  z = 0,
): THREE.Mesh {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), material)
  mesh.position.set(x, y, z)
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
}

function cylinder(
  radiusTop: number,
  radiusBottom: number,
  height: number,
  material: THREE.Material,
  x = 0,
  y = 0,
  z = 0,
  segments = 28,
): THREE.Mesh {
  const mesh = new THREE.Mesh(
    new THREE.CylinderGeometry(radiusTop, radiusBottom, height, segments),
    material,
  )
  mesh.position.set(x, y, z)
  mesh.castShadow = true
  mesh.receiveShadow = true
  return mesh
}

/** 沿 X 轴横置的圆柱（管道、筒体）。 */
function pipeX(radius: number, length: number, material: THREE.Material, x = 0, y = 0, z = 0): THREE.Mesh {
  const mesh = cylinder(radius, radius, length, material, x, y, z)
  mesh.rotation.z = Math.PI / 2
  return mesh
}

function pipeZ(radius: number, length: number, material: THREE.Material, x = 0, y = 0, z = 0): THREE.Mesh {
  const mesh = cylinder(radius, radius, length, material, x, y, z)
  mesh.rotation.x = Math.PI / 2
  return mesh
}

/** 法兰：沿 X 轴的扁圆盘。 */
function flangeX(radius: number, material: THREE.Material, x: number, y: number, z: number): THREE.Mesh {
  const mesh = cylinder(radius, radius, 0.12, material, x, y, z)
  mesh.rotation.z = Math.PI / 2
  return mesh
}

function buildChillerPlant(): EquipmentScene {
  const group = new THREE.Group()
  const shell = standard(C.shell, 0.32, 0.6)
  const shellDark = standard(C.shellDark, 0.4, 0.5)
  const steel = standard(C.steel, 0.35, 0.85)
  const darkSteel = standard(C.darkSteel, 0.5, 0.7)
  const supply = standard(C.pipeBlue, 0.35, 0.7)
  const ret = standard(C.pipeRed, 0.35, 0.7)
  const insulation = standard(C.insulation, 0.75, 0.1)
  const base = standard(C.base, 0.7, 0.4)
  const grate = standard(C.grate, 0.65, 0.6)
  const yellow = standard(C.yellow, 0.5, 0.3)
  const screen = new THREE.MeshStandardMaterial({
    color: 0x0b1f2c,
    emissive: new THREE.Color(C.screen),
    emissiveIntensity: 1.1,
    roughness: 0.3,
  })

  // 机房地面与安全线
  group.add(box(32, 0.3, 20, base, 0, -0.15, 0))
  for (let index = 0; index < 8; index += 1) {
    group.add(box(0.1, 0.02, 19, grate, -14 + index * 4, 0.02, 0))
  }
  group.add(box(31, 0.03, 0.14, yellow, 0, 0.02, -9.4))
  group.add(box(31, 0.03, 0.14, yellow, 0, 0.02, 9.4))

  // 两台离心式冷水机组
  const chillers = [-6.5, 4.5]
  for (const [index, cx] of chillers.entries()) {
    group.add(box(0.24, 0.02, 3.2, yellow, cx - 4.6, 0.03, index === 0 ? -3.6 : 3.6))
    const z = index === 0 ? -3.6 : 3.6
    // 底撬
    group.add(box(9.4, 0.3, 3.2, darkSteel, cx, 0.15, z))
    // 冷凝器与蒸发器筒体
    const barrel = pipeX(0.95, 7.4, shell, cx, 1.35, z)
    group.add(barrel)
    group.add(pipeX(1.02, 0.24, shellDark, cx - 3.8, 1.35, z))
    group.add(pipeX(1.02, 0.24, shellDark, cx + 3.8, 1.35, z))
    // 压缩机与电机
    group.add(pipeX(0.62, 1.9, shellDark, cx - 1.9, 2.45, z))
    group.add(cylinder(0.42, 0.42, 1.5, steel, cx - 2.6, 2.45, z, 20))
    group.add(box(1.5, 0.95, 1.1, shellDark, cx + 2.5, 2.2, z))
    // 控制柜
    group.add(box(1.1, 1.6, 0.55, shell, cx + 4.3, 1.1, z + 1.4))
    group.add(box(0.5, 0.3, 0.05, screen, cx + 4.3, 1.45, z + 1.7))
    // 接管
    group.add(cylinder(0.3, 0.3, 1.6, insulation, cx - 2.9, 2.0, z, 20))
    group.add(cylinder(0.3, 0.3, 2.6, insulation, cx + 2.2, 2.2, z, 20))
    group.add(flangeX(0.36, steel, cx + 2.2, 3.4, z))
  }

  // 分水器 / 集水器
  group.add(pipeX(0.42, 29, supply, 0, 3.5, -6.6))
  group.add(pipeX(0.42, 29, ret, 0, 3.5, 6.6))
  for (let index = 0; index < 8; index += 1) {
    const x = -12.5 + index * 3.6
    group.add(flangeX(0.52, steel, x, 3.5, -6.6))
    group.add(flangeX(0.52, steel, x, 3.5, 6.6))
  }
  // 管道支吊架
  for (let index = 0; index < 5; index += 1) {
    const x = -12 + index * 6
    for (const z of [-6.6, 6.6]) {
      group.add(box(0.16, 3.5, 0.16, steel, x, 1.75, z))
      group.add(box(0.5, 0.12, 0.5, steel, x, 3.5, z))
    }
  }

  // 三台立式水泵
  for (let index = 0; index < 3; index += 1) {
    const px = 8.2
    const pz = -4.4 + index * 4.4
    group.add(box(3.2, 0.24, 2.2, darkSteel, px, 0.12, pz))
    group.add(cylinder(0.66, 0.66, 1.3, shell, px, 0.95, pz, 26))
    group.add(cylinder(0.5, 0.5, 1.5, shellDark, px, 2.35, pz, 22))
    group.add(cylinder(0.2, 0.2, 0.4, steel, px, 3.3, pz, 16))
    // 进出水管
    group.add(pipeX(0.26, 2.4, supply, px - 1.5, 1.6, pz))
    group.add(pipeX(0.26, 2.4, ret, px + 1.5, 2.9, pz))
    // 阀门
    const valve = new THREE.Mesh(new THREE.TorusGeometry(0.3, 0.11, 12, 20), standard(C.brass, 0.3, 0.9))
    valve.position.set(px - 1.4, 2.2, pz)
    valve.rotation.x = Math.PI / 2
    group.add(valve)
    group.add(cylinder(0.06, 0.06, 0.9, steel, px - 1.4, 2.65, pz, 10))
  }

  // 水流粒子：沿供回水干管移动
  const flowMaterial = new THREE.MeshStandardMaterial({
    color: 0x7dd3fc,
    emissive: new THREE.Color(0x38bdf8),
    emissiveIntensity: 1.4,
    transparent: true,
    opacity: 0.9,
  })
  const flows: THREE.Mesh[] = []
  for (let index = 0; index < 10; index += 1) {
    const sphere = new THREE.Mesh(new THREE.SphereGeometry(0.14, 12, 12), flowMaterial)
    sphere.userData.offset = index / 10
    group.add(sphere)
    flows.push(sphere)
  }

  return {
    group,
    center: new THREE.Vector3(0, 2.2, 0),
    radius: 16,
    update: (elapsed) => {
      for (const sphere of flows) {
        const offset = Number(sphere.userData.offset ?? 0)
        const t = (elapsed * 0.12 + offset) % 1
        const x = -14 + t * 28
        const onSupply = offset >= 0.5
        sphere.position.set(x, 3.5, onSupply ? -6.6 : 6.6)
      }
    },
  }
}

function buildAhu(): EquipmentScene {
  const group = new THREE.Group()
  const shell = standard(C.shell, 0.35, 0.5)
  const panel = standard(0xc7d3df, 0.4, 0.45)
  const steel = standard(C.steel, 0.35, 0.85)
  const darkSteel = standard(C.darkSteel, 0.5, 0.7)
  const copper = standard(C.copper, 0.3, 0.9)
  const yellow = standard(C.yellow, 0.5, 0.3)
  const screen = new THREE.MeshStandardMaterial({
    color: 0x0b1f2c,
    emissive: new THREE.Color(C.screen),
    emissiveIntensity: 1.1,
    roughness: 0.3,
  })
  const glass = new THREE.MeshStandardMaterial({
    color: 0xcfe8ff,
    transparent: true,
    opacity: 0.22,
    roughness: 0.08,
    metalness: 0.4,
    side: THREE.DoubleSide,
  })

  const length = 15
  const height = 3.4
  const depth = 3.6
  const y = height / 2 + 0.35

  // 底座与机组箱体
  group.add(box(length + 0.6, 0.35, depth + 0.5, darkSteel, 0, 0.18, 0))
  group.add(box(length, height, depth, shell, 0, y, 0))

  // 分段面板与检修门
  const sections = 6
  for (let index = 0; index <= sections; index += 1) {
    const x = -length / 2 + (length / sections) * index
    group.add(box(0.08, height, 0.06, panel, x, y, depth / 2 + 0.02))
    group.add(box(0.08, height, 0.06, panel, x, y, -depth / 2 - 0.02))
  }
  for (let index = 0; index < 5; index += 1) {
    const x = -length / 2 + (length / sections) * (index + 0.5)
    if (index === 2) {
      // 表冷段做剖视：玻璃面板内可见铜管翅片
      group.add(box(length / sections - 0.36, 2.3, 0.05, glass, x, y - 0.2, depth / 2 + 0.05))
    } else {
      group.add(box(length / sections - 0.36, 2.3, 0.05, panel, x, y - 0.2, depth / 2 + 0.05))
    }
    group.add(box(0.34, 0.09, 0.12, steel, x + 0.9, y - 0.2, depth / 2 + 0.14))
    group.add(cylinder(0.07, 0.07, 0.34, steel, x - 1.05, y - 0.2, depth / 2 + 0.14, 12))
  }

  // 箱体角柱与上下横梁：工业机组的金属骨架
  for (const cx of [-length / 2, length / 2]) {
    for (const cz of [-depth / 2, depth / 2]) {
      group.add(box(0.16, height, 0.16, steel, cx, y, cz))
    }
  }
  for (const cz of [-depth / 2, depth / 2]) {
    group.add(box(length, 0.14, 0.14, steel, 0, y + height / 2 - 0.07, cz))
    group.add(box(length, 0.14, 0.14, darkSteel, 0, 0.42, cz))
  }

  // 混合段风阀
  for (let index = 0; index < 3; index += 1) {
    const blade = box(0.06, 2.2, 2.6, steel, -length / 2 + 1.4, y, -0.2)
    blade.rotation.z = (index - 1) * 0.35
    group.add(blade)
  }
  group.add(cylinder(0.16, 0.16, 0.9, darkSteel, -length / 2 + 1.4, y + 1.3, -1.2, 14))

  // 过滤段：多道滤网
  for (let index = 0; index < 4; index += 1) {
    group.add(box(0.1, 2.4, 2.8, standard(0xbfc9d4, 0.85, 0.15), -length / 2 + 3.4 + index * 0.7, y, 0))
  }

  // 表冷段：铜管翅片
  for (let index = 0; index < 14; index += 1) {
    group.add(box(0.05, 2.5, 3.0, copper, -1.2 + index * 0.16, y, 0))
  }
  for (const z of [-1.2, 1.2]) {
    group.add(cylinder(0.14, 0.14, 2.6, steel, -0.4, y - 1.5, z, 16).rotateZ(Math.PI / 2))
  }

  // 风机段：透光观察窗 + 叶轮
  group.add(box(3.4, 2.8, 0.06, glass, 3.4, y, depth / 2 + 0.03))
  const fanGroup = new THREE.Group()
  fanGroup.position.set(3.4, y, 0)
  const fanRing = new THREE.Mesh(new THREE.TorusGeometry(1.15, 0.09, 12, 36), steel)
  fanRing.rotation.x = Math.PI / 2
  fanGroup.add(fanRing)
  const hub = cylinder(0.26, 0.26, 0.5, darkSteel, 0, 0, 0, 16)
  hub.rotation.z = Math.PI / 2
  fanGroup.add(hub)
  const blades: THREE.Mesh[] = []
  for (let index = 0; index < 9; index += 1) {
    const blade = box(0.9, 0.06, 0.34, steel, 0.62, 0, 0)
    blade.rotation.x = (index / 9) * Math.PI * 2
    blade.rotation.y = 0.4
    fanGroup.add(blade)
    blades.push(blade)
  }
  group.add(fanGroup)

  // 风机段内部补光，透过观察窗能看到叶轮
  const fanLight = new THREE.PointLight(0x9fd6ff, 8, 9)
  fanLight.position.set(3.4, y + 0.4, 0.9)
  group.add(fanLight)

  // 出风段与风管
  group.add(box(3.2, 2.6, 2.6, shell, -length / 2 + 1.6, y + 2.9, 0))
  group.add(box(2.8, 1.2, 2.2, shell, -length / 2 + 1.6, y + 4.6, 0))
  for (let index = 0; index < 4; index += 1) {
    group.add(box(2.9, 0.06, 2.3, steel, -length / 2 + 1.6, y + 4.2 + index * 0.02, 0))
  }

  // 控制柜与屏幕
  group.add(box(1.3, 1.9, 0.6, panel, length / 2 - 0.9, 1.4, depth / 2 + 0.35))
  group.add(box(0.62, 0.38, 0.05, screen, length / 2 - 0.9, 1.75, depth / 2 + 0.68))

  // 警示标牌
  group.add(box(0.9, 0.4, 0.03, yellow, -length / 2 + 0.9, y + 1.2, depth / 2 + 0.07))

  return {
    group,
    center: new THREE.Vector3(0, 2.6, 0),
    radius: 9.6,
    update: (elapsed) => {
      fanGroup.rotation.x = elapsed * 2.4
      for (const blade of blades) {
        blade.rotation.y = 0.4 + Math.sin(elapsed * 2) * 0.05
      }
    },
  }
}

function buildHeatPump(): EquipmentScene {
  const group = new THREE.Group()
  const shell = standard(0xd7e0e8, 0.36, 0.55)
  const steel = standard(C.steel, 0.35, 0.85)
  const darkSteel = standard(C.darkSteel, 0.5, 0.7)
  const copper = standard(C.copper, 0.32, 0.9)
  const insulation = standard(C.insulation, 0.7, 0.15)
  const base = standard(C.base, 0.7, 0.4)
  const grate = standard(C.grate, 0.6, 0.6)
  const green = standard(C.green, 0.75, 0.2)
  const screen = new THREE.MeshStandardMaterial({
    color: 0x0b1f2c,
    emissive: new THREE.Color(C.screen),
    emissiveIntensity: 1.1,
    roughness: 0.3,
  })

  group.add(box(34, 0.24, 22, base, 0, -0.12, 0))
  for (let index = 0; index < 6; index += 1) {
    group.add(box(0.08, 0.02, 21, grate, -16 + index * 6.4, 0.02, 0))
  }

  const fans: THREE.Group[] = []

  // 两台 V 型风冷热泵机组
  const units = [-8, 2]
  for (const [unitIndex, ux] of units.entries()) {
    group.add(box(9.2, 0.32, 4.2, darkSteel, ux, 0.16, 0))
    // V 型翅片盘管：两片换热器在中部合拢
    for (const side of [-1, 1]) {
      const coilGroup = new THREE.Group()
      coilGroup.position.set(ux, 1.65, side * 0.95)
      coilGroup.rotation.x = side * 0.95
      coilGroup.add(box(8.6, 2.9, 0.16, copper, 0, 0, 0))
      for (let index = 0; index < 10; index += 1) {
        coilGroup.add(box(8.5, 0.05, 0.06, steel, 0, -1.3 + index * 0.29, 0.11))
      }
      group.add(coilGroup)
    }

    // 顶部风机承板与导流圈
    group.add(box(8.9, 0.16, 4.2, shell, ux, 2.86, 0))
    for (const fx of [-2.2, 2.2]) {
      const shroud = cylinder(1.2, 1.2, 0.42, darkSteel, ux + fx, 3.1, 0, 30)
      group.add(shroud)
    }
    // 顶部风机
    for (const fx of [-2.2, 2.2]) {
      const fan = new THREE.Group()
      fan.position.set(ux + fx, 3.36, 0)
      const guard = new THREE.Mesh(new THREE.TorusGeometry(1.05, 0.06, 10, 32), steel)
      guard.rotation.x = Math.PI / 2
      fan.add(guard)
      for (let index = 0; index < 5; index += 1) {
        const spoke = box(2.0, 0.04, 0.06, steel, 0, -0.02, 0)
        spoke.rotation.y = (index / 5) * Math.PI
        fan.add(spoke)
      }
      const hub = cylinder(0.24, 0.24, 0.3, darkSteel, 0, 0.02, 0, 16)
      fan.add(hub)
      const blades: THREE.Mesh[] = []
      for (let index = 0; index < 4; index += 1) {
        const blade = box(0.92, 0.05, 0.3, steel, 0.5, 0, 0)
        blade.rotation.y = (index / 4) * Math.PI * 2
        blade.rotation.x = 0.35
        fan.add(blade)
        blades.push(blade)
      }
      fan.userData.blades = blades
      fan.userData.speed = 1.8 + unitIndex * 0.4
      group.add(fan)
      fans.push(fan)
    }
    // 压缩机与电控箱
    group.add(box(2.2, 1.1, 1.6, darkSteel, ux - 2.6, 0.85, 0))
    group.add(box(1.5, 1.7, 0.55, shell, ux + 3.4, 1.1, 1.5))
    group.add(box(0.62, 0.34, 0.05, screen, ux + 3.4, 1.4, 1.8))
    // 底座支腿
    for (const lx of [-4, 4]) {
      group.add(box(0.3, 0.3, 4.2, darkSteel, ux + lx, 0.5, 0))
    }
  }

  // 远端水力模块：缓冲水箱、水泵、膨胀罐
  group.add(cylinder(1.35, 1.35, 4.2, insulation, 11, 2.1, 0, 30))
  group.add(cylinder(1.45, 1.45, 0.16, steel, 11, 4.2, 0, 30))
  for (const pz of [-1.5, 1.5]) {
    group.add(box(0.28, 1.2, 0.28, steel, 11 + pz * 0.6, 0.6, pz))
  }
  for (const px of [7, 9]) {
    group.add(box(2.6, 0.22, 1.8, darkSteel, px, 0.11, 6.2))
    group.add(cylinder(0.5, 0.5, 1.1, shell, px, 0.8, 6.2, 22))
    group.add(cylinder(0.38, 0.38, 1.2, darkSteel, px, 1.95, 6.2, 20))
    group.add(pipeZ(0.2, 2.6, insulation, px, 1.2, 7.6))
  }
  const vessel = new THREE.Mesh(new THREE.SphereGeometry(0.9, 24, 18), green)
  vessel.position.set(14, 1.4, 6.4)
  vessel.castShadow = true
  group.add(vessel)
  // 冷媒/水管路
  group.add(pipeZ(0.24, 10, insulation, 3, 1.4, 2.2))
  group.add(pipeX(0.24, 10, insulation, 8, 1.4, 6.2))
  group.add(pipeX(0.24, 6, insulation, 3.4, 1.4, -2.6))

  return {
    group,
    center: new THREE.Vector3(1.5, 2.0, 1.5),
    radius: 17,
    update: (elapsed) => {
      for (const fan of fans) {
        const speed = Number(fan.userData.speed ?? 1.8)
        fan.rotation.y = elapsed * speed
      }
    },
  }
}

export function buildEquipment(kind: EquipmentKind): EquipmentScene {
  if (kind === 'ahu') {
    return buildAhu()
  }
  if (kind === 'heatpump') {
    return buildHeatPump()
  }
  return buildChillerPlant()
}
