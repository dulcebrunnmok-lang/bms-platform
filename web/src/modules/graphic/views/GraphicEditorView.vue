<template>
  <section class="page editor-page">
    <header class="page-head">
      <div class="head-main">
        <RouterLink class="back" :to="{ name: 'graphics' }">← 返回组态画面</RouterLink>
        <div class="head-text">
          <h2 class="page-title">{{ meta.name === '' ? '未命名画面' : meta.name }}</h2>
          <div class="head-meta">
            <el-tag size="small" effect="plain">{{ kindLabel }}</el-tag>
            <el-tag v-if="publishedVersion > 0" size="small" type="success" effect="plain">
              已发布 v{{ publishedVersion }}
            </el-tag>
            <el-tag v-else size="small" type="info" effect="plain">未发布</el-tag>
            <el-tag v-if="dirty" size="small" type="warning" effect="plain">未保存</el-tag>
            <el-tag
              v-else-if="publishedVersion > 0 && draftChanged"
              size="small"
              type="primary"
              effect="plain"
            >
              草稿待发布
            </el-tag>
            <span class="hint">画布 {{ content.width }} × {{ content.height }}</span>
            <span v-if="meta.kind === 'EQUIP_TEMPLATE' && meta.equipType !== ''" class="hint">
              设备类型 {{ meta.equipType }}
            </span>
          </div>
        </div>
      </div>

      <div class="toolbar">
        <el-button :disabled="!canUndo" title="撤销 (Ctrl+Z)" @click="editor.undo()">
          <span class="btn-label"><ToolIcon name="undo" />撤销</span>
        </el-button>
        <el-button :disabled="!canRedo" title="重做 (Ctrl+Shift+Z)" @click="editor.redo()">
          <span class="btn-label"><ToolIcon name="redo" />重做</span>
        </el-button>
        <el-button :loading="saving" :disabled="loading" @click="save()">
          <span class="btn-label"><ToolIcon name="save" />保存草稿</span>
        </el-button>
        <el-button :disabled="!hasContent" @click="previewVisible = true">
          <span class="btn-label"><ToolIcon name="preview" />预览</span>
        </el-button>
        <el-button title="快捷键说明" @click="shortcutsVisible = true">
          <span class="btn-label"><ToolIcon name="keyboard" />快捷键</span>
        </el-button>
        <el-button
          type="primary"
          :loading="publishing"
          :disabled="loading || !hasContent"
          @click="publish()"
        >
          <span class="btn-label"><ToolIcon name="publish" />发布</span>
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert v-if="notice != null" :title="notice" type="success" :closable="false" show-icon />

    <el-skeleton v-if="loading" class="editor-loading" :rows="10" animated />

    <div v-else class="editor-shell">
      <aside class="panel palette-panel">
        <header class="panel-head">
          <h3 class="panel-title">组件库</h3>
          <span class="panel-hint">拖拽或点击添加</span>
        </header>
        <div class="palette-body">
          <ElementPalette
            :symbols="symbols"
            :prepared="prepared"
            @add-symbol="addSymbolAtCenter"
            @add-shape="addShapeAtCenter"
          />
        </div>
      </aside>

      <div class="canvas-column">
        <div class="panel canvas-toolbar">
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
            <button
              type="button"
              class="icon-button"
              title="置于顶层"
              :disabled="selectedIds.length === 0"
              @click="editor.reorder('front')"
            >
              <ToolIcon name="front" />
            </button>
            <button
              type="button"
              class="icon-button"
              title="上移一层"
              :disabled="selectedIds.length === 0"
              @click="editor.reorder('forward')"
            >
              <ToolIcon name="forward" />
            </button>
            <button
              type="button"
              class="icon-button"
              title="下移一层"
              :disabled="selectedIds.length === 0"
              @click="editor.reorder('backward')"
            >
              <ToolIcon name="backward" />
            </button>
            <button
              type="button"
              class="icon-button"
              title="置于底层"
              :disabled="selectedIds.length === 0"
              @click="editor.reorder('back')"
            >
              <ToolIcon name="back" />
            </button>
          </div>
          <span class="divider" />
          <div class="tool-group">
            <button
              type="button"
              class="icon-button"
              title="复制 (Ctrl+D)"
              :disabled="selectedIds.length === 0"
              @click="editor.duplicateSelected()"
            >
              <ToolIcon name="copy" />
            </button>
            <button
              type="button"
              class="icon-button danger"
              title="删除 (Delete)"
              :disabled="selectedIds.length === 0"
              @click="editor.removeSelected()"
            >
              <ToolIcon name="trash" />
            </button>
          </div>
          <span class="spacer" />
          <span class="hint">已选 {{ selectedIds.length }} / 共 {{ content.elements.length }}</span>
        </div>

        <div class="panel canvas-frame">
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

      <aside class="panel inspector-panel">
        <el-tabs v-model="tab" class="inspector-tabs" stretch>
          <el-tab-pane label="属性" name="props">
            <div class="side-body">
              <PropertyPanel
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
            </div>
          </el-tab-pane>
          <el-tab-pane label="图层" name="layers">
            <div class="side-body">
              <LayerPanel
                :content="content"
                :selected-ids="selectedIds"
                :symbol-names="symbolNames"
                @select="editor.selectElement"
                @reorder="onLayerReorder"
                @remove="onLayerRemove"
              />
            </div>
          </el-tab-pane>
        </el-tabs>
      </aside>
    </div>

    <el-dialog
      v-model="previewVisible"
      title="画面预览"
      width="1200px"
      top="5vh"
      append-to-body
      destroy-on-close
    >
      <div class="preview-meta">
        <span class="hint">草稿内容，未解析实时值</span>
        <RouterLink
          v-if="publishedVersion > 0"
          class="link"
          :to="{ name: 'graphic-runtime', params: { id: graphicId } }"
        >
          在运行态打开
        </RouterLink>
      </div>
      <div class="preview-canvas">
        <GraphicCanvas
          :content="content"
          :bound="previewBound"
          :states="previewStates"
          :symbols="prepared"
        />
      </div>
      <template #footer>
        <el-button @click="previewVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="shortcutsVisible" title="快捷键" width="440px">
      <p class="shortcut-hint">在画布上操作时生效；输入框内不拦截快捷键（保存除外）。</p>
      <ul class="shortcut-list">
        <li v-for="item in SHORTCUTS" :key="item.keys">
          <span class="shortcut-keys">{{ item.keys }}</span>
          <span class="shortcut-desc">{{ item.label }}</span>
        </li>
      </ul>
      <template #footer>
        <el-button type="primary" @click="shortcutsVisible = false">知道了</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, RouterLink, useRoute } from 'vue-router'
import { ElMessageBox } from 'element-plus'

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

const SHORTCUTS: { keys: string; label: string }[] = [
  { keys: 'Ctrl + S', label: '保存草稿' },
  { keys: 'Ctrl + Z / Ctrl + Shift + Z', label: '撤销 / 重做' },
  { keys: 'Ctrl + D', label: '复制选中图元' },
  { keys: 'Ctrl + A', label: '全选图元' },
  { keys: 'Ctrl + G / Ctrl + Shift + G', label: '分组 / 取消分组' },
  { keys: 'Delete', label: '删除选中图元' },
  { keys: '方向键 / Shift + 方向键', label: '微调 1px / 10px' },
  { keys: 'Esc', label: '取消选择并关闭预览' },
]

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

const tab = ref<string>('props')

const loading = ref(false)

const saving = ref(false)

const publishing = ref(false)

const previewVisible = ref(false)

const shortcutsVisible = ref(false)

/** 已保存但未发布的草稿：发布后运行态才会生效，页头需要明确提示。 */
const draftChanged = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const publishedVersion = computed(() => graphic.value?.publishedVersion ?? 0)

const kindLabel = computed(() => {
  if (meta.kind === 'EQUIP_TEMPLATE') {
    return '设备模板'
  }
  return meta.kind === 'FLOOR_PLAN' ? '楼层平面' : '自定义画面'
})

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

onBeforeRouteLeave(async () => {
  if (!dirty.value) {
    return true
  }
  try {
    await ElMessageBox.confirm('画面还有未保存的修改，离开后本次修改将丢失。', '离开编辑器', {
      type: 'warning',
      confirmButtonText: '放弃修改并离开',
      cancelButtonText: '继续编辑',
    })
    return true
  } catch {
    return false
  }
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
  shortcutsVisible.value = false
  draftChanged.value = false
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
    symbol == null || symbol.width <= 0 ? 100 : Math.round((width * symbol.height) / symbol.width)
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
    draftChanged.value = true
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
  try {
    await ElMessageBox.confirm(
      `发布后运行态立即使用当前草稿（v${publishedVersion.value + 1}），确认发布「${meta.name}」？`,
      '发布画面',
      { type: 'info', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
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
    draftChanged.value = false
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
.editor-page {
  height: calc(100vh - 168px);
  min-height: 560px;
}

.head-main {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.head-text {
  display: flex;
  align-items: baseline;
  gap: 12px;
  flex-wrap: wrap;
}

.head-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.back {
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-decoration: none;
}

.back:hover {
  color: var(--bms-primary);
}

.btn-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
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

.editor-loading {
  flex: 1;
  padding: 20px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius);
  background: var(--bms-bg);
}

.editor-shell {
  display: flex;
  flex: 1;
  min-height: 0;
  gap: 14px;
}

.palette-panel {
  display: flex;
  flex-direction: column;
  width: 236px;
  flex: none;
  overflow: hidden;
}

.palette-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.inspector-panel {
  display: flex;
  flex-direction: column;
  width: 340px;
  flex: none;
  overflow: hidden;
}

.inspector-panel :deep(.el-tabs) {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}

.inspector-panel :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 10px;
}

.inspector-panel :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.inspector-panel :deep(.el-tab-pane) {
  min-height: 100%;
}

.side-body {
  min-height: 100%;
}

.canvas-column {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.canvas-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
  padding: 6px 8px;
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
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.canvas-frame {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.preview-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.preview-canvas {
  height: min(68vh, 720px);
  overflow: hidden;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
}

.link {
  color: var(--bms-primary);
  font-size: 13px;
  text-decoration: none;
}

.shortcut-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.shortcut-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.shortcut-list li {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 13px;
}

.shortcut-keys {
  flex: 0 0 214px;
  padding: 2px 8px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11px;
}

.shortcut-desc {
  color: var(--bms-text-secondary);
}

@media (max-width: 1280px) {
  .palette-panel {
    width: 204px;
  }

  .inspector-panel {
    width: 300px;
  }
}

@media (max-width: 1024px) {
  .editor-page {
    height: auto;
  }

  .editor-shell {
    flex-direction: column;
  }

  .palette-panel,
  .inspector-panel {
    width: 100%;
  }

  .palette-panel {
    max-height: 240px;
  }

  .canvas-frame {
    height: 60vh;
  }
}
</style>
