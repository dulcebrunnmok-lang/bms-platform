<template>
  <div class="layer-panel">
    <header class="layer-head">
      <span>图层</span>
      <span class="count">{{ content.elements.length }}</span>
      <span class="spacer" />
      <span class="hint">自下而上堆叠</span>
    </header>

    <p v-if="content.elements.length === 0" class="empty">画面暂未添加图元</p>

    <ul v-else class="layer-list">
      <li
        v-for="row in rows"
        :key="row.element.id"
        class="layer-row"
        :class="{ selected: selectedSet.has(row.element.id) }"
        @click="onClick($event, row.element.id)"
      >
        <ToolIcon class="layer-icon" :name="row.icon" :size="14" />
        <span class="layer-name">{{ row.label }}</span>
        <span v-if="row.bound" class="bind-dot" title="已绑定点位" />
        <span class="layer-actions">
          <button type="button" title="上移一层" @click.stop="emit('reorder', 'forward', row.element.id)">
            <ToolIcon name="forward" :size="13" />
          </button>
          <button type="button" title="下移一层" @click.stop="emit('reorder', 'backward', row.element.id)">
            <ToolIcon name="backward" :size="13" />
          </button>
          <button type="button" class="danger" title="删除" @click.stop="emit('remove', row.element.id)">
            <ToolIcon name="trash" :size="13" />
          </button>
        </span>
      </li>
    </ul>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { ElementType, GraphicContent, GraphicElement } from '@/graphic-engine/types'

import { elementLabel, type ReorderMode } from './editor'
import ToolIcon from './ToolIcon.vue'

const props = defineProps<{
  content: GraphicContent
  selectedIds: string[]
  symbolNames: Record<string, string>
}>()

const emit = defineEmits<{
  (event: 'select', id: string, additive: boolean): void
  (event: 'reorder', mode: ReorderMode, id: string): void
  (event: 'remove', id: string): void
}>()

const TYPE_ICONS: Record<ElementType, string> = {
  SYMBOL: 'layers',
  TEXT: 'text',
  RECT: 'square',
  LINE: 'line',
  IMAGE: 'image',
  GROUP: 'group',
}

const selectedSet = computed(() => new Set(props.selectedIds))

/** 顶层图元排在最上面，和图元在画布上的遮挡关系一致。 */
const rows = computed(() =>
  [...props.content.elements].reverse().map((element: GraphicElement) => ({
    element,
    icon: TYPE_ICONS[element.type] ?? 'square',
    label: elementLabel(element, props.symbolNames),
    bound: (element.bindings ?? []).some((binding) => binding.pointId != null || binding.semanticKey != null),
  })),
)

function onClick(event: MouseEvent, id: string): void {
  emit('select', id, event.shiftKey)
}
</script>

<style scoped>
.layer-panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
}

.layer-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--bms-text);
}

.count {
  padding: 0 6px;
  border-radius: 999px;
  background: var(--bms-bg-muted);
  color: var(--bms-text-secondary);
  font-size: 11px;
  font-weight: 500;
}

.spacer {
  flex: 1;
}

.hint {
  color: var(--bms-text-secondary);
  font-size: 11px;
  font-weight: 400;
}

.empty {
  margin: 0;
  padding: 14px 8px;
  border: 1px dashed var(--bms-border);
  border-radius: 6px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-align: center;
}

.layer-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.layer-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 6px;
  border: 1px solid transparent;
  border-radius: 5px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.layer-row:hover {
  background: var(--bms-bg-muted);
}

.layer-row.selected {
  border-color: #bfdbfe;
  background: #eff6ff;
  color: var(--bms-primary-hover);
}

.layer-icon {
  flex: none;
  color: inherit;
}

.layer-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--bms-text);
}

.layer-row.selected .layer-name {
  color: var(--bms-primary-hover);
}

.bind-dot {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: 50%;
  background: #22c55e;
}

.layer-actions {
  display: none;
  align-items: center;
  gap: 1px;
}

.layer-row:hover .layer-actions {
  display: inline-flex;
}

.layer-actions button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 3px;
  background: none;
  color: var(--bms-text-secondary);
  cursor: pointer;
}

.layer-actions button:hover {
  background: #ffffff;
  color: var(--bms-text);
}

.layer-actions button.danger:hover {
  background: #fef2f2;
  color: #b91c1c;
}
</style>
