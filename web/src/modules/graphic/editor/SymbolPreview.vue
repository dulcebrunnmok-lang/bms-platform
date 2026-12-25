<template>
  <svg class="symbol-preview" viewBox="0 0 100 100" aria-hidden="true">
    <g ref="host" />
  </svg>
</template>

<script setup lang="ts">
import { ref, watchEffect } from 'vue'

import type { PreparedSymbol } from '@/graphic-engine/symbols'

const props = defineProps<{ symbol: PreparedSymbol | null }>()

const host = ref<SVGGElement | null>(null)

/** 图元库内容由服务端维护，以 SVG 分组内联标记预览。 */
watchEffect(() => {
  if (host.value != null) {
    host.value.innerHTML = props.symbol?.markup ?? ''
  }
})
</script>

<style scoped>
.symbol-preview {
  width: 32px;
  height: 32px;
  flex: none;
  overflow: hidden;
}
</style>
