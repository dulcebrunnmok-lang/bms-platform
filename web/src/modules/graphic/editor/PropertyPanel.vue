<template>
  <aside class="property-panel">
    <template v-if="element != null">
      <section class="panel-section">
        <h3 class="section-title">图元属性</h3>
        <p class="element-id">{{ element.type }} · {{ element.id }}</p>
        <label class="field">
          <span>文本</span>
          <input type="text" :value="element.text ?? ''" @change="patchText" />
        </label>
        <div class="field-grid">
          <label class="field">
            <span>X</span>
            <input type="number" :value="numberOf(element.x)" @change="patchNumber('x', $event)" />
          </label>
          <label class="field">
            <span>Y</span>
            <input type="number" :value="numberOf(element.y)" @change="patchNumber('y', $event)" />
          </label>
          <label class="field">
            <span>宽</span>
            <input
              type="number"
              :value="numberOf(element.width)"
              @change="patchNumber('width', $event)"
            />
          </label>
          <label class="field">
            <span>高</span>
            <input
              type="number"
              :value="numberOf(element.height)"
              @change="patchNumber('height', $event)"
            />
          </label>
          <label class="field">
            <span>旋转</span>
            <input
              type="number"
              :value="numberOf(element.rotation)"
              @change="patchNumber('rotation', $event)"
            />
          </label>
          <label class="field">
            <span>字号</span>
            <input
              type="number"
              :value="styleText('fontSize')"
              @change="patchStyleNumber('fontSize', $event)"
            />
          </label>
        </div>
        <label class="field">
          <span>填充色</span>
          <input type="color" :value="styleText('fill') || '#ffffff'" @change="patchStyleColor('fill', $event)" />
        </label>
        <label class="field">
          <span>线条色</span>
          <input type="color" :value="styleText('stroke') || '#64748b'" @change="patchStyleColor('stroke', $event)" />
        </label>
        <label class="field">
          <span>文字色</span>
          <input
            type="color"
            :value="styleText('textColor') || '#0f172a'"
            @change="patchStyleColor('textColor', $event)"
          />
        </label>
        <label class="field">
          <span>线宽</span>
          <input
            type="number"
            step="0.5"
            :value="styleText('strokeWidth')"
            @change="patchStyleNumber('strokeWidth', $event)"
          />
        </label>
      </section>

      <section class="panel-section">
        <h3 class="section-title">点位绑定</h3>
        <p class="hint">
          {{
            kind === 'EQUIP_TEMPLATE'
              ? '模板画面按语义键绑定，运行时解析为该设备的实际点位。'
              : '自定义画面按点位绑定。'
          }}
        </p>
        <div v-for="property in BINDING_PROPERTIES" :key="property" class="binding-row">
          <div class="binding-head">
            <span class="binding-name">{{ PROPERTY_LABELS[property] }}</span>
            <select :value="modes[property] ?? ''" @change="onModeChange(property, $event)">
              <option value="">未绑定</option>
              <option v-if="kind !== 'EQUIP_TEMPLATE'" value="point">点位</option>
              <option v-if="kind === 'EQUIP_TEMPLATE'" value="semantic">语义键</option>
            </select>
          </div>

          <template v-if="(modes[property] ?? '') === 'point'">
            <input
              type="text"
              class="binding-search"
              placeholder="搜索点位编码 / 名称"
              :value="keyword[property] ?? ''"
              @input="keyword[property] = inputValue($event)"
            />
            <select :value="bindingPointId(property)" @change="onPointChange(property, $event)">
              <option value="">选择点位</option>
              <option v-for="point in filteredPoints(property)" :key="point.id" :value="point.id">
                {{ point.code }} · {{ point.name }}
              </option>
            </select>
          </template>

          <template v-else-if="(modes[property] ?? '') === 'semantic'">
            <input
              type="text"
              list="semantic-key-options"
              placeholder="如 supply-air-temp-sensor"
              :value="bindingKey(property)"
              @change="onSemanticChange(property, $event)"
            />
          </template>
        </div>
        <datalist id="semantic-key-options">
          <option v-for="key in semanticKeys" :key="key" :value="key" />
        </datalist>
      </section>

      <section class="panel-section">
        <h3 class="section-title">点击行为</h3>
        <label class="field">
          <span>类型</span>
          <select :value="actionType" @change="onActionTypeChange">
            <option value="">无</option>
            <option value="CONTROL">打开控制</option>
            <option value="NAVIGATE">跳转画面</option>
          </select>
        </label>
        <template v-if="actionType === 'CONTROL'">
          <label class="field">
            <span>控制点位</span>
            <select :value="action?.pointId ?? ''" @change="onActionPointChange">
              <option value="">使用第一个绑定点位</option>
              <option v-for="point in points" :key="point.id" :value="point.id">
                {{ point.code }} · {{ point.name }}
              </option>
            </select>
          </label>
        </template>
        <template v-else-if="actionType === 'NAVIGATE'">
          <label class="field">
            <span>目标画面</span>
            <select :value="action?.graphicId ?? ''" @change="onActionGraphicChange">
              <option value="">选择画面</option>
              <option v-for="graphic in graphics" :key="graphic.id" :value="graphic.id">
                {{ graphic.name }}
              </option>
            </select>
          </label>
        </template>
      </section>
    </template>

    <template v-else>
      <section class="panel-section">
        <h3 class="section-title">画面设置</h3>
        <p v-if="selectionCount > 1" class="hint">
          已选中 {{ selectionCount }} 个图元，可在工具栏对齐、分组或删除。
        </p>
        <label class="field">
          <span>名称</span>
          <input type="text" :value="meta.name" @change="onNameChange" />
        </label>
        <label class="field">
          <span>类型</span>
          <select :value="meta.kind" @change="onKindChange">
            <option value="CUSTOM">自定义画面</option>
            <option value="EQUIP_TEMPLATE">设备模板画面</option>
            <option value="FLOOR_PLAN">楼层平面图</option>
          </select>
        </label>
        <label v-if="meta.kind === 'EQUIP_TEMPLATE'" class="field">
          <span>设备类型</span>
          <input
            type="text"
            placeholder="如 ahu / doas / chiller"
            :value="meta.equipType"
            @change="onEquipTypeChange"
          />
        </label>
        <div class="field-grid">
          <label class="field">
            <span>画布宽</span>
            <input type="number" :value="canvas.width" @change="onCanvasNumber('width', $event)" />
          </label>
          <label class="field">
            <span>画布高</span>
            <input type="number" :value="canvas.height" @change="onCanvasNumber('height', $event)" />
          </label>
        </div>
        <label class="field">
          <span>背景色</span>
          <input type="color" :value="canvas.background" @change="onBackgroundChange" />
        </label>
      </section>
      <p class="hint">在画布中点击图元可编辑属性与绑定；Shift + 点击可多选。</p>
    </template>
  </aside>
</template>

<script setup lang="ts">
import { computed, reactive, watch } from 'vue'

import type { Graphic, GraphicKind } from '@/api/graphics'
import type { Point } from '@/api/assets'
import { elementAction } from '@/graphic-engine/resolve'
import { BINDING_PROPERTIES } from '@/graphic-engine/types'
import type {
  BindingProperty,
  ContentBinding,
  ElementAction,
  GraphicElement,
} from '@/graphic-engine/types'

import { bindingOf } from './editor'

const PROPERTY_LABELS: Record<BindingProperty, string> = {
  value: '显示值',
  state: '状态文本/颜色',
  color: '颜色',
  rotation: '旋转角',
  visible: '显隐',
  level: '液位',
  flow: '流向动画',
}

const props = defineProps<{
  element: GraphicElement | null
  selectionCount: number
  kind: GraphicKind
  points: Point[]
  graphics: Graphic[]
  semanticKeys: string[]
  meta: { name: string; kind: GraphicKind; equipType: string }
  canvas: { width: number; height: number; background: string }
}>()

const emit = defineEmits<{
  (event: 'update-element', patch: Partial<GraphicElement>): void
  (event: 'update-style', patch: Record<string, unknown>): void
  (event: 'set-binding', property: BindingProperty, binding: ContentBinding | null): void
  (event: 'update-action', action: ElementAction | null): void
  (event: 'update-meta', patch: { name?: string; kind?: GraphicKind; equipType?: string }): void
  (event: 'update-canvas', patch: { width?: number; height?: number }): void
  (event: 'update-background', color: string): void
}>()

const modes = reactive<Record<string, '' | 'point' | 'semantic'>>({})

const keyword = reactive<Record<string, string>>({})

watch(
  () => props.element,
  (element) => {
    for (const property of BINDING_PROPERTIES) {
      const binding = element == null ? null : bindingOf(element, property)
      modes[property] =
        binding == null ? '' : binding.semanticKey != null ? 'semantic' : 'point'
    }
  },
  { immediate: true },
)

const action = computed<ElementAction | null>(() =>
  props.element == null ? null : elementAction(props.element),
)

const actionType = computed(() => action.value?.type ?? '')

function numberOf(raw: unknown): number {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : 0
}

function styleText(key: string): string {
  const raw = props.element?.style?.[key]
  return typeof raw === 'string' ? raw : ''
}

function patchText(event: Event): void {
  emit('update-element', { text: inputValue(event) })
}

function patchNumber(key: 'x' | 'y' | 'width' | 'height' | 'rotation', event: Event): void {
  const value = Number(inputValue(event))
  emit('update-element', { [key]: Number.isFinite(value) ? value : 0 })
}

function patchStyleNumber(key: string, event: Event): void {
  const raw = inputValue(event)
  if (raw === '') {
    emit('update-style', { [key]: null })
    return
  }
  const value = Number(raw)
  emit('update-style', { [key]: Number.isFinite(value) ? value : null })
}

function patchStyleColor(key: string, event: Event): void {
  emit('update-style', { [key]: inputValue(event) })
}

function bindingPointId(property: BindingProperty): string {
  return bindingTarget(property)?.pointId ?? ''
}

function bindingKey(property: BindingProperty): string {
  return bindingTarget(property)?.semanticKey ?? ''
}

function bindingTarget(property: BindingProperty): ContentBinding | null {
  return props.element == null ? null : bindingOf(props.element, property)
}

function filteredPoints(property: BindingProperty): Point[] {
  const match = (keyword[property] ?? '').trim().toLowerCase()
  if (match === '') {
    return props.points.slice(0, 50)
  }
  return props.points
    .filter((point) =>
      `${point.code} ${point.name} ${point.semanticKey ?? ''}`.toLowerCase().includes(match),
    )
    .slice(0, 50)
}

function onModeChange(property: BindingProperty, event: Event): void {
  const mode = selectValue(event)
  if (mode !== 'point' && mode !== 'semantic') {
    modes[property] = ''
    emit('set-binding', property, null)
    return
  }
  modes[property] = mode
  if (mode === 'point') {
    const first = props.points[0]
    if (first != null) {
      emit('set-binding', property, { pointId: first.id, property })
    }
    return
  }
  const firstKey = props.semanticKeys[0]
  if (firstKey != null && firstKey !== '') {
    emit('set-binding', property, { semanticKey: firstKey, property })
  }
}

function onPointChange(property: BindingProperty, event: Event): void {
  const pointId = selectValue(event)
  emit('set-binding', property, pointId === '' ? null : { pointId, property })
}

function onSemanticChange(property: BindingProperty, event: Event): void {
  const semanticKey = inputValue(event).trim()
  emit('set-binding', property, semanticKey === '' ? null : { semanticKey, property })
}

function onActionTypeChange(event: Event): void {
  const type = selectValue(event)
  if (type === 'CONTROL') {
    emit('update-action', { type: 'CONTROL' })
    return
  }
  if (type === 'NAVIGATE') {
    const target = props.graphics[0]
    emit('update-action', { type: 'NAVIGATE', graphicId: target?.id })
    return
  }
  emit('update-action', null)
}

function onActionPointChange(event: Event): void {
  const current = action.value
  if (current == null) {
    return
  }
  const pointId = selectValue(event)
  emit('update-action', { ...current, pointId: pointId === '' ? undefined : pointId })
}

function onActionGraphicChange(event: Event): void {
  const current = action.value
  if (current == null) {
    return
  }
  const graphicId = selectValue(event)
  emit('update-action', { ...current, graphicId: graphicId === '' ? undefined : graphicId })
}

function onNameChange(event: Event): void {
  emit('update-meta', { name: inputValue(event) })
}

function onKindChange(event: Event): void {
  const kind = selectValue(event)
  if (kind === 'CUSTOM' || kind === 'EQUIP_TEMPLATE' || kind === 'FLOOR_PLAN') {
    emit('update-meta', { kind })
  }
}

function onEquipTypeChange(event: Event): void {
  emit('update-meta', { equipType: inputValue(event).trim() })
}

function onCanvasNumber(key: 'width' | 'height', event: Event): void {
  const value = Number(inputValue(event))
  if (Number.isFinite(value) && value > 0) {
    emit('update-canvas', { [key]: value })
  }
}

function onBackgroundChange(event: Event): void {
  emit('update-background', inputValue(event))
}

function inputValue(event: Event): string {
  return (event.target as HTMLInputElement).value
}

function selectValue(event: Event): string {
  return (event.target as HTMLSelectElement).value
}
</script>

<style scoped>
.property-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 300px;
  flex: none;
  padding: 10px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  overflow: auto;
}

.panel-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.element-id {
  margin: 0;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11px;
  color: var(--bms-text-secondary);
}

.field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field > span {
  width: 52px;
  flex: none;
}

.field input,
.field select,
.binding-row select,
.binding-row input {
  flex: 1;
  min-width: 0;
  height: 24px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.field input[type='color'] {
  padding: 0 2px;
  height: 24px;
}

.field-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 6px;
}

.field-grid .field > span {
  width: 36px;
}

.binding-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
}

.binding-head {
  display: flex;
  align-items: center;
  gap: 6px;
}

.binding-name {
  flex: 1;
  font-size: 12px;
}

.binding-head select {
  width: 96px;
  flex: none;
}

.binding-search {
  width: 100%;
}

.hint {
  margin: 0;
  color: var(--bms-text-secondary);
  font-size: 11px;
  line-height: 1.6;
}
</style>
