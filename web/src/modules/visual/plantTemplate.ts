/**
 * 2.5D 机房模板配置。
 *
 * 机房内的冷机、冷冻水泵、冷却水泵、冷却塔数量与需要展示 / 控制的状态项都由本模板决定，
 * 配置落 localStorage，作为「模板化」的演示态；后续接入真实点位时，只需把状态项绑定到点表。
 */

export type PlantStatusKey =
  | 'chiller'
  | 'frozenPump'
  | 'coolingPump'
  | 'coolingFan'
  | 'pipeValve'
  | 'makeup'
  | 'tankLevel'
  | 'supplyTemp'

export interface PlantStatusItem {
  key: PlantStatusKey
  label: string
  unit: string
  enabled: boolean
}

export interface PlantConfig {
  chillerCount: number
  frozenPumpCount: number
  coolingPumpCount: number
  coolingTowerCount: number
  items: PlantStatusItem[]
}

/** 单类设备数量上下限，模型在该区间内自适应排布。 */
export const PLANT_COUNT_MIN = 1

export const PLANT_COUNT_MAX = 6

/** 可展示 / 可控状态项的标准定义，作为新增项与恢复默认的依据。 */
export const PLANT_STATUS_LIBRARY: PlantStatusItem[] = [
  { key: 'chiller', label: '冷机控制', unit: '台', enabled: true },
  { key: 'frozenPump', label: '冷冻水泵', unit: '台', enabled: true },
  { key: 'coolingPump', label: '冷却水泵', unit: '台', enabled: true },
  { key: 'coolingFan', label: '冷却风机', unit: '%', enabled: true },
  { key: 'pipeValve', label: '管道阀门', unit: '%', enabled: true },
  { key: 'makeup', label: '定压补水', unit: '', enabled: true },
  { key: 'tankLevel', label: '水箱液位', unit: '%', enabled: true },
  { key: 'supplyTemp', label: '供水温度', unit: '℃', enabled: true },
]

export const DEFAULT_PLANT_CONFIG: PlantConfig = {
  chillerCount: 3,
  frozenPumpCount: 4,
  coolingPumpCount: 2,
  coolingTowerCount: 2,
  items: PLANT_STATUS_LIBRARY.map((item) => ({ ...item })),
}

export const PLANT_STORAGE_KEY = 'bms.visual.plantTemplate.v1'

export function clampPlantCount(value: unknown): number {
  const numeric = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(numeric)) {
    return PLANT_COUNT_MIN
  }
  return Math.min(PLANT_COUNT_MAX, Math.max(PLANT_COUNT_MIN, Math.round(numeric)))
}

/** 深拷贝一份配置，避免模板与运行态互相污染。 */
export function clonePlantConfig(config: PlantConfig): PlantConfig {
  return {
    chillerCount: config.chillerCount,
    frozenPumpCount: config.frozenPumpCount,
    coolingPumpCount: config.coolingPumpCount,
    coolingTowerCount: config.coolingTowerCount,
    items: config.items.map((item) => ({ ...item })),
  }
}

/** 容错归一：数量钳制到 1~6，状态项按标准库补齐并保留自定义名称。 */
export function normalizePlantConfig(input: unknown): PlantConfig {
  const raw = (input ?? {}) as Partial<PlantConfig>
  const rawItems = Array.isArray(raw.items) ? raw.items : []
  const items = PLANT_STATUS_LIBRARY.map((base) => {
    const hit = rawItems.find((item) => item?.key === base.key)
    if (hit == null) {
      return { ...base }
    }
    return {
      key: base.key,
      label: typeof hit.label === 'string' && hit.label.trim() !== '' ? hit.label.trim().slice(0, 8) : base.label,
      unit: base.unit,
      enabled: hit.enabled !== false,
    }
  })
  return {
    chillerCount: clampPlantCount(raw.chillerCount ?? DEFAULT_PLANT_CONFIG.chillerCount),
    frozenPumpCount: clampPlantCount(raw.frozenPumpCount ?? DEFAULT_PLANT_CONFIG.frozenPumpCount),
    coolingPumpCount: clampPlantCount(raw.coolingPumpCount ?? DEFAULT_PLANT_CONFIG.coolingPumpCount),
    coolingTowerCount: clampPlantCount(raw.coolingTowerCount ?? DEFAULT_PLANT_CONFIG.coolingTowerCount),
    items,
  }
}

export function loadPlantConfig(): PlantConfig {
  if (typeof window === 'undefined') {
    return clonePlantConfig(DEFAULT_PLANT_CONFIG)
  }
  try {
    const text = window.localStorage.getItem(PLANT_STORAGE_KEY)
    if (text == null) {
      return clonePlantConfig(DEFAULT_PLANT_CONFIG)
    }
    return normalizePlantConfig(JSON.parse(text))
  } catch {
    return clonePlantConfig(DEFAULT_PLANT_CONFIG)
  }
}

export function savePlantConfig(config: PlantConfig): void {
  if (typeof window === 'undefined') {
    return
  }
  try {
    window.localStorage.setItem(PLANT_STORAGE_KEY, JSON.stringify(normalizePlantConfig(config)))
  } catch {
    // 隐私模式或存储配额不足时忽略，配置仅在本会话生效
  }
}
