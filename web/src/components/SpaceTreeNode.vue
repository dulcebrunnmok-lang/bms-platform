<template>
  <li class="space-node">
    <button
      type="button"
      class="space-item"
      :class="{ selected: node.id === selectedId }"
      :style="{ paddingLeft: `${depth * 12 + 8}px` }"
      @click="$emit('select', node.id)"
    >
      <span class="space-name">{{ node.name }}</span>
      <span class="space-type">{{ node.type }}</span>
    </button>
    <ul v-if="node.children && node.children.length > 0" class="space-children">
      <SpaceTreeNode
        v-for="child in node.children"
        :key="child.id"
        :node="child"
        :selected-id="selectedId"
        :depth="depth + 1"
        @select="$emit('select', $event)"
      />
    </ul>
  </li>
</template>

<script setup lang="ts">
import type { SpaceNode } from '@/api/assets'

defineOptions({ name: 'SpaceTreeNode' })

defineProps<{
  node: SpaceNode
  selectedId: string | null
  depth: number
}>()

defineEmits<{ select: [id: string] }>()
</script>

<style scoped>
.space-node {
  list-style: none;
}

.space-children {
  margin: 0;
  padding: 0;
}

.space-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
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

.space-item:hover {
  background: var(--bms-bg-muted);
}

.space-item.selected {
  background: #eff6ff;
  color: #1d4ed8;
}

.space-type {
  font-size: 11px;
  color: var(--bms-text-secondary);
}
</style>
