<template>
  <svg
    class="tool-icon"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    aria-hidden="true"
    fill="none"
    stroke="currentColor"
    stroke-width="1.7"
    stroke-linecap="round"
    stroke-linejoin="round"
  >
    <path v-for="(path, index) in paths" :key="index" :d="path" />
  </svg>
</template>

<script setup lang="ts">
import { computed } from 'vue'

/** 编辑器用的线性图标集（不引入图标依赖，路径统一 24×24）。 */
const ICONS: Record<string, string[]> = {
  dot: ['M12 12h.01'],
  undo: ['M9 14 4 9l5-5', 'M4 9h9a6 6 0 0 1 0 12h-3'],
  redo: ['M15 14l5-5-5-5', 'M20 9h-9a6 6 0 0 0 0 12h3'],
  save: ['M5 4h11l3 3v13H5z', 'M8 4v6h8V4', 'M8 14h8v6H8z'],
  preview: [
    'M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6-10-6-10-6z',
    'M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z',
  ],
  publish: ['M12 16V4', 'M8 8l4-4 4 4', 'M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3'],
  copy: ['M9 9h10v11H9z', 'M5 15V4h10'],
  trash: ['M4 7h16', 'M9 7V4h6v3', 'M6 7l1 13h10l1-13'],
  front: ['M4 4h16', 'M12 20V9', 'M8 13l4-4 4 4'],
  back: ['M4 20h16', 'M12 4v11', 'M8 11l4 4 4-4'],
  forward: ['M12 20V7', 'M8 11l4-4 4 4'],
  backward: ['M12 4v13', 'M8 13l4 4 4-4'],
  group: ['M3 4h7v7H3z', 'M14 13h7v7h-7z', 'M10 9h4v4'],
  ungroup: ['M3 4h7v7H3z', 'M14 13h7v7h-7z'],
  'align-left': ['M4 4v16', 'M7 7h12', 'M7 13h7'],
  'align-center-x': ['M12 4v16', 'M5 7h14', 'M8 13h8'],
  'align-right': ['M20 4v16', 'M5 7h12', 'M10 13h7'],
  'align-top': ['M4 4h16', 'M7 7v12', 'M13 7v7'],
  'align-center-y': ['M4 12h16', 'M7 5v14', 'M13 8v8'],
  'align-bottom': ['M4 20h16', 'M7 5v12', 'M13 10v7'],
  fit: ['M4 9V4h5', 'M20 9V4h-5', 'M4 15v5h5', 'M20 15v5h-5'],
  grid: ['M4 4h16v16H4z', 'M4 9.5h16', 'M4 14.5h16', 'M9.5 4v16', 'M14.5 4v16'],
  plus: ['M12 5v14', 'M5 12h14'],
  minus: ['M5 12h14'],
  search: ['M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z', 'M16.5 16.5 21 21'],
  props: ['M5 7h14', 'M5 12h14', 'M5 17h14', 'M9 5v4', 'M15 10v4', 'M11 15v4'],
  layers: ['M12 3l9 5-9 5-9-5 9-5z', 'M3 13l9 5 9-5'],
  image: ['M4 5h16v14H4z', 'M4 16l5-5 4 4 3-3 4 4', 'M15.5 9h.01'],
  square: ['M4 5h16v14H4z'],
  line: ['M4 19 20 5'],
  text: ['M5 6h14', 'M12 6v13', 'M9 19h6'],
  close: ['M6 6l12 12', 'M18 6 6 18'],
  keyboard: ['M3 7h18v10H3z', 'M7.5 11h.01', 'M12 11h.01', 'M16.5 11h.01', 'M8 14.5h8'],
}

const props = withDefaults(defineProps<{ name: string; size?: number }>(), { size: 16 })

const paths = computed(() => ICONS[props.name] ?? ICONS['dot'] ?? [])
</script>

<style scoped>
.tool-icon {
  display: block;
  flex: none;
}
</style>
