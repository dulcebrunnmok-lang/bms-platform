<template>
  <section class="graphic-editor">
    <header class="editor-head">
      <RouterLink class="back" :to="{ name: 'graphics' }">← 返回</RouterLink>
      <h2 class="page-title">{{ meta.name === '' ? '未命名画面' : meta.name }}</h2>
      <span v-if="publishedVersion > 0" class="badge">已发布 v{{ publishedVersion }}</span>
      <span v-if="dirty" class="dirty">未保存</span>
      <span class="canvas-size">{{ content.width }} × {{ content.height }}</span>
      <span class="spacer" />

      <button type="button" class="icon-button" title="撤销 (Ctrl+Z)" :disabled="!canUndo" @click="editor.undo()">
        <ToolIcon name="undo" />
      </button>
      <button type="button" class="icon-button" title="重做 (Ctrl+Shift+Z)" :disabled="!canRedo" @click="editor.redo()">
        <ToolIcon name="redo" />
      </button>
      <span class="divider" />
      <button type="button" class="tool-button" :disabled="saving || loading" @click="save()">
        <ToolIcon name="save" />
        {{ saving ? '保存中…' : '保存草稿' }}
      </button>
      <button type="button" class="tool-button" :disabled="!hasContent" @click="previewVisible = true">
        <ToolIcon name="preview" />
        预览
      </button>
      <button
        type="button"
        class="tool-button primary"
        :disabled="publishing || loading || !hasContent"
        @click="publish()"
      >
        <ToolIcon name="publish" />
        {{ publishing ? '发布中…' : '发布' }}
      </button>
    </header>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <p v-if="loading" class="placeholder">画面加载中…</p>

    <div v-else class="editor-shell">
      <aside class="side-panel left">
        <ElementPalette
          :symbols="symbols"
          :prepared="prepared"
          @add-symbol="addSymbolAtCenter"
          @add-shape="addShapeAtCenter"
        />
      </aside>

      <div class="canvas-column">
        <div class="editor-toolbar">
          <div class="tool-group">
            <span class="group-label">对齐</span>
            <button
              v-for="item in ALIGN_BUTTONS"
              :key="item.mode"
              type="button"
              class="icon-button"
              :title="item.label"
              :aria-label="item.label"
              :disabled="selectedIds.length < 2"
              @click="editor.align(item.mode)"
            >
              <ToolIcon :name="item.icon" />
            </button>
          </div>
          <span class="divider" />
          <div class="tool-group">
            <button
              type="button"
              class="icon-button"
              title="分组 (Ctrl+G)"
              :disabled="selectedIds.length < 2"
              @click="editor.group()"
            >
              <ToolIcon name="group" />
            </button>
            <button
              type="button"
              class="icon-button"
              title="取消分组 (Ctrl+Shift+G)"
              :disabled="selectedIds.length === 0"
              @click="editor.ungroup()"
            >
              <ToolIcon name="ungroup" />
            </button>
          </div>
          <span class="divider" />
          <div class="tool-group">
            <button type="button" class="icon-button" title="置于顶层" :disabled="selectedIds.length === 0" @click="editor.reorder('front')">
              <ToolIcon name="front" />
            </button>
            <button type="button" class="icon-button" title="上移一层" :disabled="selectedIds.length === 0" @click="editor.reorder('forward')">
              <ToolIcon name="forward" />
            </button>
            <button type="button" class="icon-button" title="下移一层" :disabled="selectedIds.length === 0" @click="editor.reorder('backward')">
              <ToolIcon name="backward" />
            </button>
            <button type="button" class="icon-button" title="置于底层" :disabled="selectedIds.length === 0" @click="editor.reorder('back')">
              <ToolIcon name="back" />
            </button>
          </div>
          <span class="divider" />
          <div class="tool-group">
            <button type="button" class="icon-button" title="复制 (Ctrl+D)" :disabled="selectedIds.length === 0" @click="editor.duplicateSelected()">
              <ToolIcon name="copy" />
            </button>
            <button type="button" class="icon-button danger" title="删除 (Delete)" :disabled="selectedIds.length === 0" @click="editor.removeSelected()">
              <ToolIcon name="trash" />
            </button>
          </div>
          <span class="spacer" />
          <span class="hint">已选 {{ selectedIds.length }} / 共 {{ content.elements.length }}</span>
        </div>

        <div class="canvas-frame">
          <EditorCanvas
            v-model:grid="grid"
            :content="content"
            :symbols="prepared"
            :selected-ids="selectedIds"
            @element-down="editor.selectElement"
            @background-click="editor.clearSelection"
            @marquee="onMarquee"
            @gesture-start="editor.begin"
            @translate="editor.translate"
            @resize="editor.resize"
            @gesture-end="editor.commit"
            @drop="onDrop"
            @update-text="onUpdateText"
          />
        </div>
      </div>

      <aside class="side-panel right">
        <div class="side-tabs">
          <button type="button" :class="{ active: tab === 'props' }" @click="tab = 'props'">
            <ToolIcon name="props" :size="14" />
            属性
          </button>
          <button type="button" :class="{ active: tab === 'layers' }" @click="tab = 'layers'">
            <ToolIcon name="layers" :size="14" />
            图层
          </button>
        </div>
        <div class="side-body">
          <PropertyPanel
            v-if="tab === 'props'"
            :element="primary"
            :selection-count="selectedIds.length"
            :kind="meta.kind"
            :points="points"
            :graphics="graphics"
            :semantic-keys="semanticKeys"
            :meta="meta"
            :canvas="canvasSettings"
            @update-element="onUpdateElement"
            @update-style="onUpdateStyle"
            @set-binding="onSetBinding"
            @update-action="onUpdateAction"
            @update-meta="onUpdateMeta"
            @update-canvas="editor.setCanvas"
            @update-background="editor.setBackgroundColor"
            @reorder="editor.reorder"
            @duplicate="editor.duplicateSelected"
            @remove="editor.removeSelected"
          />
          <LayerPanel
            v-else
            :content="content"
            :selected-ids="selectedIds"
            :symbol-names="symbolNames"
            @select="editor.selectElement"
            @reorder="onLayerReorder"
            @remove="onLayerRemove"
          />
        </div>
      </aside>
    </div>

    <Teleport to="body">
      <div v-if="previewVisible" class="preview-mask" @click.self="previewVisible = false">
        <div class="preview-dialog">
          <header class="preview-head">
            <strong>画面预览</strong>
            <span class="hint">草稿内容，未解析实时值</span>
            <span class="spacer" />
            <RouterLink
              v-if="publishedVersion > 0"
              class="link"
              :to="{ name: 'graphic-runtime', params: { id: graphicId } }"
            >
              在运行态打开
            </RouterLink>
            <button type="button" class="tool-button" @click="previewVisible = false">关闭</button>
          </header>
          <div class="preview-canvas">
            <GraphicCanvas
              :content="content"
              :bound="previewBound"
              :states="previewStates"
              :symbols="prepared"
            />
          </div>
        </div>
      </div>
    </Teleport>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, RouterLink, useRoute } from 'vue-router'

import { assetApi, type Point } from '@/api/assets'
import { graphicApi, type Graphic, type GraphicKind, type GraphicUpsert } from '@/api/graphics'
import { ApiError } from '@/api/http'
import GraphicCanvas from '@/graphic-engine/GraphicCanvas.vue'
import { mergeSymbols } from '@/graphic-engine/builtinSymbols'
import { bindElements } from '@/graphic-engine/resolve'
import { elementStates } from '@/graphic-engine/state'
import { prepareSymbols } from '@/graphic-engine/symbols'
import type { PreparedSymbol } from '@/graphic-engine/symbols'
import type {
  BindingProperty,
  ContentBinding,
  ElementAction,
  ElementType,
  GraphicElement,
} from '@/graphic-engine/types'
import { useAuthStore } from '@/stores/auth'
import type { SymbolDefinition } from '@/api/graphics'

import EditorCanvas from '../editor/EditorCanvas.vue'
import ElementPalette from '../editor/ElementPalette.vue'
import LayerPanel from '../editor/LayerPanel.vue'
import PropertyPanel from '../editor/PropertyPanel.vue'
import ToolIcon from '../editor/ToolIcon.vue'
import { createElement, type AlignMode, type ReorderMode } from '../editor/editor'
import { useGraphicEditor } from '../editor/useGraphicEditor'

const ALIGN_BUTTONS: { mode: AlignMode; label: string; icon: string }[] = [
  { mode: 'left', label: '左对齐', icon: 'align-left' },
  { mode: 'centerX', label: '水平居中', icon: 'align-center-x' },
  { mode: 'right', label: '右对齐', icon: 'align-right' },
  { mode: 'top', label: '顶对齐', icon: 'align-top' },
  { mode: 'centerY', label: '垂直居中', icon: 'align-center-y' },
  { mode: 'bottom', label: '底对齐', icon: 'align-bottom' },
]

const ELEMENT_TYPES: ElementType[] = ['TEXT', 'RECT', 'LINE', 'IMAGE']

const route = useRoute()

const auth = useAuthStore()

const editor = useGraphicEditor()

const { content, selectedIds, primary, dirty, canUndo, canRedo } = editor

const graphicId = computed(() => String(route.params.id ?? ''))

const graphic = ref<Graphic | null>(null)

const meta = reactive({ name: '', kind: 'CUSTOM' as GraphicKind, equipType: '' })

const symbols = ref<SymbolDefinition[]>([])

const prepared = ref<Record<string, PreparedSymbol>>({})

const points = ref<Point[]>([])

const graphics = ref<Graphic[]>([])

const semanticKeys = ref<string[]>([])

const grid = ref(true)

const tab = ref<'props' | 'layers'>('props')

const loading = ref(false)

const saving = ref(false)

const publishing = ref(false)

const previewVisible = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const publishedVersion = computed(() => graphic.value?.publishedVersion ?? 0)

const hasContent = computed(() => content.value.elements.length > 0)

const symbolNames = computed(() => {
  const names: Record<string, string> = {}
  for (const item of symbols.value) {
    names[item.code] = item.name
  }
  return names
})

const canvasSettings = computed(() => ({
  width: content.value.width,
  height: content.value.height,
  background:
    typeof content.value.background?.color === 'string'
      ? content.value.background.color
      : '#ffffff',
}))

const previewBound = computed(() => bindElements(content.value, []))

const previewStates = computed(() => elementStates(previewBound.value, {}, false))

onMounted(() => {
  void init()
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('beforeunload', onBeforeUnload)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('beforeunload', onBeforeUnload)
})

onBeforeRouteLeave(() => {
  if (!dirty.value) {
    return true
  }
  return window.confirm('画面还有未保存的修改，确定离开吗？')
})

watch(
  () => auth.activeProjectId,
  () => {
    void init()
  },
)

watch([() => meta.kind, () => meta.equipType], () => {
  void loadPointsAndKeys()
})

async function init(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  notice.value = null
  previewVisible.value = false
  graphic.value = null
  if (graphicId.value === '') {
    errorMessage.value = '缺少画面 ID'
    loading.value = false
    return
  }
  try {
    const detail = await graphicApi.get(graphicId.value)
    graphic.value = detail
    meta.name = detail.name
    meta.kind = detail.kind
    meta.equipType = detail.equipType ?? ''
    editor.load(detail.draftContent as Record<string, unknown> | null)
    await Promise.all([loadSymbols(), loadGraphics()])
    await loadPointsAndKeys()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadSymbols(): Promise<void> {
  try {
    symbols.value = mergeSymbols(await graphicApi.symbols())
  } catch {
    symbols.value = mergeSymbols([])
  }
  prepared.value = prepareSymbols(symbols.value)
}

async function loadGraphics(): Promise<void> {
  try {
    const page = await graphicApi.list({ size: 200 })
    graphics.value = page.items
  } catch {
    graphics.value = []
  }
}

async function loadPointsAndKeys(): Promise<void> {
  const equipType = meta.kind === 'EQUIP_TEMPLATE' ? meta.equipType.trim() : ''
  try {
    const page = await assetApi.listPoints({
      equipType: equipType === '' ? undefined : equipType,
      size: 500,
    })
    points.value = page.items
  } catch {
    points.value = []
  }
  const keys = new Set<string>()
  if (meta.kind === 'EQUIP_TEMPLATE') {
    try {
      const templates = await assetApi.listEquipTemplates(equipType === '' ? undefined : equipType)
      for (const template of templates) {
        for (const spec of template.pointSpecs ?? []) {
          const key = spec['semanticKey']
          if (typeof key === 'string' && key !== '') {
            keys.add(key)
          }
        }
      }
    } catch {
      // 模板接口不可用时退回点位上的语义键
    }
  }
  for (const point of points.value) {
    if (point.semanticKey != null && point.semanticKey !== '') {
      keys.add(point.semanticKey)
    }
  }
  semanticKeys.value = [...keys]
}

function addShapeAtCenter(type: ElementType): void {
  const base = createElement(content.value, type)
  const width = typeof base.width === 'number' ? base.width : 80
  const height = typeof base.height === 'number' ? base.height : 40
  addShape(type, (content.value.width - width) / 2, (content.value.height - height) / 2)
}

function addShape(type: ElementType, x: number, y: number): void {
  editor.addShape(type, { x: Math.round(x), y: Math.round(y), ...defaultStyle(type) })
}

function addSymbolAtCenter(code: string): void {
  addSymbol(code, content.value.width / 2, content.value.height / 2)
}

function addSymbol(code: string, x: number, y: number): void {
  const symbol = prepared.value[code]
  const width = 100
  const height =
    symbol == null || symbol.width <= 0
      ? 100
      : Math.round((width * symbol.height) / symbol.width)
  editor.addSymbol(code, {
    x: Math.round(x - width / 2),
    y: Math.round(y - height / 2),
    width,
    height,
  })
}

function onDrop(kind: 'symbol' | 'shape', code: string, x: number, y: number): void {
  if (kind === 'symbol') {
    addSymbol(code, x, y)
    return
  }
  if ((ELEMENT_TYPES as string[]).includes(code)) {
    addShape(code as ElementType, x, y)
  }
}

function onMarquee(ids: string[], additive: boolean): void {
  if (!additive) {
    editor.select(ids)
    return
  }
  editor.select([...selectedIds.value, ...ids])
}

function onUpdateText(id: string, text: string): void {
  editor.update(id, { text })
}

function onLayerReorder(mode: ReorderMode, id: string): void {
  editor.select([id])
  editor.reorder(mode)
}

function onLayerRemove(id: string): void {
  editor.select([id])
  editor.removeSelected()
}

function onUpdateElement(patch: Partial<GraphicElement>): void {
  if (primary.value == null) {
    return
  }
  editor.update(primary.value.id, patch)
}

function onUpdateStyle(patch: Record<string, unknown>): void {
  if (primary.value == null) {
    return
  }
  editor.updateStyle(primary.value.id, patch)
}

function onSetBinding(property: BindingProperty, binding: ContentBinding | null): void {
  if (primary.value == null) {
    return
  }
  editor.setBinding(primary.value.id, property, binding)
}

function onUpdateAction(action: ElementAction | null): void {
  if (primary.value == null) {
    return
  }
  editor.setAction(primary.value.id, action)
}

function onUpdateMeta(patch: { name?: string; kind?: GraphicKind; equipType?: string }): void {
  if (patch.name !== undefined) {
    meta.name = patch.name
  }
  if (patch.kind !== undefined) {
    meta.kind = patch.kind
  }
  if (patch.equipType !== undefined) {
    meta.equipType = patch.equipType
  }
  editor.markDirty()
}

function buildPayload(): GraphicUpsert {
  return {
    name: meta.name.trim(),
    kind: meta.kind,
    equipType: meta.kind === 'EQUIP_TEMPLATE' ? meta.equipType.trim() : null,
    draftContent: content.value as unknown as Record<string, unknown>,
    version: graphic.value?.version,
  }
}

function validate(): boolean {
  if (meta.name.trim() === '') {
    errorMessage.value = '画面名称不能为空'
    return false
  }
  if (meta.kind === 'EQUIP_TEMPLATE' && meta.equipType.trim() === '') {
    errorMessage.value = '模板画面必须指定设备类型'
    return false
  }
  return true
}

async function save(silent = false): Promise<boolean> {
  if (saving.value || loading.value || !validate()) {
    return false
  }
  saving.value = true
  errorMessage.value = null
  try {
    const saved = await graphicApi.update(graphicId.value, buildPayload())
    graphic.value = saved
    editor.markSaved()
    if (!silent) {
      notice.value = '草稿已保存'
    }
    return true
  } catch (error) {
    errorMessage.value = toMessage(error)
    return false
  } finally {
    saving.value = false
  }
}

async function publish(): Promise<void> {
  if (publishing.value) {
    return
  }
  if (!(await save(true))) {
    return
  }
  publishing.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const published = await graphicApi.publish(graphicId.value)
    graphic.value = published
    notice.value = `已发布「${published.name}」v${published.publishedVersion}`
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    publishing.value = false
  }
}

function defaultStyle(type: ElementType): Partial<GraphicElement> {
  if (type === 'TEXT') {
    return { text: '文本', style: { textColor: '#0f172a', fontSize: 14 } }
  }
  if (type === 'LINE') {
    return { style: { stroke: '#475569', strokeWidth: 2 } }
  }
  if (type === 'RECT') {
    return { style: { fill: '#e2e8f0', stroke: '#475569', strokeWidth: 1.5, radius: 4 } }
  }
  return {}
}

function onKeydown(event: KeyboardEvent): void {
  const target = event.target as HTMLElement | null
  const tag = target?.tagName ?? ''
  const editing =
    tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target?.isContentEditable === true
  const control = event.ctrlKey || event.metaKey
  const key = event.key.toLowerCase()
  if (control && key === 's') {
    event.preventDefault()
    void save()
    return
  }
  if (editing) {
    return
  }
  if (control && key === 'z') {
    event.preventDefault()
    if (event.shiftKey) {
      editor.redo()
    } else {
      editor.undo()
    }
    return
  }
  if (control && key === 'y') {
    event.preventDefault()
    editor.redo()
    return
  }
  if (control && key === 'd') {
    event.preventDefault()
    editor.duplicateSelected()
    return
  }
  if (control && key === 'a') {
    event.preventDefault()
    editor.selectAll()
    return
  }
  if (control && key === 'g') {
    event.preventDefault()
    if (event.shiftKey) {
      editor.ungroup()
    } else {
      editor.group()
    }
    return
  }
  if (event.key === 'Delete' || event.key === 'Backspace') {
    event.preventDefault()
    editor.removeSelected()
    return
  }
  if (event.key === 'Escape') {
    previewVisible.value = false
    editor.clearSelection()
    return
  }
  if (event.key.startsWith('Arrow')) {
    if (selectedIds.value.length === 0) {
      return
    }
    event.preventDefault()
    const step = event.shiftKey ? 10 : 1
    if (event.key === 'ArrowLeft') {
      editor.nudge(-step, 0)
    } else if (event.key === 'ArrowRight') {
      editor.nudge(step, 0)
    } else if (event.key === 'ArrowUp') {
      editor.nudge(0, -step)
    } else if (event.key === 'ArrowDown') {
      editor.nudge(0, step)
    }
  }
}

function onBeforeUnload(event: BeforeUnloadEvent): void {
  if (!dirty.value) {
    return
  }
  event.preventDefault()
  event.returnValue = ''
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.graphic-editor {
  display: flex;
  flex-direction: column;
  gap: 10px;
  height: calc(100vh - 108px);
  min-height: 600px;
}

.editor-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.back {
  color: var(--bms-text-secondary);
  font-size: 13px;
  text-decoration: none;
}

.back:hover {
  color: #2563eb;
}

.badge {
  padding: 1px 6px;
  border-radius: 3px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
}

.dirty {
  padding: 1px 6px;
  border-radius: 3px;
  background: #fef3c7;
  color: #b45309;
  font-size: 12px;
}

.canvas-size {
  color: var(--bms-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.spacer {
  flex: 1;
}

.divider {
  width: 1px;
  height: 18px;
  background: var(--bms-border);
}

.icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid transparent;
  border-radius: 5px;
  background: none;
  color: var(--bms-text-secondary);
  cursor: pointer;
}

.icon-button:hover:not(:disabled) {
  border-color: var(--bms-border);
  background: var(--bms-bg);
  color: var(--bms-text);
}

.icon-button:disabled {
  color: #cbd5e1;
  cursor: not-allowed;
}

.icon-button.danger:hover:not(:disabled) {
  border-color: #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.tool-button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid var(--bms-border);
  border-radius: 5px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
}

.tool-button:hover:not(:disabled) {
  border-color: #93c5fd;
  color: #1d4ed8;
}

.tool-button:disabled {
  color: var(--bms-text-secondary);
  cursor: not-allowed;
}

.tool-button.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #ffffff;
}

.tool-button.primary:hover:not(:disabled) {
  background: #1d4ed8;
  color: #ffffff;
}

.tool-button.primary:disabled {
  border-color: #93c5fd;
  background: #93c5fd;
  color: #ffffff;
}

.page-error,
.page-notice {
  margin: 0;
  padding: 8px 12px;
  border-radius: 5px;
  font-size: 13px;
}

.page-error {
  border: 1px solid #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.page-notice {
  border: 1px solid #bbf7d0;
  background: #f0fdf4;
  color: #15803d;
}

.placeholder {
  margin: 0;
  padding: 40px 12px;
  border: 1px dashed var(--bms-border);
  border-radius: 8px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 13px;
  text-align: center;
}

.editor-shell {
  display: flex;
  flex: 1;
  min-height: 0;
  gap: 10px;
}

.side-panel {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
  background: var(--bms-bg);
  overflow: hidden;
}

.side-panel.left {
  width: 224px;
  flex: none;
  overflow: auto;
}

.side-panel.right {
  width: 320px;
  flex: none;
}

.side-tabs {
  display: flex;
  flex: none;
  border-bottom: 1px solid var(--bms-border);
  background: var(--bms-bg-muted);
}

.side-tabs button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  flex: 1;
  height: 34px;
  border: none;
  border-bottom: 2px solid transparent;
  background: none;
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.side-tabs button.active {
  border-bottom-color: #2563eb;
  background: var(--bms-bg);
  color: #1d4ed8;
  font-weight: 600;
}

.side-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.canvas-column {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.editor-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
  padding: 4px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
  background: var(--bms-bg);
}

.tool-group {
  display: flex;
  align-items: center;
  gap: 2px;
}

.group-label {
  margin-right: 4px;
  color: var(--bms-text-secondary);
  font-size: 12px;
}

.hint {
  color: var(--bms-text-secondary);
  font-size: 12px;
}

.canvas-frame {
  flex: 1;
  min-height: 0;
}

.preview-mask {
  position: fixed;
  inset: 0;
  z-index: 40;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(15, 23, 42, 0.45);
}

.preview-dialog {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: min(1200px, 92vw);
  height: min(760px, 86vh);
  padding: 12px;
  border-radius: 10px;
  background: var(--bms-bg);
}

.preview-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.preview-canvas {
  flex: 1;
  min-height: 0;
}

.link {
  color: #2563eb;
  font-size: 13px;
  text-decoration: none;
}
</style>
