<template>
  <aside class="palette">
    <section class="palette-section">
      <h3 class="section-title">基础图元</h3>
      <div class="shape-grid">
        <button
          v-for="shape in SHAPES"
          :key="shape.type"
          type="button"
          class="shape-item"
          :title="`添加${shape.label}`"
          draggable="true"
          @click="emit('add-shape', shape.type)"
          @dragstart="onDragStart($event, 'shape', shape.type)"
        >
          <span class="shape-icon">{{ shape.icon }}</span>
          <span>{{ shape.label }}</span>
        </button>
      </div>
    </section>

    <section class="palette-section">
      <h3 class="section-title">图元库</h3>
      <p v-if="symbols.length === 0" class="empty">图元库为空，可在后续任务中导入内置图元</p>
      <div v-for="group in groups" :key="group.category" class="symbol-group">
        <h4 class="group-title">{{ group.category }}</h4>
        <div class="symbol-grid">
          <button
            v-for="item in group.items"
            :key="item.code"
            type="button"
            class="symbol-item"
            :title="`添加${item.name}（${item.code}）`"
            draggable="true"
            @click="emit('add-symbol', item.code)"
            @dragstart="onDragStart($event, 'symbol', item.code)"
          >
            <SymbolPreview :symbol="prepared[item.code] ?? null" />
            <span class="symbol-name">{{ item.name }}</span>
          </button>
        </div>
      </div>
    </section>

    <p class="hint">点击或拖拽到画布添加图元；选中后可在右侧绑定点位。</p>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { SymbolDefinition } from '@/api/graphics'
import type { PreparedSymbol } from '@/graphic-engine/symbols'
import type { ElementType } from '@/graphic-engine/types'

import SymbolPreview from './SymbolPreview.vue'

interface ShapeItem {
  type: ElementType
  label: string
  icon: string
}

const SHAPES: ShapeItem[] = [
  { type: 'TEXT', label: '文本', icon: 'T' },
  { type: 'RECT', label: '矩形', icon: '▭' },
  { type: 'LINE', label: '线条', icon: '╱' },
  { type: 'IMAGE', label: '图片', icon: '▣' },
]

const props = defineProps<{
  symbols: SymbolDefinition[]
  prepared: Record<string, PreparedSymbol>
}>()

const emit = defineEmits<{
  (event: 'add-symbol', code: string): void
  (event: 'add-shape', type: ElementType): void
}>()

const groups = computed(() => {
  const byCategory = new Map<string, SymbolDefinition[]>()
  for (const item of props.symbols) {
    const category = item.category == null || item.category === '' ? '其他' : item.category
    const list = byCategory.get(category) ?? []
    list.push(item)
    byCategory.set(category, list)
  }
  return [...byCategory.entries()].map(([category, items]) => ({ category, items }))
})

function onDragStart(event: DragEvent, kind: 'shape' | 'symbol', code: string): void {
  const data = event.dataTransfer
  if (data == null) {
    return
  }
  data.effectAllowed = 'copy'
  data.setData(kind === 'symbol' ? 'application/x-graphic-symbol' : 'application/x-graphic-shape', code)
}
</script>

<style scoped>
.palette {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 220px;
  flex: none;
  padding: 10px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  overflow: auto;
}

.section-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.group-title {
  margin: 8px 0 4px;
  font-size: 12px;
  font-weight: 500;
  color: var(--bms-text-secondary);
}

.shape-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 6px;
}

.shape-item,
.symbol-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: grab;
  text-align: left;
}

.shape-item:hover,
.symbol-item:hover {
  border-color: #93c5fd;
  background: #eff6ff;
}

.shape-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 3px;
  background: var(--bms-bg-muted);
  font-size: 12px;
}

.symbol-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 6px;
}

.symbol-item {
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.symbol-name {
  max-width: 82px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.empty {
  margin: 0;
  padding: 8px;
  border: 1px dashed var(--bms-border);
  border-radius: 4px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.hint {
  margin: 0;
  color: var(--bms-text-secondary);
  font-size: 11px;
  line-height: 1.6;
}
</style>
