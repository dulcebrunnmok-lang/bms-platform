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
          :title="`添加${shape.label}（也可拖到画布指定位置）`"
          draggable="true"
          @click="emit('add-shape', shape.type)"
          @dragstart="onDragStart($event, 'shape', shape.type)"
        >
          <ToolIcon class="shape-icon" :name="shape.icon" :size="16" />
          <span>{{ shape.label }}</span>
        </button>
      </div>
    </section>

    <section class="palette-section symbols">
      <h3 class="section-title">
        图元库
        <span class="total">{{ symbols.length }}</span>
      </h3>
      <label class="search-box">
        <ToolIcon name="search" :size="13" />
        <input v-model="keyword" type="text" placeholder="搜索图元名称 / 编码" />
      </label>

      <p v-if="groups.length === 0" class="empty">没有匹配「{{ keyword }}」的图元</p>

      <div v-for="group in groups" :key="group.category" class="symbol-group">
        <h4 class="group-title">
          {{ group.category }}
          <span class="group-count">{{ group.items.length }}</span>
        </h4>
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
            <span class="symbol-preview">
              <SymbolPreview :symbol="prepared[item.code] ?? null" />
            </span>
            <span class="symbol-name">{{ item.name }}</span>
          </button>
        </div>
      </div>
    </section>
  </aside>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'

import type { SymbolDefinition } from '@/api/graphics'
import type { PreparedSymbol } from '@/graphic-engine/symbols'
import type { ElementType } from '@/graphic-engine/types'

import SymbolPreview from './SymbolPreview.vue'
import ToolIcon from './ToolIcon.vue'

interface ShapeItem {
  type: ElementType
  label: string
  icon: string
}

const SHAPES: ShapeItem[] = [
  { type: 'TEXT', label: '文本', icon: 'text' },
  { type: 'RECT', label: '矩形', icon: 'square' },
  { type: 'LINE', label: '线条', icon: 'line' },
  { type: 'IMAGE', label: '图片', icon: 'image' },
]

const CATEGORY_ORDER = ['设备', '风机水泵', '阀门管路', '传感器', '仪表']

const props = defineProps<{
  symbols: SymbolDefinition[]
  prepared: Record<string, PreparedSymbol>
}>()

const emit = defineEmits<{
  (event: 'add-symbol', code: string): void
  (event: 'add-shape', type: ElementType): void
}>()

const keyword = ref('')

const matched = computed(() => {
  const match = keyword.value.trim().toLowerCase()
  if (match === '') {
    return props.symbols
  }
  return props.symbols.filter((item) =>
    `${item.name} ${item.code} ${item.category ?? ''}`.toLowerCase().includes(match),
  )
})

const groups = computed(() => {
  const byCategory = new Map<string, SymbolDefinition[]>()
  for (const item of matched.value) {
    const category = item.category == null || item.category === '' ? '其他' : item.category
    const list = byCategory.get(category) ?? []
    list.push(item)
    byCategory.set(category, list)
  }
  return [...byCategory.entries()]
    .sort((a, b) => categoryRank(a[0]) - categoryRank(b[0]) || a[0].localeCompare(b[0], 'zh-CN'))
    .map(([category, items]) => ({ category, items }))
})

function categoryRank(category: string): number {
  const index = CATEGORY_ORDER.indexOf(category)
  return index < 0 ? CATEGORY_ORDER.length : index
}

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
  gap: 16px;
  padding: 12px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--bms-text);
}

.total {
  padding: 0 6px;
  border-radius: 999px;
  background: var(--bms-bg-muted);
  color: var(--bms-text-secondary);
  font-size: 10px;
  font-weight: 500;
}

.shape-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}

.shape-item {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: grab;
}

.shape-item:hover,
.symbol-item:hover {
  border-color: #93c5fd;
  background: #eff6ff;
}

.shape-icon {
  color: var(--bms-primary);
}

.search-box {
  display: flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  margin-bottom: 8px;
  padding: 0 7px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
}

.search-box input {
  flex: 1;
  min-width: 0;
  border: none;
  background: none;
  color: var(--bms-text);
  font-size: 12px;
  outline: none;
}

.symbol-group + .symbol-group {
  margin-top: 10px;
}

.group-title {
  display: flex;
  align-items: center;
  gap: 5px;
  margin: 0 0 5px;
  font-size: 11px;
  font-weight: 500;
  color: var(--bms-text-secondary);
}

.group-count {
  color: #94a3b8;
}

.symbol-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}

.symbol-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 6px 4px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 11px;
  cursor: grab;
}

.symbol-preview {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 34px;
}

.symbol-name {
  width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: center;
}

.empty {
  margin: 0;
  padding: 10px 8px;
  border: 1px dashed var(--bms-border);
  border-radius: 6px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-align: center;
}
</style>
