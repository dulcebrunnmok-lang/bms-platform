<template>
  <g
    :class="['graphic-element', { stale: state.stale, clickable, rotating: state.rotation != null }]"
    :transform="transform"
    v-show="state.visible"
    @click="onClick"
  >
    <title>{{ tooltip }}</title>

    <template v-if="element.type === 'SYMBOL'">
      <g v-if="symbol != null" ref="symbolHost" class="symbol" :transform="symbolTransform" />
      <template v-else>
        <rect
          :x="x"
          :y="y"
          :width="width"
          :height="height"
          rx="4"
          fill="#f8fafc"
          :stroke="stroke"
          stroke-dasharray="4 3"
        />
        <text
          :x="x + width / 2"
          :y="y + height / 2"
          text-anchor="middle"
          dominant-baseline="central"
          font-size="11"
          :fill="stroke"
        >
          {{ element.symbolCode ?? '图元缺失' }}
        </text>
      </template>
    </template>

    <template v-else-if="element.type === 'TEXT'">
      <text
        :x="x"
        :y="y"
        :fill="state.color ?? textColor"
        :font-size="fontSize"
        :text-anchor="textAnchor"
        dominant-baseline="hanging"
      >
        {{ state.text ?? '' }}
      </text>
    </template>

    <template v-else-if="element.type === 'LINE'">
      <line
        :x1="x"
        :y1="y"
        :x2="x + width"
        :y2="y + height"
        :stroke="state.color ?? stroke"
        :stroke-width="strokeWidth"
      />
      <line
        v-if="state.flowDuration != null"
        class="flow-line"
        :x1="x"
        :y1="y"
        :x2="x + width"
        :y2="y + height"
        :stroke="state.color ?? flowColor"
        :stroke-width="strokeWidth"
        :style="{ animationDuration: `${state.flowDuration}s` }"
      />
    </template>

    <template v-else-if="element.type === 'IMAGE'">
      <image
        v-if="imageHref != null"
        :x="x"
        :y="y"
        :width="width"
        :height="height"
        :href="imageHref"
        preserveAspectRatio="none"
      />
      <template v-else>
        <rect
          :x="x"
          :y="y"
          :width="width"
          :height="height"
          fill="#f8fafc"
          :stroke="stroke"
          stroke-dasharray="4 3"
        />
        <text
          :x="x + width / 2"
          :y="y + height / 2"
          text-anchor="middle"
          dominant-baseline="central"
          font-size="11"
          :fill="stroke"
        >
          图片未上传
        </text>
      </template>
    </template>

    <template v-else>
      <defs v-if="state.level != null">
        <clipPath :id="clipId">
          <rect :x="x" :y="y" :width="width" :height="height" rx="2" />
        </clipPath>
      </defs>
      <rect
        :x="x"
        :y="y"
        :width="width"
        :height="height"
        :rx="2"
        :fill="element.type === 'GROUP' ? 'transparent' : (state.color ?? fill)"
        :stroke="stroke"
        :stroke-width="strokeWidth"
      />
      <rect
        v-if="state.level != null"
        :x="x"
        :y="y + height * (1 - state.level)"
        :width="width"
        :height="height * state.level"
        :clip-path="`url(#${clipId})`"
        :fill="levelColor"
      />
    </template>
  </g>
</template>

<script setup lang="ts">
import { computed, ref, watchEffect } from 'vue'

import { fileUrl } from '@/api/graphics'

import type { ElementState } from './state'
import { elementAction } from './resolve'
import type { PreparedSymbol } from './symbols'
import type { GraphicElement } from './types'

const props = defineProps<{
  element: GraphicElement
  state: ElementState
  symbol?: PreparedSymbol | null
}>()

const emit = defineEmits<{ (event: 'element-click'): void }>()

/** 图元标记由服务端存储（可信来源），以 SVG 分组的内联标记渲染。 */
const symbolHost = ref<SVGGElement | null>(null)

watchEffect(() => {
  const host = symbolHost.value
  if (host != null) {
    host.innerHTML = props.symbol?.markup ?? ''
  }
})

const x = computed(() => numberOf(props.element.x, 0))

const y = computed(() => numberOf(props.element.y, 0))

const width = computed(() => numberOf(props.element.width, 80))

const height = computed(() => numberOf(props.element.height, 40))

const clickable = computed(() => elementAction(props.element) != null)

const transform = computed(() => {
  const rotation = props.state.rotation
  if (rotation == null) {
    return undefined
  }
  return `rotate(${rotation} ${x.value + width.value / 2} ${y.value + height.value / 2})`
})

const symbolTransform = computed(() => {
  const prepared = props.symbol
  if (prepared == null) {
    return undefined
  }
  return `translate(${x.value} ${y.value}) scale(${width.value / prepared.width} ${height.value / prepared.height})`
})

const fill = computed(() => styleText('fill') ?? '#ffffff')

const stroke = computed(() => styleText('stroke') ?? '#64748b')

const strokeWidth = computed(() => styleNumber('strokeWidth') ?? 1.5)

const textColor = computed(() => styleText('textColor') ?? '#0f172a')

const fontSize = computed(() => styleNumber('fontSize') ?? 12)

const levelColor = computed(() => styleText('levelColor') ?? '#38bdf8')

const flowColor = computed(() => styleText('flowColor') ?? '#2563eb')

const textAnchor = computed(() => {
  const anchor = styleText('textAnchor')
  return anchor === 'middle' || anchor === 'end' || anchor === 'start' ? anchor : 'start'
})

const clipId = computed(() => `level-clip-${props.element.id.replace(/[^\w-]/g, '_')}`)

const imageHref = computed(() => {
  const fileId = props.element.imageFileId
  return typeof fileId === 'string' && fileId !== '' ? fileUrl(fileId) : null
})

const tooltip = computed(() => {
  const label = props.element.text ?? props.element.symbolCode ?? props.element.id
  return props.state.qualityLabel == null ? label : `${label}（${props.state.qualityLabel}）`
})

function numberOf(raw: unknown, fallback: number): number {
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : fallback
}

function styleText(key: string): string | null {
  const raw = props.element.style?.[key]
  return typeof raw === 'string' && raw.trim() !== '' ? raw : null
}

function styleNumber(key: string): number | null {
  const raw = props.element.style?.[key]
  return typeof raw === 'number' && Number.isFinite(raw) ? raw : null
}

function onClick(): void {
  emit('element-click')
}
</script>

<style scoped>
.graphic-element.clickable {
  cursor: pointer;
}

.graphic-element.stale {
  opacity: 0.55;
}

.graphic-element.rotating {
  transition: transform 0.4s linear;
}

.flow-line {
  stroke-dasharray: 8 6;
  animation-name: flow-dash;
  animation-timing-function: linear;
  animation-iteration-count: infinite;
}

@keyframes flow-dash {
  to {
    stroke-dashoffset: -14;
  }
}
</style>
