<template>
  <div class="property-panel">
    <template v-if="element != null">
      <header class="element-head">
        <span class="type-badge">{{ typeLabel }}</span>
        <span class="element-id">{{ element.id }}</span>
      </header>

      <div class="quick-actions">
        <button type="button" title="复制 (Ctrl+D)" @click="emit('duplicate')">
          <ToolIcon name="copy" :size="15" />
        </button>
        <button type="button" title="上移一层" @click="emit('reorder', 'forward')">
          <ToolIcon name="forward" :size="15" />
        </button>
        <button type="button" title="下移一层" @click="emit('reorder', 'backward')">
          <ToolIcon name="backward" :size="15" />
        </button>
        <button type="button" title="置于顶层" @click="emit('reorder', 'front')">
          <ToolIcon name="front" :size="15" />
        </button>
        <button type="button" title="置于底层" @click="emit('reorder', 'back')">
          <ToolIcon name="back" :size="15" />
        </button>
        <span class="spacer" />
        <button type="button" class="danger" title="删除 (Delete)" @click="emit('remove')">
          <ToolIcon name="trash" :size="15" />
        </button>
      </div>

      <section class="panel-section">
        <h3 class="section-title">位置与尺寸</h3>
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
            <span>透明度</span>
            <input
              type="number"
              min="0"
              max="1"
              step="0.1"
              :value="styleNumber('opacity') ?? 1"
              @change="patchStyleNumber('opacity', $event)"
            />
          </label>
        </div>
      </section>

      <section class="panel-section">
        <h3 class="section-title">文本</h3>
        <label class="field block">
          <span>内容</span>
          <textarea
            rows="2"
            :value="textOf(element.text)"
            placeholder="支持换行"
            @change="patchText"
          />
        </label>
        <div class="field-grid">
          <label class="field">
            <span>字号</span>
            <input
              type="number"
              min="6"
              :value="styleNumber('fontSize') ?? 12"
              @change="patchStyleNumber('fontSize', $event)"
            />
          </label>
          <label class="field">
            <span>对齐</span>
            <select :value="styleText('textAnchor') ?? 'start'" @change="patchTextAnchor">
              <option value="start">左对齐</option>
              <option value="middle">居中</option>
              <option value="end">右对齐</option>
            </select>
          </label>
          <label class="field">
            <span>文字色</span>
            <input
              type="color"
              :value="styleText('textColor') ?? '#0f172a'"
              @change="patchStyleColor('textColor', $event)"
            />
          </label>
        </div>
      </section>

      <section class="panel-section">
        <h3 class="section-title">外观</h3>
        <div class="field-grid">
          <label class="field">
            <span>填充</span>
            <input
              type="color"
              :value="styleText('fill') ?? '#ffffff'"
              @change="patchStyleColor('fill', $event)"
            />
          </label>
          <label class="field">
            <span>描边</span>
            <input
              type="color"
              :value="styleText('stroke') ?? '#475569'"
              @change="patchStyleColor('stroke', $event)"
            />
          </label>
          <label class="field">
            <span>线宽</span>
            <input
              type="number"
              min="0"
              step="0.5"
              :value="styleNumber('strokeWidth') ?? 1.5"
              @change="patchStyleNumber('strokeWidth', $event)"
            />
          </label>
          <label class="field">
            <span>圆角</span>
            <input
              type="number"
              min="0"
              :value="styleNumber('radius') ?? 2"
              @change="patchStyleNumber('radius', $event)"
            />
          </label>
        </div>
        <label class="field">
          <span>线型</span>
          <select :value="styleText('dash') ?? ''" @change="patchDash">
            <option value="">实线</option>
            <option value="4 3">虚线</option>
            <option value="10 4">点划线</option>
            <option value="1 5">点线</option>
          </select>
        </label>
      </section>

      <section v-if="element.type === 'IMAGE'" class="panel-section">
        <h3 class="section-title">图片</h3>
        <p v-if="element.imageFileId != null" class="hint">已上传：{{ element.imageFileId }}</p>
        <label class="upload">
          <input type="file" accept="image/*" :disabled="uploading" @change="onFileChange" />
          <span>{{ uploading ? '上传中…' : '选择图片上传' }}</span>
        </label>
        <p v-if="uploadError != null" class="field-error">{{ uploadError }}</p>
      </section>

      <section class="panel-section">
        <h3 class="section-title">点位绑定</h3>
        <p class="hint">
          {{
            kind === 'EQUIP_TEMPLATE'
              ? '模板画面按语义键绑定，运行时解析为具体设备的点位。'
              : '自定义画面按点位绑定，运行态按点位实时值刷新图元。'
          }}
        </p>
        <input
          v-if="kind !== 'EQUIP_TEMPLATE'"
          v-model="keyword"
          type="text"
          class="search"
          placeholder="搜索点位编码 / 名称"
        />
        <div v-for="property in BINDING_PROPERTIES" :key="property" class="binding-row">
          <span class="binding-name">{{ PROPERTY_LABELS[property] }}</span>
          <template v-if="kind === 'EQUIP_TEMPLATE'">
            <input
              type="text"
              list="semantic-key-options"
              placeholder="未绑定"
              :value="bindingKey(property)"
              @change="onSemanticChange(property, $event)"
            />
          </template>
          <template v-else>
            <select
              :value="bindingPointId(property)"
              @change="onPointChange(property, $event)"
            >
              <option value="">未绑定</option>
              <option v-for="point in filteredPoints" :key="point.id" :value="point.id">
                {{ point.code }} · {{ point.name }}
              </option>
            </select>
          </template>
          <button
            v-if="isBound(property)"
            type="button"
            class="clear"
            title="清除绑定"
            @click="clearBinding(property)"
          >
            ×
          </button>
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
        <label v-if="actionType === 'CONTROL'" class="field">
          <span>控制点位</span>
          <select :value="action?.pointId ?? ''" @change="onActionPointChange">
            <option value="">使用第一个绑定点位</option>
            <option v-for="point in points" :key="point.id" :value="point.id">
              {{ point.code }} · {{ point.name }}
            </option>
          </select>
        </label>
        <label v-else-if="actionType === 'NAVIGATE'" class="field">
          <span>目标画面</span>
          <select :value="action?.graphicId ?? ''" @change="onActionGraphicChange">
            <option value="">选择画面</option>
            <option v-for="graphic in graphics" :key="graphic.id" :value="graphic.id">
              {{ graphic.name }}
            </option>
          </select>
        </label>
      </section>
    </template>

    <template v-else-if="selectionCount > 1">
      <header class="element-head">
        <span class="type-badge">多选</span>
        <span class="element-id">{{ selectionCount }} 个图元</span>
      </header>
      <div class="quick-actions">
        <button type="button" title="复制" @click="emit('duplicate')">
          <ToolIcon name="copy" :size="15" />
        </button>
        <button type="button" title="置于顶层" @click="emit('reorder', 'front')">
          <ToolIcon name="front" :size="15" />
        </button>
        <button type="button" title="置于底层" @click="emit('reorder', 'back')">
          <ToolIcon name="back" :size="15" />
        </button>
        <span class="spacer" />
        <button type="button" class="danger" title="删除" @click="emit('remove')">
          <ToolIcon name="trash" :size="15" />
        </button>
      </div>
      <p class="hint">
        已选中 {{ selectionCount }} 个图元，可用画布上方工具栏对齐、分组，或用方向键微调。
      </p>
    </template>

    <template v-else>
      <section class="panel-section">
        <h3 class="section-title">画面设置</h3>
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
      <section class="panel-section">
        <h3 class="section-title">快捷键</h3>
        <ul class="shortcuts">
          <li><kbd>Ctrl</kbd> + <kbd>S</kbd> 保存草稿</li>
          <li><kbd>Ctrl</kbd> + <kbd>Z</kbd> 撤销 / <kbd>Ctrl</kbd> + <kbd>Shift</kbd> + <kbd>Z</kbd> 重做</li>
          <li><kbd>Ctrl</kbd> + <kbd>D</kbd> 复制选中图元</li>
          <li><kbd>Ctrl</kbd> + <kbd>A</kbd> 全选，<kbd>Delete</kbd> 删除</li>
          <li>方向键微调 1px，按住 <kbd>Shift</kbd> 为 10px</li>
          <li>空格 + 拖拽或鼠标中键平移画布</li>
        </ul>
      </section>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import type { Point } from '@/api/assets'
import { graphicApi, type Graphic, type GraphicKind } from '@/api/graphics'
import { ApiError } from '@/api/http'
import { elementAction } from '@/graphic-engine/resolve'
import { BINDING_PROPERTIES } from '@/graphic-engine/types'
import type {
  BindingProperty,
  ContentBinding,
  ElementAction,
  GraphicElement,
} from '@/graphic-engine/types'

import { ELEMENT_TYPE_LABELS, bindingOf, type ReorderMode } from './editor'
import ToolIcon from './ToolIcon.vue'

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
  (event: 'reorder', mode: ReorderMode): void
  (event: 'duplicate'): void
  (event: 'remove'): void
}>()

const keyword = ref('')

const uploading = ref(false)

const uploadError = ref<string | null>(null)

const typeLabel = computed(() =>
  props.element == null ? '' : (ELEMENT_TYPE_LABELS[props.element.type] ?? props.element.type),
)

const action = computed<ElementAction | null>(() =>
  props.element == null ? null : elementAction(props.element),
)

const actionType = computed(() => action.value?.type ?? '')

const filteredPoints = computed(() => {
  const match = keyword.value.trim().toLowerCase()
  const base =
    match === ''
      ? props.points
      : props.points.filter((point) =>
          `${point.code} ${point.name} ${point.semanticKey ?? ''}`.toLowerCase().includes(match),
        )
  const list = base.slice(0, 80)
  if (props.element != null) {
    for (const property of BINDING_PROPERTIES) {
      const pointId = bindingPointId(property)
      if (pointId === '' || list.some((point) => point.id === pointId)) {
        continue
      }
      const bound = props.points.find((point) => point.id === pointId)
      if (bound != null) {
        list.unshift(bound)
      }
    }
  }
  return list
})

watch(
  () => props.element?.id,
  () => {
    uploadError.value = null
    uploading.value = false
  },
)

function numberOf(raw: unknown): number {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : 0
}

function textOf(raw: unknown): string {
  return typeof raw === 'string' ? raw : ''
}

function styleText(key: string): string | null {
  const raw = props.element?.style?.[key]
  return typeof raw === 'string' && raw !== '' ? raw : null
}

function styleNumber(key: string): number | null {
  const raw = props.element?.style?.[key]
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : null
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

function patchTextAnchor(event: Event): void {
  const value = selectValue(event)
  emit('update-style', { textAnchor: value === 'start' ? null : value })
}

function patchDash(event: Event): void {
  const value = selectValue(event)
  emit('update-style', { dash: value === '' ? null : value })
}

function isBound(property: BindingProperty): boolean {
  return bindingTarget(property) != null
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

function onPointChange(property: BindingProperty, event: Event): void {
  const pointId = selectValue(event)
  emit('set-binding', property, pointId === '' ? null : { pointId })
}

function onSemanticChange(property: BindingProperty, event: Event): void {
  const semanticKey = inputValue(event).trim()
  emit('set-binding', property, semanticKey === '' ? null : { semanticKey })
}

function clearBinding(property: BindingProperty): void {
  emit('set-binding', property, null)
}

function onActionTypeChange(event: Event): void {
  const type = selectValue(event)
  if (type === 'CONTROL') {
    emit('update-action', { type: 'CONTROL' })
    return
  }
  if (type === 'NAVIGATE') {
    const target = props.graphics[0]
    emit('update-action', target == null ? { type: 'NAVIGATE' } : { type: 'NAVIGATE', graphicId: target.id })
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

async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (file == null || props.element == null) {
    return
  }
  uploading.value = true
  uploadError.value = null
  try {
    const uploaded = await graphicApi.uploadFile(file)
    emit('update-element', { imageFileId: uploaded.fileId })
  } catch (error) {
    uploadError.value = error instanceof ApiError ? error.message : '图片上传失败'
  } finally {
    uploading.value = false
    input.value = ''
  }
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
  padding: 12px;
}

.element-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.type-badge {
  padding: 1px 7px;
  border-radius: 999px;
  background: #eff6ff;
  color: var(--bms-primary-hover);
  font-size: 11px;
  font-weight: 600;
}

.element-id {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11px;
  color: var(--bms-text-secondary);
}

.quick-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg-muted);
}

.quick-actions button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 24px;
  border: none;
  border-radius: 4px;
  background: none;
  color: var(--bms-text-secondary);
  cursor: pointer;
}

.quick-actions button:hover {
  background: #ffffff;
  color: var(--bms-text);
}

.quick-actions button.danger:hover {
  background: #fef2f2;
  color: #b91c1c;
}

.spacer {
  flex: 1;
}

.panel-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-title {
  margin: 0;
  padding-bottom: 4px;
  border-bottom: 1px solid var(--bms-border);
  font-size: 12px;
  font-weight: 600;
  color: var(--bms-text);
}

.field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field.block {
  align-items: flex-start;
}

.field > span {
  width: 48px;
  flex: none;
}

.field input,
.field select,
.field textarea,
.binding-row input,
.binding-row select,
.search {
  flex: 1;
  min-width: 0;
  height: 26px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  font-family: inherit;
}

.field textarea {
  height: auto;
  padding: 5px 6px;
  line-height: 1.4;
  resize: vertical;
}

.field input[type='color'] {
  height: 26px;
  padding: 1px 2px;
}

.field-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}

.field-grid .field > span {
  width: 40px;
}

.search {
  width: 100%;
  flex: none;
}

.binding-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.binding-name {
  width: 72px;
  flex: none;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.clear {
  width: 20px;
  height: 20px;
  flex: none;
  border: none;
  border-radius: 3px;
  background: none;
  color: var(--bms-text-secondary);
  cursor: pointer;
  font-size: 14px;
  line-height: 1;
}

.clear:hover {
  background: #fef2f2;
  color: #b91c1c;
}

.upload {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  padding: 0 10px;
  border: 1px dashed var(--bms-border);
  border-radius: 5px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.upload:hover {
  border-color: #93c5fd;
  color: var(--bms-primary-hover);
}

.upload input {
  display: none;
}

.hint {
  margin: 0;
  color: var(--bms-text-secondary);
  font-size: 11px;
  line-height: 1.6;
}

.field-error {
  margin: 0;
  color: #b91c1c;
  font-size: 11px;
}

.shortcuts {
  margin: 0;
  padding-left: 16px;
  color: var(--bms-text-secondary);
  font-size: 11px;
  line-height: 1.9;
}

kbd {
  padding: 0 3px;
  border: 1px solid var(--bms-border);
  border-bottom-width: 2px;
  border-radius: 3px;
  background: var(--bms-bg-muted);
  font-family: inherit;
  font-size: 10px;
}
</style>
