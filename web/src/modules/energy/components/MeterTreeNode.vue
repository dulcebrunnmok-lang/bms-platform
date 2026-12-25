<template>
  <li class="meter-node">
    <button
      type="button"
      class="meter-item"
      :class="{ selected: node.meter.id === selectedId }"
      :style="{ paddingLeft: `${depth * 12 + 8}px` }"
      @click="$emit('select', node.meter.id)"
    >
      <span class="meter-name">{{ node.meter.name }}</span>
      <span class="meter-code">{{ node.meter.code }} · {{ node.meter.energyType }}</span>
    </button>
    <ul v-if="node.children.length > 0" class="meter-children">
      <MeterTreeNode
        v-for="child in node.children"
        :key="child.meter.id"
        :node="child"
        :selected-id="selectedId"
        :depth="depth + 1"
        @select="$emit('select', $event)"
      />
    </ul>
  </li>
</template>

<script setup lang="ts">
import type { EnergyMeterNode } from '@/api/energy'

defineOptions({ name: 'MeterTreeNode' })

defineProps<{
  node: EnergyMeterNode
  selectedId: string | null
  depth: number
}>()

defineEmits<{ select: [id: string] }>()
</script>

<style scoped>
.meter-node {
  list-style: none;
}

.meter-children {
  margin: 0;
  padding: 0;
}

.meter-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 5px 8px;
  border: none;
  border-radius: 4px;
  background: none;
  color: var(--bms-text);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.meter-item:hover {
  background: var(--bms-bg-muted);
}

.meter-item.selected {
  background: #eff6ff;
  color: #1d4ed8;
}

.meter-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meter-code {
  font-size: 11px;
  color: var(--bms-text-secondary);
  white-space: nowrap;
}
</style>
