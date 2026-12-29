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
        <EquipmentViewer :kind="kind" :auto-rotate="autoRotate" />
        <div class="viewer-tag">
          <el-tag size="small" effect="dark" type="info">{{ current.title }}</el-tag>
          <span class="viewer-desc">{{ current.desc }}</span>
        </div>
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
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRouter } from 'vue-router'

import EquipmentViewer from '../components/EquipmentViewer.vue'
import type { EquipmentKind } from '../three/equipment'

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
    desc: '混合段 / 过滤段 / 表冷段 / 风机段 / 出风段五段式箱体，含检修门与风管',
    status: '运行中',
    statusType: 'success',
    parts: [
      '混合段：三叶对开风阀 + 电动执行器',
      '过滤段：四道袋式过滤器',
      '表冷段：铜管铝翅片盘管与集管',
      '风机段：九叶离心叶轮 + 透光观察窗',
      '出风段：方变圆风管与法兰',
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

const router = useRouter()

const kind = ref<EquipmentKind>('chiller')

const autoRotate = ref(true)

const tick = ref(0)

const timer = setInterval(() => {
  tick.value += 1
}, 3000)

onBeforeUnmount(() => {
  clearInterval(timer)
})

const current = computed(() => PROFILES[kind.value])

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

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}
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

@media (max-width: 1100px) {
  .equip {
    grid-template-columns: minmax(0, 1fr);
  }

  .equip-viewer {
    min-height: 420px;
  }
}
</style>
