<template>
  <div class="action-editor">
    <div v-for="(row, index) in modelValue" :key="index" class="action-row">
      <select :value="row.pointId" @change="patch(index, 'pointId', targetValue($event))">
        <option value="">选择点位</option>
        <option v-for="point in points" :key="point.id" :value="point.id">
          {{ point.code }} · {{ point.name }}
        </option>
      </select>
      <input
        :value="row.value"
        class="value-input"
        type="text"
        placeholder="目标值（数值 / true / false）"
        @input="patch(index, 'value', targetValue($event))"
      />
      <button type="button" class="remove" @click="remove(index)">移除</button>
    </div>
    <button type="button" class="add" @click="add">添加动作</button>
  </div>
</template>

<script setup lang="ts">
import type { Point } from '@/api/assets'

import type { ActionDraft } from '../actions'

const props = defineProps<{ modelValue: ActionDraft[]; points: Point[] }>()

const emit = defineEmits<{ 'update:modelValue': [ActionDraft[]] }>()

function patch(index: number, key: keyof ActionDraft, value: string): void {
  emit(
    'update:modelValue',
    props.modelValue.map((row, rowIndex) => (rowIndex === index ? { ...row, [key]: value } : row)),
  )
}

function add(): void {
  emit('update:modelValue', [...props.modelValue, { pointId: '', value: '1' }])
}

function remove(index: number): void {
  emit(
    'update:modelValue',
    props.modelValue.filter((_, rowIndex) => rowIndex !== index),
  )
}

function targetValue(event: Event): string {
  return (event.target as HTMLInputElement | HTMLSelectElement).value
}
</script>

<style scoped>
.action-editor {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.action-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.action-row select {
  min-width: 200px;
  padding: 4px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.value-input {
  width: 160px;
  padding: 4px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.add,
.remove {
  height: 24px;
  padding: 0 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
}

.remove {
  border-color: #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.add {
  align-self: flex-start;
}
</style>
