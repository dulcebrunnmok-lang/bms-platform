import type { GraphicRuntime } from '@/api/graphics'

/** 图元类型（contracts/schemas/graphic.content.schema.json）。 */
export type ElementType = 'SYMBOL' | 'TEXT' | 'RECT' | 'LINE' | 'IMAGE' | 'GROUP'

/** 绑定位置：决定实时值如何影响图元的显示。 */
export type BindingProperty =
  | 'value'
  | 'state'
  | 'color'
  | 'visible'
  | 'rotation'
  | 'level'
  | 'flow'

export const BINDING_PROPERTIES: BindingProperty[] = [
  'value',
  'state',
  'color',
  'visible',
  'rotation',
  'level',
  'flow',
]

/** 画面内容里的绑定：pointId 与 semanticKey 二选一。 */
export interface ContentBinding {
  pointId?: string
  semanticKey?: string
  property?: BindingProperty
}

/** 点击行为（画面内容 additionalProperties 允许扩展，T51 使用以下两种）。 */
export interface ElementAction {
  type: 'CONTROL' | 'NAVIGATE'
  /** type=CONTROL：可选，缺省时取图元第一个绑定的点位。 */
  pointId?: string
  /** type=NAVIGATE：目标画面。 */
  graphicId?: string
  equipId?: string
}

export interface GraphicElement {
  id: string
  type: ElementType
  symbolCode?: string
  x?: number
  y?: number
  width?: number
  height?: number
  rotation?: number
  text?: string
  style?: Record<string, unknown>
  imageFileId?: string
  bindings?: ContentBinding[]
  action?: ElementAction
  [key: string]: unknown
}

export interface GraphicContent {
  width: number
  height: number
  background?: { color?: string } & Record<string, unknown>
  elements: GraphicElement[]
}

/** 运行态绑定解析结果（服务端把模板画面的 semanticKey 解析成具体点位）。 */
export type ResolvedBinding = GraphicRuntime['bindings'][number]

export type { GraphicRuntime }
