<template>
  <div class="b3d">
    <div class="b3d-stage">
      <div
        class="b3d-building"
        :class="{ rotating: autoRotate }"
        :style="{ '--b3d-scale': buildingScale, '--b3d-gap': `${LEVEL_GAP}px` }"
      >
        <span class="b3d-shadow"></span>
        <div
          v-for="(floor, index) in floors"
          :key="floor.id"
          class="b3d-floor"
          :class="{ active: floor.id === modelValue }"
          :style="{ transform: `translateZ(${index * LEVEL_GAP}px)` }"
          :title="`${floor.name}（${floor.deviceCount} 个节点）`"
          @click="select(floor.id)"
        >
          <span class="b3d-face b3d-face--top"></span>
          <span class="b3d-face b3d-face--south"></span>
          <span class="b3d-face b3d-face--north"></span>
          <span class="b3d-face b3d-face--east"></span>
          <span class="b3d-face b3d-face--west"></span>
        </div>
        <span
          class="b3d-roof"
          :style="{ transform: `translateZ(${floors.length * LEVEL_GAP + 4}px)` }"
        ></span>
      </div>
    </div>

    <ul v-if="floors.length > 0" class="b3d-legend">
      <li
        v-for="(floor, index) in legend"
        :key="floor.id"
        :class="{ active: floor.id === modelValue }"
        @click="select(floor.id)"
      >
        <span class="b3d-index">{{ index + 1 }}</span>
        <span class="b3d-name">{{ floor.name }}</span>
        <span class="b3d-count">{{ floor.deviceCount }}</span>
      </li>
    </ul>
    <p v-else class="b3d-empty">
      尚未配置楼层：到「资产与点位 → 空间树」新增建筑与楼层节点后即可生成 3D 楼栋
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

interface BuildingFloor {
  id: string
  name: string
  deviceCount: number
}

/** 单层楼高（px），与 CSS 变量 --b3d-gap 保持一致。 */
const LEVEL_GAP = 26

const props = defineProps<{
  floors: BuildingFloor[]
  modelValue: string | null
  autoRotate?: boolean
}>()

const emit = defineEmits<{ (event: 'update:modelValue', id: string): void }>()

/** 图例按“高楼层在上”展示，与 3D 视觉一致。 */
const legend = computed(() => [...props.floors].reverse())

/** 楼层多时整体缩小，避免超出卡片高度。 */
const buildingScale = computed(() => {
  const count = Math.max(1, props.floors.length)
  return String(Number(Math.min(1, Math.max(0.4, 5 / count)).toFixed(2)))
})

function select(id: string): void {
  emit('update:modelValue', id)
}
</script>

<style scoped>
.b3d {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 260px;
}

.b3d-stage {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 200px;
  perspective: 1500px;
  overflow: hidden;
}

.b3d-building {
  position: relative;
  width: 210px;
  height: 132px;
  transform-style: preserve-3d;
  transform: rotateX(58deg) rotateZ(-38deg) scale(var(--b3d-scale));
  transition: transform 0.6s ease;
}

.b3d-building.rotating {
  animation: b3d-spin 20s linear infinite;
}

@keyframes b3d-spin {
  from {
    transform: rotateX(58deg) rotateZ(-38deg) scale(var(--b3d-scale));
  }

  to {
    transform: rotateX(58deg) rotateZ(322deg) scale(var(--b3d-scale));
  }
}

.b3d-shadow {
  position: absolute;
  inset: -22px;
  border-radius: 10px;
  background: radial-gradient(ellipse at center, rgba(34, 211, 238, 0.24), transparent 68%);
  filter: blur(6px);
  transform: translateZ(-1px);
}

.b3d-floor {
  position: absolute;
  inset: 0;
  transform-style: preserve-3d;
  cursor: pointer;
}

.b3d-face {
  position: absolute;
  transition: background 0.2s, border-color 0.2s, box-shadow 0.2s;
}

/* 顶面：楼层平面 */
.b3d-face--top {
  inset: 0;
  transform: translateZ(var(--b3d-gap));
  border: 1px solid rgba(125, 211, 252, 0.6);
  background: linear-gradient(135deg, rgba(56, 189, 248, 0.42), rgba(15, 23, 42, 0.94));
  box-shadow: inset 0 0 22px rgba(56, 189, 248, 0.3);
}

/* 四面墙：把平铺的楼板挤出成体块 */
.b3d-face--south,
.b3d-face--north,
.b3d-face--east,
.b3d-face--west {
  background: linear-gradient(180deg, rgba(14, 165, 233, 0.34), rgba(2, 6, 23, 0.92));
  border: 1px solid rgba(56, 189, 248, 0.16);
}

.b3d-face--north {
  left: 0;
  top: 0;
  width: 100%;
  height: var(--b3d-gap);
  transform-origin: top center;
  transform: rotateX(90deg);
}

.b3d-face--south {
  left: 0;
  bottom: 0;
  width: 100%;
  height: var(--b3d-gap);
  transform-origin: bottom center;
  transform: rotateX(-90deg);
  background: linear-gradient(180deg, rgba(2, 6, 23, 0.95), rgba(14, 165, 233, 0.3));
}

.b3d-face--east {
  top: 0;
  right: 0;
  width: var(--b3d-gap);
  height: 100%;
  transform-origin: right center;
  transform: rotateY(90deg);
  background: linear-gradient(90deg, rgba(2, 6, 23, 0.95), rgba(14, 165, 233, 0.26));
}

.b3d-face--west {
  top: 0;
  left: 0;
  width: var(--b3d-gap);
  height: 100%;
  transform-origin: left center;
  transform: rotateY(-90deg);
}

.b3d-floor:hover .b3d-face--top {
  border-color: rgba(226, 232, 240, 0.9);
  box-shadow: inset 0 0 30px rgba(56, 189, 248, 0.5);
}

.b3d-floor.active .b3d-face--top {
  border-color: rgba(253, 224, 71, 0.95);
  background: linear-gradient(135deg, rgba(251, 191, 36, 0.62), rgba(30, 41, 59, 0.96));
  box-shadow:
    0 0 18px rgba(251, 191, 36, 0.35),
    inset 0 0 30px rgba(251, 191, 36, 0.42);
}

.b3d-floor.active .b3d-face--south,
.b3d-floor.active .b3d-face--east,
.b3d-floor.active .b3d-face--north,
.b3d-floor.active .b3d-face--west {
  border-color: rgba(253, 224, 71, 0.5);
  background: linear-gradient(180deg, rgba(251, 191, 36, 0.32), rgba(30, 41, 59, 0.92));
}

.b3d-roof {
  position: absolute;
  inset: 4px;
  border: 1px solid rgba(148, 163, 184, 0.45);
  background: linear-gradient(135deg, rgba(148, 163, 184, 0.22), rgba(15, 23, 42, 0.72));
  pointer-events: none;
}

.b3d-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 76px;
  overflow: auto;
}

.b3d-legend li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-radius: 6px;
  border: 1px solid rgba(148, 163, 184, 0.22);
  background: rgba(15, 23, 42, 0.5);
  color: #cbd5e1;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.2s, background 0.2s;
}

.b3d-legend li:hover {
  border-color: rgba(56, 189, 248, 0.6);
}

.b3d-legend li.active {
  border-color: rgba(253, 224, 71, 0.9);
  background: rgba(251, 191, 36, 0.14);
  color: #fde68a;
}

.b3d-index {
  width: 16px;
  height: 16px;
  border-radius: 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(56, 189, 248, 0.18);
  font-size: 11px;
}

.b3d-name {
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.b3d-count {
  font-variant-numeric: tabular-nums;
  color: #7dd3fc;
}

.b3d-empty {
  margin: 0;
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  font-size: 12px;
  text-align: center;
  line-height: 1.7;
  padding: 0 16px;
}
</style>
