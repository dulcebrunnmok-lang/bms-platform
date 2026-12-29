import * as THREE from 'three'
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js'

import type { EquipmentKind } from './equipment'

/** 专业模型放置目录：把 GLB 放进去即可替换程序化模型。 */
const ASSET_BASE = '/models/equipment'

/** 统一把外部模型缩放到约 12 米体量并落到地面，避免单位差异（mm / cm）导致取景异常。 */
const TARGET_SIZE = 12

export interface LoadedAsset {
  scene: THREE.Group
  animations: THREE.AnimationClip[]
}

/**
 * 加载设备 GLB 资产。
 *
 * <p>约定文件名：{@code web/public/models/equipment/chiller.glb / ahu.glb / heatpump.glb}；
 * 文件不存在时返回 null，页面自动回退到内置程序化模型。
 */
export async function loadEquipmentAsset(kind: EquipmentKind): Promise<LoadedAsset | null> {
  const loader = new GLTFLoader()
  try {
    const gltf = await loader.loadAsync(`${ASSET_BASE}/${kind}.glb`)
    const model = gltf.scene

    const initialBox = new THREE.Box3().setFromObject(model)
    const initialSize = initialBox.getSize(new THREE.Vector3())
    const maxDimension = Math.max(initialSize.x, initialSize.y, initialSize.z)
    if (maxDimension > 0) {
      model.scale.setScalar(TARGET_SIZE / maxDimension)
    }

    const scaledBox = new THREE.Box3().setFromObject(model)
    const center = scaledBox.getCenter(new THREE.Vector3())
    model.position.x -= center.x
    model.position.z -= center.z
    model.position.y -= scaledBox.min.y

    model.traverse((child) => {
      const mesh = child as THREE.Mesh
      if (mesh.isMesh === true) {
        mesh.castShadow = true
        mesh.receiveShadow = true
      }
    })
    return { scene: model, animations: gltf.animations }
  } catch {
    return null
  }
}
