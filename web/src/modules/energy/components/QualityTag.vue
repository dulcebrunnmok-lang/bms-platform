<template>
  <span class="quality-tag" :class="`tone-${meta.tone}`" :title="meta.hint">{{ meta.label }}</span>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import { qualityMeta } from '../quality'

const props = defineProps<{ quality: string | null | undefined }>()

const meta = computed(() => qualityMeta(props.quality))
</script>

<style scoped>
.quality-tag {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 10px;
  font-size: 11px;
  line-height: 16px;
  white-space: nowrap;
}

.tone-ok {
  background: #ecfdf5;
  color: #047857;
}

.tone-info {
  background: #eff6ff;
  color: #1d4ed8;
}

.tone-warn {
  background: #fffbeb;
  color: #b45309;
}

.tone-danger {
  background: #fef2f2;
  color: #b91c1c;
  font-weight: 600;
}
</style>
