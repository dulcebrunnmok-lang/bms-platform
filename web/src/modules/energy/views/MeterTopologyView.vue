<template>
  <section class="meter-topology">
    <header class="page-head">
      <h2 class="page-title">计量拓扑与日结算</h2>
      <span class="panel-hint">只能修正日结算，不能修改原始读数；必须填写原因</span>
    </header>

    <div class="topology-grid">
      <aside class="panel tree-panel">
        <h3 class="panel-title">计量拓扑</h3>
        <ul v-if="tree.length > 0" class="meter-tree">
          <MeterTreeNode
            v-for="node in tree"
            :key="node.meter.id"
            :node="node"
            :selected-id="selectedMeterId"
            :depth="0"
            @select="selectMeter"
          />
        </ul>
        <p v-else class="empty">暂无计量表</p>
      </aside>

      <section class="panel">
        <div class="toolbar">
          <label class="control">
            <span>开始</span>
            <input v-model="fromDate" type="date" />
          </label>
          <label class="control">
            <span>结束</span>
            <input v-model="toDate" type="date" />
          </label>
          <label class="control">
            <span>质量</span>
            <select v-model="qualityFilter">
              <option value="">全部</option>
              <option value="COMPLETE">完整</option>
              <option value="ESTIMATED">估算</option>
              <option value="MANUAL">人工</option>
              <option value="INCOMPLETE">不完整</option>
            </select>
          </label>
          <button class="primary" type="button" :disabled="loading" @click="loadSettlements">
            {{ loading ? '加载中…' : '查询' }}
          </button>
          <span v-if="selectedMeter != null" class="panel-hint">
            当前表：{{ selectedMeter.name }}（{{ selectedMeter.code }}）
          </span>
        </div>

        <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
        <p v-if="successMessage != null" class="page-success" role="status">{{ successMessage }}</p>

        <table class="data-table">
          <thead>
            <tr>
              <th>日期</th>
              <th>用量（{{ selectedMeter?.unit ?? '' }}）</th>
              <th>质量</th>
              <th>有效比例</th>
              <th>版本</th>
              <th>修正</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in settlements" :key="item.id">
              <td>{{ item.statDate }}</td>
              <td>{{ formatValue(item.usage) }}</td>
              <td><QualityTag :quality="item.quality" /></td>
              <td>{{ formatRatio(item.validRatio) }}</td>
              <td>v{{ item.calcVersion }}</td>
              <td>
                <span v-if="item.adjusted" class="adjust-note">{{ item.adjustReason ?? '已修正' }}</span>
                <span v-else class="panel-hint">—</span>
              </td>
              <td>
                <button class="link" type="button" @click="openAdjust(item)">修正</button>
              </td>
            </tr>
            <tr v-if="settlements.length === 0">
              <td colspan="7" class="empty">暂无日结算数据</td>
            </tr>
          </tbody>
        </table>
        <p v-if="total > settlements.length" class="panel-hint">
          共 {{ total }} 条，仅显示前 {{ settlements.length }} 条
        </p>
      </section>
    </div>

    <div v-if="editing != null" class="dialog-mask" role="dialog" aria-modal="true">
      <form class="dialog" @submit.prevent="submitAdjust">
        <h3 class="dialog-title">修正日结算</h3>
        <p class="dialog-hint">
          {{ editing.statDate }}，原用量 {{ formatValue(editing.usage) }}，修正后质量变为“人工”。
        </p>
        <label class="dialog-field">
          <span>修正后用量</span>
          <input v-model.number="adjustUsage" type="number" min="0" step="0.01" required />
        </label>
        <label class="dialog-field">
          <span>修正原因（必填）</span>
          <textarea v-model.trim="adjustReason" rows="3" required></textarea>
        </label>
        <p v-if="adjustError != null" class="page-error" role="alert">{{ adjustError }}</p>
        <div class="dialog-actions">
          <button class="ghost" type="button" @click="closeAdjust">取消</button>
          <button class="primary" type="submit" :disabled="saving">
            {{ saving ? '提交中…' : '确认修正' }}
          </button>
        </div>
      </form>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'

import { energyApi, type EnergyMeter, type EnergyMeterNode, type EnergySettlement } from '@/api/energy'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

import MeterTreeNode from '../components/MeterTreeNode.vue'
import QualityTag from '../components/QualityTag.vue'

const auth = useAuthStore()

const tree = ref<EnergyMeterNode[]>([])

const selectedMeterId = ref<string | null>(null)

const fromDate = ref(defaultFrom())

const toDate = ref(today())

const qualityFilter = ref('')

const settlements = ref<EnergySettlement[]>([])

const total = ref(0)

const loading = ref(false)

const saving = ref(false)

const errorMessage = ref<string | null>(null)

const successMessage = ref<string | null>(null)

const editing = ref<EnergySettlement | null>(null)

const adjustUsage = ref(0)

const adjustReason = ref('')

const adjustError = ref<string | null>(null)

const meters = computed(() => flatten(tree.value))

const selectedMeter = computed<EnergyMeter | null>(() => {
  const found = meters.value.find((meter) => meter.id === selectedMeterId.value)
  return found ?? null
})

onMounted(() => {
  void loadTree()
})

watch(
  () => auth.activeProjectId,
  () => {
    tree.value = []
    settlements.value = []
    selectedMeterId.value = null
    void loadTree()
  },
)

function flatten(nodes: EnergyMeterNode[]): EnergyMeter[] {
  const result: EnergyMeter[] = []
  const walk = (list: EnergyMeterNode[]): void => {
    for (const node of list) {
      result.push(node.meter)
      walk(node.children)
    }
  }
  walk(nodes)
  return result
}

async function loadTree(): Promise<void> {
  errorMessage.value = null
  try {
    tree.value = await energyApi.meterTree()
    if (selectedMeterId.value == null && meters.value.length > 0) {
      selectedMeterId.value = meters.value[0]?.id ?? null
    }
    await loadSettlements()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function selectMeter(id: string): Promise<void> {
  if (id === selectedMeterId.value) {
    return
  }
  selectedMeterId.value = id
  successMessage.value = null
  await loadSettlements()
}

async function loadSettlements(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const page = await energyApi.settlements({
      meterId: selectedMeterId.value ?? undefined,
      from: fromDate.value,
      to: toDate.value,
      quality: qualityFilter.value === '' ? undefined : (qualityFilter.value as EnergySettlement['quality']),
      size: 50,
    })
    settlements.value = page.items
    total.value = page.total
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function openAdjust(item: EnergySettlement): void {
  editing.value = item
  adjustUsage.value = item.usage
  adjustReason.value = ''
  adjustError.value = null
}

function closeAdjust(): void {
  editing.value = null
  adjustError.value = null
}

async function submitAdjust(): Promise<void> {
  if (editing.value == null) {
    return
  }
  if (adjustReason.value.trim() === '') {
    adjustError.value = '必须填写修正原因'
    return
  }
  saving.value = true
  adjustError.value = null
  try {
    await energyApi.adjustSettlement(editing.value.id, adjustUsage.value, adjustReason.value)
    successMessage.value = `${editing.value.statDate} 已修正，维度汇总已重新计算`
    closeAdjust()
    await loadSettlements()
  } catch (error) {
    adjustError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

function formatValue(value: number): string {
  return (Math.round(value * 100) / 100).toString()
}

function formatRatio(value: number): string {
  return `${Math.round(value * 100)}%`
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}

function today(): string {
  return localDate(new Date())
}

function defaultFrom(): string {
  const date = new Date()
  date.setDate(date.getDate() - 29)
  return localDate(date)
}

function localDate(date: Date): string {
  const year = date.getFullYear()
  const month = `${date.getMonth() + 1}`.padStart(2, '0')
  const day = `${date.getDate()}`.padStart(2, '0')
  return `${year}-${month}-${day}`
}
</script>

<style scoped>
.meter-topology {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.panel-hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.topology-grid {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
}

.panel {
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  padding: 12px;
}

.panel-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.meter-tree {
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 560px;
  overflow: auto;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.control {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.control select,
.control input {
  height: 28px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.primary,
.ghost {
  height: 28px;
  padding: 0 14px;
  border-radius: 4px;
  font-size: 12px;
  cursor: pointer;
}

.primary {
  border: none;
  background: #2563eb;
  color: #ffffff;
}

.ghost {
  border: 1px solid var(--bms-border);
  background: var(--bms-bg);
  color: var(--bms-text);
}

.primary:disabled,
.ghost:disabled {
  opacity: 0.6;
  cursor: default;
}

.page-error {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 13px;
}

.page-success {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid #bbf7d0;
  border-radius: 4px;
  background: #f0fdf4;
  color: #047857;
  font-size: 13px;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--bms-border);
  text-align: left;
}

.data-table th {
  font-weight: 600;
  color: var(--bms-text-secondary);
  font-size: 12px;
}

.data-table td.empty {
  text-align: center;
  color: var(--bms-text-secondary);
}

.adjust-note {
  font-size: 12px;
  color: #b45309;
}

.link {
  border: none;
  background: none;
  padding: 0;
  color: #2563eb;
  font-size: 12px;
  cursor: pointer;
}

.empty {
  padding: 8px;
  text-align: center;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.dialog-mask {
  position: fixed;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(15, 23, 42, 0.35);
  z-index: 20;
}

.dialog {
  width: 380px;
  padding: 16px;
  border-radius: 8px;
  background: var(--bms-bg);
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.2);
}

.dialog-title {
  margin: 0 0 8px;
  font-size: 14px;
  font-weight: 600;
}

.dialog-hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.dialog-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.dialog-field input,
.dialog-field textarea {
  padding: 6px 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  font-family: inherit;
  font-size: 13px;
  color: var(--bms-text);
}

.dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}
</style>
