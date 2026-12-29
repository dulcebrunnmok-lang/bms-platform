<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">设备三维模型</h2>
        <p class="page-subtitle">
          制冷机房、组合式空调机组与风冷热泵系统的独立三维模型，可旋转缩放查看结构与运行参数
        </p>
      </div>
      <div class="toolbar">
        <el-radio-group v-model="kind" size="small">
          <el-radio-button value="chiller">制冷机房</el-radio-button>
          <el-radio-button value="ahu">组合式空调机组</el-radio-button>
          <el-radio-button value="heatpump">风冷热泵系统</el-radio-button>
        </el-radio-group>
        <label class="switch-label">
          <el-switch v-model="autoRotate" size="small" />
          <span>自动旋转</span>
        </label>
        <el-button @click="router.push('/visual')">返回可视化总览</el-button>
      </div>
    </header>

    <div class="equip">
      <section class="equip-viewer">
        <EquipmentViewer
          ref="viewerRef"
          :kind="kind"
          :auto-rotate="autoRotate"
          :state="kind === 'ahu' ? ahuState : undefined"
          @select="onPartSelect"
          @parts="onParts"
        />
        <div class="viewer-tag">
          <el-tag size="small" effect="dark" type="info">{{ current.title }}</el-tag>
          <span class="viewer-desc">{{ current.desc }} · 点击部件查看参数</span>
        </div>

        <div v-if="parts.length > 0" class="part-chips">
          <button
            v-for="part in parts"
            :key="part.id"
            type="button"
            class="part-chip"
            :class="{ active: selectedPart?.id === part.id }"
            @click="selectPartChip(part.id)"
          >
            {{ part.name }}
          </button>
        </div>

        <transition name="fade">
          <div v-if="partInfo != null" class="part-card">
            <header class="part-head">
              <span class="part-dot"></span>
              <h4>{{ selectedPart?.name }}</h4>
              <el-button link size="small" @click="clearPart">关闭</el-button>
            </header>
            <ul class="part-rows">
              <li v-for="row in partMetrics" :key="row.label">
                <span>{{ row.label }}</span>
                <strong>
                  {{ row.value }}<i>{{ row.unit }}</i>
                </strong>
              </li>
            </ul>
          </div>
        </transition>
      </section>

      <aside class="equip-panel">
        <header class="panel-head">
          <h3>{{ current.title }}</h3>
          <el-tag size="small" :type="current.statusType">{{ current.status }}</el-tag>
        </header>

        <div class="metrics">
          <article v-for="metric in metrics" :key="metric.key" class="metric">
            <p class="metric-label">{{ metric.label }}</p>
            <p class="metric-value">
              {{ metric.value }}<span class="metric-unit">{{ metric.unit }}</span>
            </p>
            <div class="metric-bar">
              <span :style="{ width: `${metric.ratio}%` }"></span>
            </div>
          </article>
        </div>

        <h4 class="panel-sub">结构与部件</h4>
        <ul class="parts">
          <li v-for="part in current.parts" :key="part">{{ part }}</li>
        </ul>

        <template v-if="kind === 'ahu'">
          <h4 class="panel-sub">运行控制（联动模型动画）</h4>
          <div class="ctrl-list">
            <div class="ctrl-row">
              <span>新风阀</span>
              <el-switch v-model="freshOpen" size="small" />
              <em :class="freshOpen ? 'is-on' : 'is-off'">{{ freshOpen ? '开 65%' : '关闭' }}</em>
            </div>
            <div class="ctrl-block">
              <div class="ctrl-head">
                <span>表冷器冷水阀开度</span>
                <em>{{ ahuState.coilValve }}%</em>
              </div>
              <el-slider
                v-model="ahuState.coilValve"
                :min="0"
                :max="100"
                :show-tooltip="false"
                size="small"
              />
            </div>
            <div class="ctrl-row">
              <span>过滤网压差开关</span>
              <el-switch v-model="ahuState.filterAlarm" size="small" />
              <em :class="ahuState.filterAlarm ? 'is-alarm' : 'is-on'">
                {{ ahuState.filterAlarm ? '报警' : '正常' }}
              </em>
            </div>
            <div class="ctrl-row">
              <span>电加热</span>
              <el-switch v-model="ahuState.heaterOn" size="small" />
              <em :class="ahuState.heaterOn ? 'is-heat' : 'is-off'">
                {{ ahuState.heaterOn ? '运行' : '停止' }}
              </em>
            </div>
            <div class="ctrl-row">
              <span>送风机</span>
              <el-switch v-model="ahuState.fanOn" size="small" />
              <em :class="ahuState.fanOn ? 'is-on' : 'is-off'">
                {{ ahuState.fanOn ? '运行' : '停止' }}
              </em>
            </div>
            <div class="ctrl-block">
              <div class="ctrl-head">
                <span>送风机频率</span>
                <em>{{ ahuState.fanSpeed }} Hz</em>
              </div>
              <el-slider
                v-model="ahuState.fanSpeed"
                :min="20"
                :max="50"
                :show-tooltip="false"
                size="small"
                :disabled="!ahuState.fanOn"
              />
            </div>
          </div>
        </template>

        <p class="panel-note">
          当前为内置精细建模，参数为模拟值。把专业模型放到
          <code>web/public/models/equipment/{chiller | ahu | heatpump}.glb</code>
          后刷新页面即可自动替换为外部三维资产（自动缩放、落地、播放模型动画）。
        </p>
      </aside>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'

import EquipmentViewer from '../components/EquipmentViewer.vue'
import type { EquipmentKind, EquipmentPart } from '../three/equipment'

interface MetricConfig {
  key: string
  label: string
  unit: string
  base: number
  amplitude: number
  min: number
  max: number
  digits: number
}

interface EquipmentProfile {
  title: string
  desc: string
  status: string
  statusType: 'success' | 'warning' | 'info'
  parts: string[]
  metrics: MetricConfig[]
}

const PROFILES: Record<EquipmentKind, EquipmentProfile> = {
  chiller: {
    title: '离心式冷水机组机房',
    desc: '2 台离心式冷水机组 + 3 台冷冻水泵 + 分集水器，含管道支吊架与流向动画',
    status: '运行中',
    statusType: 'success',
    parts: [
      '离心式冷水机组 ×2（蒸发器 / 冷凝器 / 压缩机 / 控制柜）',
      '立式冷冻水泵 ×3（含蝶阀与压力表）',
      '分水器 / 集水器（DN300 法兰接管）',
      '管道支吊架与水流方向粒子',
    ],
    metrics: [
      { key: 'supply', label: '冷冻水供水温度', unit: '℃', base: 7.2, amplitude: 0.4, min: 5, max: 12, digits: 1 },
      { key: 'return', label: '冷冻水回水温度', unit: '℃', base: 12.4, amplitude: 0.5, min: 8, max: 16, digits: 1 },
      { key: 'flow', label: '系统流量', unit: 'm³/h', base: 328, amplitude: 12, min: 200, max: 420, digits: 0 },
      { key: 'cop', label: '机组 COP', unit: '', base: 5.6, amplitude: 0.2, min: 4, max: 6.5, digits: 2 },
      { key: 'diff', label: '供回水压差', unit: 'kPa', base: 86, amplitude: 4, min: 60, max: 120, digits: 0 },
      { key: 'load', label: '机组负荷率', unit: '%', base: 72, amplitude: 6, min: 40, max: 95, digits: 0 },
    ],
  },
  ahu: {
    title: '组合式空调机组',
    desc: '九段式剖视箱体，新风阀 / 冷水阀 / 过滤压差报警 / 电加热 / 送风机运行动画与右侧控制联动',
    status: '运行中',
    statusType: 'success',
    parts: [
      '新风段：防雨百叶 + 对开多叶调节阀（开关动画）',
      '混合段：回风入口 + 回风阀（与新风阀反向联动）',
      '过滤段：初效板式 + 中效袋式 + 压差表与压差开关报警灯',
      '表冷段：铜管铝翅片盘管 + 凝水盘 + 挡水板 + 冷水阀（开度指示）',
      '电加热段：翅片电热管 + 接线盒 + 高温保护（启停发红）',
      '加湿段：干蒸汽喷管 + 蒸汽扩散动画',
      '风机段：双进风离心叶轮 + 电机 + 减振基础（转速随频率）',
      '消声段：四片阻性消声片；出风段：均流格栅 + 出风阀',
      '出风管：方变圆 + 法兰，出口带气流粒子',
    ],
    metrics: [
      { key: 'supply', label: '送风温度', unit: '℃', base: 18.2, amplitude: 0.6, min: 14, max: 24, digits: 1 },
      { key: 'return', label: '回风温度', unit: '℃', base: 24.6, amplitude: 0.5, min: 20, max: 28, digits: 1 },
      { key: 'freq', label: '风机频率', unit: 'Hz', base: 42, amplitude: 2.4, min: 30, max: 50, digits: 1 },
      { key: 'airflow', label: '送风量', unit: 'm³/h', base: 12000, amplitude: 320, min: 8000, max: 15000, digits: 0 },
      { key: 'filter', label: '过滤段压差', unit: 'Pa', base: 126, amplitude: 8, min: 60, max: 220, digits: 0 },
      { key: 'valve', label: '冷水阀开度', unit: '%', base: 58, amplitude: 9, min: 0, max: 100, digits: 0 },
    ],
  },
  heatpump: {
    title: '风冷热泵系统',
    desc: '2 台 V 型风冷热泵机组 + 缓冲水箱 / 循环泵 / 膨胀罐，顶部风机持续运转',
    status: '运行中',
    statusType: 'success',
    parts: [
      'V 型翅片盘管与顶部轴流风机 ×4',
      '涡旋压缩机与电控箱',
      '缓冲水箱（含支腿与检修口）',
      '循环水泵 ×2 与膨胀罐',
      '冷媒与水管路保温',
    ],
    metrics: [
      { key: 'outlet', label: '热水出水温度', unit: '℃', base: 45.2, amplitude: 0.8, min: 38, max: 50, digits: 1 },
      { key: 'inlet', label: '回水温度', unit: '℃', base: 40.1, amplitude: 0.6, min: 34, max: 46, digits: 1 },
      { key: 'ambient', label: '环境温度', unit: '℃', base: 7.5, amplitude: 1.2, min: -5, max: 20, digits: 1 },
      { key: 'freq', label: '压缩机频率', unit: 'Hz', base: 68, amplitude: 4, min: 45, max: 90, digits: 0 },
      { key: 'cop', label: '制热 COP', unit: '', base: 3.4, amplitude: 0.2, min: 2.4, max: 4.2, digits: 2 },
      { key: 'power', label: '机组功率', unit: 'kW', base: 86, amplitude: 6, min: 50, max: 120, digits: 0 },
    ],
  },
}

interface PartMetricConfig {
  label: string
  unit: string
  base: number
  amplitude: number
  digits: number
  /** 状态类参数直接显示文本。 */
  text?: string
}

interface PartProfile {
  metrics: PartMetricConfig[]
}

/** 部件参数：键与 three.js 模型里 userData.part.id 对应。 */
const PART_PROFILES: Record<EquipmentKind, Record<string, PartProfile>> = {
  chiller: {
    evaporator: {
      metrics: [
        { label: '冷冻水进水温度', unit: '℃', base: 12.4, amplitude: 0.3, digits: 1 },
        { label: '冷冻水出水温度', unit: '℃', base: 7.2, amplitude: 0.3, digits: 1 },
        { label: '蒸发温度', unit: '℃', base: 4.6, amplitude: 0.4, digits: 1 },
        { label: '趋近温度', unit: '℃', base: 1.1, amplitude: 0.2, digits: 1 },
      ],
    },
    condenser: {
      metrics: [
        { label: '冷却水进水温度', unit: '℃', base: 30.2, amplitude: 0.5, digits: 1 },
        { label: '冷却水出水温度', unit: '℃', base: 35.6, amplitude: 0.4, digits: 1 },
        { label: '冷凝温度', unit: '℃', base: 38.4, amplitude: 0.5, digits: 1 },
        { label: '趋近温度', unit: '℃', base: 1.6, amplitude: 0.2, digits: 1 },
      ],
    },
    compressor: {
      metrics: [
        { label: '运行电流比', unit: '%', base: 82, amplitude: 4, digits: 0 },
        { label: '导叶开度', unit: '%', base: 64, amplitude: 6, digits: 0 },
        { label: '振动速度', unit: 'mm/s', base: 2.1, amplitude: 0.3, digits: 1 },
        { label: '油温', unit: '℃', base: 46, amplitude: 1.5, digits: 0 },
      ],
    },
    pump: {
      metrics: [
        { label: '流量', unit: 'm³/h', base: 168, amplitude: 6, digits: 0 },
        { label: '扬程', unit: 'm', base: 32, amplitude: 1.5, digits: 1 },
        { label: '运行电流', unit: 'A', base: 42, amplitude: 2, digits: 1 },
        { label: '运行频率', unit: 'Hz', base: 45, amplitude: 1.5, digits: 1 },
      ],
    },
    'supply-header': {
      metrics: [
        { label: '供水温度', unit: '℃', base: 7.2, amplitude: 0.3, digits: 1 },
        { label: '供水压力', unit: 'MPa', base: 0.62, amplitude: 0.03, digits: 2 },
        { label: '系统流量', unit: 'm³/h', base: 336, amplitude: 8, digits: 0 },
      ],
    },
    'return-header': {
      metrics: [
        { label: '回水温度', unit: '℃', base: 12.4, amplitude: 0.3, digits: 1 },
        { label: '回水压力', unit: 'MPa', base: 0.53, amplitude: 0.03, digits: 2 },
        { label: '供回水压差', unit: 'kPa', base: 86, amplitude: 4, digits: 0 },
      ],
    },
    tank: {
      metrics: [
        { label: '液位', unit: '%', base: 68, amplitude: 4, digits: 0 },
        { label: '补水压力', unit: 'MPa', base: 0.28, amplitude: 0.02, digits: 2 },
        { label: '补水量', unit: 'm³/h', base: 2.4, amplitude: 0.6, digits: 1 },
      ],
    },
    cabinet: {
      metrics: [
        { label: '运行台数', unit: '台', base: 2, amplitude: 0, digits: 0 },
        { label: '活动报警', unit: '条', base: 0, amplitude: 0, digits: 0 },
        { label: '机组负荷率', unit: '%', base: 72, amplitude: 5, digits: 0 },
      ],
    },
  },
  ahu: {
    'section-fresh': {
      metrics: [
        { label: '新风阀开度', unit: '%', base: 62, amplitude: 6, digits: 0 },
        { label: '新风温度', unit: '℃', base: 31.4, amplitude: 0.8, digits: 1 },
        { label: '新风量', unit: 'm³/h', base: 3200, amplitude: 120, digits: 0 },
      ],
    },
    'section-mix': {
      metrics: [
        { label: '回风阀开度', unit: '%', base: 38, amplitude: 6, digits: 0 },
        { label: '混合温度', unit: '℃', base: 26.1, amplitude: 0.5, digits: 1 },
        { label: '混合点焓值', unit: 'kJ/kg', base: 52.6, amplitude: 0.8, digits: 1 },
      ],
    },
    'section-filter': {
      metrics: [
        { label: '初效压差', unit: 'Pa', base: 68, amplitude: 5, digits: 0 },
        { label: '中效压差', unit: 'Pa', base: 126, amplitude: 8, digits: 0 },
        { label: '滤网状态', unit: '', base: 0, amplitude: 0, digits: 0, text: '正常' },
      ],
    },
    'section-coil': {
      metrics: [
        { label: '冷冻水进水', unit: '℃', base: 7.2, amplitude: 0.3, digits: 1 },
        { label: '冷冻水出水', unit: '℃', base: 12.4, amplitude: 0.3, digits: 1 },
        { label: '出风温度', unit: '℃', base: 18.2, amplitude: 0.5, digits: 1 },
        { label: '冷水阀开度', unit: '%', base: 58, amplitude: 8, digits: 0 },
      ],
    },
    'section-heat': {
      metrics: [
        { label: '电加热状态', unit: '', base: 0, amplitude: 0, digits: 0, text: '待机' },
        { label: '加热功率', unit: 'kW', base: 0, amplitude: 0, digits: 0 },
        { label: '段后温度', unit: '℃', base: 18.4, amplitude: 0.4, digits: 1 },
      ],
    },
    'section-humid': {
      metrics: [
        { label: '加湿阀开度', unit: '%', base: 35, amplitude: 6, digits: 0 },
        { label: '段后相对湿度', unit: '%', base: 52, amplitude: 3, digits: 0 },
        { label: '蒸汽压力', unit: 'kPa', base: 32, amplitude: 2, digits: 0 },
      ],
    },
    'section-fan': {
      metrics: [
        { label: '风机频率', unit: 'Hz', base: 42, amplitude: 2.4, digits: 1 },
        { label: '转速', unit: 'rpm', base: 1180, amplitude: 30, digits: 0 },
        { label: '运行电流', unit: 'A', base: 38, amplitude: 2, digits: 1 },
        { label: '振动速度', unit: 'mm/s', base: 1.8, amplitude: 0.3, digits: 1 },
      ],
    },
    'section-silencer': {
      metrics: [
        { label: '段内静压', unit: 'Pa', base: 680, amplitude: 20, digits: 0 },
        { label: '消声量', unit: 'dB(A)', base: 22, amplitude: 1, digits: 0 },
        { label: '出风噪声', unit: 'dB(A)', base: 58, amplitude: 2, digits: 0 },
      ],
    },
    'section-outlet': {
      metrics: [
        { label: '送风量', unit: 'm³/h', base: 12000, amplitude: 320, digits: 0 },
        { label: '机外静压', unit: 'Pa', base: 620, amplitude: 20, digits: 0 },
      ],
    },
    duct: {
      metrics: [
        { label: '管内风速', unit: 'm/s', base: 8.6, amplitude: 0.4, digits: 1 },
        { label: '静压', unit: 'Pa', base: 620, amplitude: 20, digits: 0 },
      ],
    },
    'ahu-panel': {
      metrics: [
        { label: '运行模式', unit: '', base: 0, amplitude: 0, digits: 0, text: '自动' },
        { label: '活动报警', unit: '条', base: 0, amplitude: 0, digits: 0 },
      ],
    },
  },
  heatpump: {
    'hp-coil': {
      metrics: [
        { label: '翅片温度', unit: '℃', base: 6.2, amplitude: 0.6, digits: 1 },
        { label: '环境温度', unit: '℃', base: 7.5, amplitude: 1.2, digits: 1 },
        { label: '除霜状态', unit: '', base: 0, amplitude: 0, digits: 0, text: '待机' },
      ],
    },
    'hp-fan': {
      metrics: [
        { label: '风机转速', unit: 'rpm', base: 720, amplitude: 25, digits: 0 },
        { label: '运行电流', unit: 'A', base: 3.2, amplitude: 0.4, digits: 1 },
      ],
    },
    'hp-compressor': {
      metrics: [
        { label: '压缩机频率', unit: 'Hz', base: 68, amplitude: 4, digits: 0 },
        { label: '排气温度', unit: '℃', base: 78, amplitude: 3, digits: 0 },
        { label: '吸气压力', unit: 'MPa', base: 0.52, amplitude: 0.04, digits: 2 },
      ],
    },
    'hp-panel': {
      metrics: [
        { label: '活动报警', unit: '条', base: 0, amplitude: 0, digits: 0 },
        { label: '运行台数', unit: '台', base: 2, amplitude: 0, digits: 0 },
      ],
    },
    'hp-tank': {
      metrics: [
        { label: '出水温度', unit: '℃', base: 45.2, amplitude: 0.8, digits: 1 },
        { label: '回水温度', unit: '℃', base: 40.1, amplitude: 0.6, digits: 1 },
        { label: '水箱液位', unit: '%', base: 72, amplitude: 4, digits: 0 },
      ],
    },
    'hp-pump': {
      metrics: [
        { label: '流量', unit: 'm³/h', base: 96, amplitude: 5, digits: 0 },
        { label: '扬程', unit: 'm', base: 28, amplitude: 1.5, digits: 1 },
        { label: '运行频率', unit: 'Hz', base: 43, amplitude: 2, digits: 1 },
      ],
    },
    'hp-vessel': {
      metrics: [
        { label: '预充压力', unit: 'MPa', base: 0.25, amplitude: 0, digits: 2 },
        { label: '当前压力', unit: 'MPa', base: 0.31, amplitude: 0.02, digits: 2 },
      ],
    },
  },
}

const router = useRouter()

const viewerRef = ref<InstanceType<typeof EquipmentViewer> | null>(null)

const parts = ref<EquipmentPart[]>([])

function onParts(list: EquipmentPart[]): void {
  parts.value = list
}

function selectPartChip(partId: string): void {
  viewerRef.value?.focusPart(partId)
}

const kind = ref<EquipmentKind>('chiller')

const autoRotate = ref(true)

/** 组合式空调机组运行状态，直接驱动模型开关、开度与报警动画。 */
const ahuState = reactive({
  freshDamper: 65,
  coilValve: 58,
  filterAlarm: false,
  heaterOn: false,
  fanOn: true,
  fanSpeed: 42,
})

const freshOpen = computed({
  get: () => ahuState.freshDamper > 0,
  set: (value: boolean) => {
    ahuState.freshDamper = value ? 65 : 0
  },
})

const tick = ref(0)

const timer = setInterval(() => {
  tick.value += 1
}, 3000)

onBeforeUnmount(() => {
  clearInterval(timer)
})

const current = computed(() => PROFILES[kind.value])

const selectedPart = ref<{ id: string; name: string } | null>(null)

const partInfo = computed(() => {
  const part = selectedPart.value
  if (part == null) {
    return null
  }
  return PART_PROFILES[kind.value][part.id] ?? null
})

const partMetrics = computed(() => {
  const info = partInfo.value
  if (info == null) {
    return []
  }
  return info.metrics.map((metric) => {
    if (metric.text != null) {
      return { label: metric.label, unit: '', value: metric.text }
    }
    const wave = metric.amplitude === 0 ? 0 : Math.sin((tick.value + metric.base) / 3.2)
    return {
      label: metric.label,
      unit: metric.unit,
      value: (metric.base + wave * metric.amplitude).toFixed(metric.digits),
    }
  })
})

function onPartSelect(payload: { id: string; name: string } | null): void {
  selectedPart.value = payload
}

function clearPart(): void {
  selectedPart.value = null
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

const metrics = computed(() =>
  current.value.metrics.map((metric) => {
    const wave = Math.sin((tick.value + metric.base) / 3.4)
    const value = clamp(metric.base + wave * metric.amplitude, metric.min, metric.max)
    const ratio = ((value - metric.min) / (metric.max - metric.min)) * 100
    return {
      key: metric.key,
      label: metric.label,
      unit: metric.unit,
      value: value.toFixed(metric.digits),
      ratio: Math.round(clamp(ratio, 0, 100)),
    }
  }),
)

watch(kind, () => {
  selectedPart.value = null
})
</script>

<style scoped>
.equip {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 12px;
  align-items: stretch;
}

.equip-viewer {
  position: relative;
  min-height: 560px;
  border-radius: 12px;
  border: 1px solid rgba(56, 189, 248, 0.16);
  background: #0a1220;
  overflow: hidden;
}

.equip-viewer > :deep(.ev) {
  height: 100%;
}

.viewer-tag {
  position: absolute;
  left: 14px;
  top: 12px;
  display: flex;
  align-items: center;
  gap: 10px;
  max-width: 70%;
}

.viewer-desc {
  color: #7f8ea3;
  font-size: 12px;
  line-height: 1.5;
}

.part-chips {
  position: absolute;
  right: 14px;
  bottom: 14px;
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
  max-width: 62%;
}

.part-chip {
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.35);
  background: rgba(15, 30, 48, 0.78);
  color: #cbd5e1;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.part-chip:hover {
  border-color: rgba(56, 189, 248, 0.7);
  color: #e2e8f0;
}

.part-chip.active {
  border-color: #22d3ee;
  background: rgba(34, 211, 238, 0.18);
  color: #e0f7ff;
  box-shadow: 0 0 12px rgba(34, 211, 238, 0.35);
}

.part-card {
  position: absolute;
  left: 14px;
  bottom: 14px;
  width: 258px;
  padding: 10px 12px 8px;
  border-radius: 10px;
  border: 1px solid rgba(56, 189, 248, 0.45);
  background: rgba(9, 20, 34, 0.92);
  box-shadow: 0 12px 32px rgba(2, 8, 18, 0.6);
  backdrop-filter: blur(6px);
}

.part-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid rgba(148, 163, 184, 0.18);
}

.part-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #22d3ee;
  box-shadow: 0 0 8px #22d3ee;
}

.part-head h4 {
  flex: 1;
  margin: 0;
  color: #e2e8f0;
  font-size: 13px;
  font-weight: 600;
}

.part-rows {
  margin: 6px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.part-rows li {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  color: #94a3b8;
  font-size: 12px;
}

.part-rows strong {
  color: #e2e8f0;
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.part-rows i {
  margin-left: 2px;
  color: #7f8ea3;
  font-size: 11px;
  font-style: normal;
  font-weight: 400;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

.equip-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  border-radius: 12px;
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: linear-gradient(165deg, #0d1727, #101c2e);
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.panel-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #e2e8f0;
}

.metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.metric {
  padding: 8px 10px;
  border-radius: 8px;
  background: rgba(30, 41, 59, 0.6);
  border: 1px solid rgba(148, 163, 184, 0.14);
}

.metric-label {
  margin: 0 0 4px;
  color: #94a3b8;
  font-size: 11px;
}

.metric-value {
  margin: 0;
  color: #e2e8f0;
  font-size: 19px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.metric-unit {
  margin-left: 3px;
  font-size: 11px;
  font-weight: 400;
  color: #7f8ea3;
}

.metric-bar {
  margin-top: 6px;
  height: 4px;
  border-radius: 2px;
  background: rgba(148, 163, 184, 0.18);
  overflow: hidden;
}

.metric-bar span {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: linear-gradient(90deg, #22d3ee, #38bdf8);
  transition: width 0.8s ease;
}

.panel-sub {
  margin: 4px 0 0;
  color: #94a3b8;
  font-size: 12px;
  font-weight: 600;
}

.parts {
  margin: 0;
  padding-left: 16px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  color: #cbd5e1;
  font-size: 12px;
  line-height: 1.5;
}

.panel-note {
  margin: auto 0 0;
  color: #64748b;
  font-size: 11px;
  line-height: 1.6;
}

.switch-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #64748b;
}

.ctrl-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: 9px;
  background: rgba(15, 30, 48, 0.62);
  border: 1px solid rgba(56, 189, 248, 0.18);
}

.ctrl-row {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #cbd5e1;
  font-size: 12px;
}

.ctrl-row > span {
  flex: 1;
}

.ctrl-row em {
  min-width: 52px;
  text-align: right;
  font-style: normal;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.ctrl-block {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.ctrl-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #cbd5e1;
  font-size: 12px;
}

.ctrl-head em {
  font-style: normal;
  font-size: 11px;
  color: #7dd3fc;
  font-variant-numeric: tabular-nums;
}

.ctrl-block :deep(.el-slider) {
  --el-slider-height: 4px;
  --el-slider-button-size: 12px;
  padding: 0 4px;
}

.is-on {
  color: #34d399;
}

.is-off {
  color: #64748b;
}

.is-alarm {
  color: #f87171;
}

.is-heat {
  color: #fb923c;
}

@media (max-width: 1100px) {
  .equip {
    grid-template-columns: minmax(0, 1fr);
  }

  .equip-viewer {
    min-height: 420px;
  }
}
</style>
