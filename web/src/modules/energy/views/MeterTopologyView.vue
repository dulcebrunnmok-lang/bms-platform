<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">计量拓扑与日结算</h2>
        <p class="page-subtitle">只能修正日结算结果，不能修改原始读数；修正必须填写原因</p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="loadTree()">刷新</el-button>
      </div>
    </header>

    <div class="topology-grid">
      <aside class="panel tree-panel">
        <header class="panel-head">
          <h3 class="panel-title">计量拓扑</h3>
          <span class="panel-hint">{{ meters.length }} 块表</span>
        </header>
        <div class="panel-body tree-body">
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
        </div>
      </aside>

      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">日结算</h3>
          <span class="panel-hint">
            {{
              selectedMeter == null
                ? '未选择计量表'
                : `当前表：${selectedMeter.name}（${selectedMeter.code}）`
            }}
          </span>
        </header>
        <div class="panel-body settle-body">
          <div class="filter-bar">
            <span class="filter-item">开始</span>
            <el-date-picker
              v-model="fromDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="开始日期"
              :clearable="false"
              style="width: 150px"
            />
            <span class="filter-item">结束</span>
            <el-date-picker
              v-model="toDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="结束日期"
              :clearable="false"
              style="width: 150px"
            />
            <span class="filter-item">质量</span>
            <el-select v-model="qualityFilter" style="width: 130px">
              <el-option label="全部" value="" />
              <el-option label="完整" value="COMPLETE" />
              <el-option label="估算" value="ESTIMATED" />
              <el-option label="人工" value="MANUAL" />
              <el-option label="不完整" value="INCOMPLETE" />
            </el-select>
            <el-button type="primary" :loading="loading" @click="loadSettlements()">查询</el-button>
          </div>

          <el-alert
            v-if="errorMessage != null"
            :title="errorMessage"
            type="error"
            :closable="false"
            show-icon
          />
          <el-alert
            v-if="successMessage != null"
            :title="successMessage"
            type="success"
            :closable="false"
            show-icon
          />

          <el-table
            v-loading="loading"
            :data="settlements"
            size="small"
            border
            empty-text="暂无日结算数据"
          >
            <el-table-column prop="statDate" label="日期" width="120" />
            <el-table-column
              :label="`用量（${selectedMeter?.unit ?? ''}）`"
              min-width="140"
              align="right"
            >
              <template #default="{ row }">
                <span class="num">{{ formatValue(row.usage) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="质量" width="90">
              <template #default="{ row }">
                <QualityTag :quality="row.quality" />
              </template>
            </el-table-column>
            <el-table-column label="有效比例" width="100" align="right">
              <template #default="{ row }">
                <span class="num">{{ formatRatio(row.validRatio) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="版本" width="80">
              <template #default="{ row }">
                <span class="mono">v{{ row.calcVersion }}</span>
              </template>
            </el-table-column>
            <el-table-column label="修正" min-width="200">
              <template #default="{ row }">
                <span v-if="row.adjusted" class="adjust-note">
                  {{ row.adjustReason ?? '已修正' }}
                </span>
                <span v-else class="empty-inline">—</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAdjust(row)">修正</el-button>
              </template>
            </el-table-column>
          </el-table>
          <p v-if="total > settlements.length" class="panel-hint">
            共 {{ total }} 条，仅显示前 {{ settlements.length }} 条
          </p>
        </div>
      </section>
    </div>

    <el-dialog v-model="adjustDialog" title="修正日结算" width="420px">
      <p v-if="editing != null" class="dialog-hint">
        {{ editing.statDate }}，原用量 {{ formatValue(editing.usage) }}，修正后质量变为“人工”。
      </p>
      <el-form label-width="96px">
        <el-form-item label="修正后用量">
          <el-input-number v-model="adjustUsage" :min="0" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item label="修正原因">
          <el-input
            v-model.trim="adjustReason"
            type="textarea"
            :rows="3"
            placeholder="必填，说明修正依据"
          />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="adjustError != null"
        :title="adjustError"
        type="error"
        :closable="false"
        show-icon
      />
      <template #footer>
        <el-button @click="closeAdjust">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitAdjust">确认修正</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'

import {
  energyApi,
  type EnergyMeter,
  type EnergyMeterNode,
  type EnergySettlement,
} from '@/api/energy'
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
      quality:
        qualityFilter.value === ''
          ? undefined
          : (qualityFilter.value as EnergySettlement['quality']),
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

const adjustDialog = computed<boolean>({
  get: () => editing.value != null,
  set: (visible) => {
    if (!visible) {
      closeAdjust()
    }
  },
})

async function submitAdjust(): Promise<void> {
  if (editing.value == null) {
    return
  }
  if (!Number.isFinite(adjustUsage.value)) {
    adjustError.value = '请填写修正后用量'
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
.topology-grid {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.tree-panel {
  min-height: 560px;
}

.tree-body {
  max-height: 640px;
  overflow: auto;
}

.meter-tree {
  margin: 0;
  padding: 0;
  list-style: none;
}

.settle-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.num {
  font-variant-numeric: tabular-nums;
}

.adjust-note {
  font-size: 12px;
  color: var(--bms-warning);
}

.dialog-hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}
</style>
