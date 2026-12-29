<template>
  <div class="iso" :class="mode">
    <div ref="stageEl" class="iso-stage" @wheel.prevent="onWheel">
      <div class="iso-scene" :style="sceneStyle">
        <div class="iso-ground"></div>
        <div class="iso-content">
          <slot />
        </div>
        <span class="iso-wall iso-wall--back"></span>
        <span class="iso-wall iso-wall--right"></span>
      </div>
    </div>

    <div class="iso-controls">
      <button type="button" title="放大" @click="zoomBy(1.15)">＋</button>
      <button type="button" title="缩小" @click="zoomBy(1 / 1.15)">－</button>
      <button type="button" @click="reset">重置</button>
      <span class="iso-scale">{{ Math.round(scale * 100) }}%</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'

const props = withDefaults(
  defineProps<{
    mode?: 'iso' | 'flat'
    width?: number
    height?: number
    minScale?: number
    maxScale?: number
  }>(),
  { mode: 'iso', width: 900, height: 520, minScale: 0.4, maxScale: 2.4 },
)

const scale = ref(1)

const stageEl = ref<HTMLDivElement | null>(null)

const stageSize = reactive({ width: 0, height: 0 })

let observer: ResizeObserver | null = null

/** 等距投影后画面的外接尺寸（含旋转后放大的部分），用于自动适应容器。 */
const projectedSize = computed(() => {
  const rad = (42 * Math.PI) / 180
  const tilt = (50 * Math.PI) / 180
  if (props.mode === 'flat') {
    return { width: props.width, height: props.height }
  }
  return {
    width: props.width * Math.cos(rad) + props.height * Math.sin(rad),
    height: (props.width * Math.sin(rad) + props.height * Math.cos(rad)) * Math.cos(tilt),
  }
})

const fitScale = computed(() => {
  if (stageSize.width <= 0 || stageSize.height <= 0) {
    return 1
  }
  const target = projectedSize.value
  const fit = Math.min(stageSize.width / target.width, stageSize.height / target.height)
  return Math.min(1.6, Math.max(0.15, Number((fit * 1.02).toFixed(3))))
})

const sceneStyle = computed(() => {
  const zoom = Number((scale.value * fitScale.value).toFixed(3))
  return {
    width: `${props.width}px`,
    height: `${props.height}px`,
    transform:
      props.mode === 'flat'
        ? `scale(${zoom})`
        : `scale(${zoom}) rotateX(50deg) rotateZ(-42deg)`,
  }
})

onMounted(() => {
  measure()
  if (typeof ResizeObserver !== 'undefined' && stageEl.value != null) {
    observer = new ResizeObserver(() => measure())
    observer.observe(stageEl.value)
  }
})

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
})

function measure(): void {
  const element = stageEl.value
  if (element == null) {
    return
  }
  const rect = element.getBoundingClientRect()
  stageSize.width = Math.max(0, rect.width)
  stageSize.height = Math.max(0, rect.height)
}

function zoomBy(factor: number): void {
  scale.value = clamp(scale.value * factor)
}

function reset(): void {
  scale.value = 1
}

function clamp(value: number): number {
  return Math.min(props.maxScale, Math.max(props.minScale, Math.round(value * 100) / 100))
}

function onWheel(event: WheelEvent): void {
  zoomBy(event.deltaY < 0 ? 1.08 : 1 / 1.08)
}
</script>

<style scoped>
.iso {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 320px;
}

.iso-stage {
  flex: 1;
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  perspective: 1800px;
  border-radius: 10px;
  background:
    radial-gradient(ellipse at 30% 20%, rgba(56, 189, 248, 0.12), transparent 60%),
    linear-gradient(160deg, #0b1220 0%, #111c2e 100%);
}

.iso-scene {
  position: relative;
  transform-style: preserve-3d;
  transition: transform 0.35s ease;
  flex: none;
}

.iso.flat .iso-scene {
  box-shadow: 0 18px 40px rgba(2, 6, 23, 0.55);
}

.iso-ground {
  position: absolute;
  inset: -26px;
  border-radius: 10px;
  background-image:
    linear-gradient(rgba(56, 189, 248, 0.12) 1px, transparent 1px),
    linear-gradient(90deg, rgba(56, 189, 248, 0.12) 1px, transparent 1px);
  background-size: 34px 34px;
  background-color: rgba(8, 15, 28, 0.9);
  border: 1px solid rgba(56, 189, 248, 0.18);
  box-shadow: inset 0 0 60px rgba(2, 6, 23, 0.8);
}

.iso-content {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  border-radius: 6px;
  background: #f8fafc;
  box-shadow: 0 10px 30px rgba(2, 6, 23, 0.45);
}

.iso.flat .iso-content {
  background: #ffffff;
}

.iso-wall {
  position: absolute;
  background: linear-gradient(180deg, rgba(14, 165, 233, 0.55), rgba(2, 6, 23, 0.9));
  opacity: 0.85;
  pointer-events: none;
}

.iso-wall--back {
  left: 0;
  top: 0;
  width: 100%;
  height: 14px;
  transform: rotateX(-90deg);
  transform-origin: top center;
}

.iso-wall--right {
  right: 0;
  top: 0;
  width: 14px;
  height: 100%;
  transform: rotateY(90deg);
  transform-origin: right center;
}

.iso.flat .iso-wall {
  display: none;
}

.iso-controls {
  position: absolute;
  left: 10px;
  bottom: 10px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.22);
  background: rgba(8, 15, 28, 0.72);
  backdrop-filter: blur(4px);
  color: #94a3b8;
  font-size: 12px;
}

.iso-controls button {
  border: 1px solid rgba(148, 163, 184, 0.28);
  background: rgba(15, 23, 42, 0.7);
  color: #cbd5e1;
  border-radius: 6px;
  padding: 2px 8px;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.2s, color 0.2s;
}

.iso-controls button:hover {
  border-color: rgba(56, 189, 248, 0.7);
  color: #e0f2fe;
}

.iso-scale {
  min-width: 36px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
</style>
