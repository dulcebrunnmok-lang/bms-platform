<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">计量拓扑与日结算</h2>
        <p class="page-subtitle">只能修正日结算结果，不能修改原始读数；修正必须填写原因</p>
      </div>
      <div class="toolbar">
        <el-button v-if="canWrite" type="primary" @click="openCreateMeter">新建计量表</el-button>
        <el-button :loading="loading" @click="loadTree()">刷新</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">计量表总数</div>
        <div class="stat-value">{{ meters.length }}<span class="stat-unit">块</span></div>
        <p class="stat-note">物理 {{ physicalCount }} · 虚拟 {{ virtualCount }}</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">计费表</div>
        <div class="stat-value">{{ billingCount }}<span class="stat-unit">块</span></div>
        <p class="stat-note">计费表按当月日结算用量生成账单</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">本页用量合计</div>
        <div class="stat-value">
          {{ formatValue(pageUsage) }}<span class="stat-unit">{{ selectedMeter?.unit ?? '' }}</span>
        </div>
        <p class="stat-note">共 {{ settlements.length }} 天记录 · 修正 {{ adjustedCount }} 条</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">质量待关注</div>
        <div class="stat-value">{{ attentionCount }}<span class="stat-unit">天</span></div>
        <p class="stat-note">估算 {{ estimatedCount }} · 不完整 {{ incompleteCount }}</p>
      </li>
    </ul>

    <div class="topology-grid">
      <aside class="panel tree-panel">
        <header class="panel-head">
          <h3 class="panel-title">计量拓扑</h3>
          <span class="panel-hint">{{ meters.length }} 块表</span>
        </header>
        <div class="panel-body tree-body">
          <el-input v-model.trim="keyword" placeholder="搜索表名称或编号" clearable size="small" />
          <ul v-if="filteredTree.length > 0" class="meter-tree">
            <MeterTreeNode
              v-for="node in filteredTree"
              :key="node.meter.id"
              :node="node"
              :selected-id="selectedMeterId"
              :depth="0"
              @select="selectMeter"
            />
          </ul>
          <p v-else-if="keyword !== ''" class="empty">没有匹配“{{ keyword }}”的计量表</p>
          <p v-else class="empty">暂无计量表</p>

          <dl v-if="selectedMeter != null" class="meter-meta">
            <div class="meta-row">
              <dt>编号</dt>
              <dd class="mono">{{ selectedMeter.code }}</dd>
            </div>
            <div class="meta-row">
              <dt>类型</dt>
              <dd>
                {{
                  selectedMeter.meterKind === 'VIRTUAL' ? '虚拟表（公式）' : '物理表（绑定点位）'
                }}
              </dd>
            </div>
            <div class="meta-row">
              <dt>能源</dt>
              <dd>{{ energyLabel(selectedMeter.energyType) }} · {{ selectedMeter.unit }}</dd>
            </div>
            <div class="meta-row">
              <dt>分项</dt>
              <dd>{{ categoryName(selectedMeter.categoryCode) }}</dd>
            </div>
            <div class="meta-row">
              <dt>上级表</dt>
              <dd>{{ parentName(selectedMeter.parentId) }}</dd>
            </div>
            <div class="meta-row">
              <dt>计费 / 损耗阈值</dt>
              <dd>
                {{ selectedMeter.isBilling ? '计入账单' : '不计费' }} ·
                {{
                  selectedMeter.lossThresholdPct == null
                    ? '未设阈值'
                    : `${selectedMeter.lossThresholdPct}%`
                }}
              </dd>
            </div>
            <div class="meta-row">
              <dt>状态</dt>
              <dd>
                <el-tag
                  :type="selectedMeter.enabled ? 'success' : 'info'"
                  size="small"
                  effect="plain"
                >
                  {{ selectedMeter.enabled ? '启用' : '停用' }}
                </el-tag>
                <span class="mono meta-version">v{{ selectedMeter.version }}</span>
              </dd>
            </div>
          </dl>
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
            <el-select v-model="qualityFilter" style="width: 130px" @change="searchSettlements">
              <el-option label="全部" value="" />
              <el-option label="完整" value="COMPLETE" />
              <el-option label="估算" value="ESTIMATED" />
              <el-option label="人工" value="MANUAL" />
              <el-option label="不完整" value="INCOMPLETE" />
            </el-select>
            <el-button type="primary" :loading="loading" @click="searchSettlements">查询</el-button>
            <el-button v-if="canWrite && selectedMeter != null" @click="openEditMeter">
              编辑表
            </el-button>
            <el-button v-if="canWrite && selectedMeter != null" @click="openRatios">倍率</el-button>
            <el-button
              v-if="canRecalc"
              :loading="recalculating"
              :disabled="selectedMeter == null"
              @click="recalculate"
            >
              重算本期
            </el-button>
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
            <el-table-column v-if="canAdjust" label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAdjust(row)">修正</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination
            v-if="total > 0"
            v-model:current-page="page"
            v-model:page-size="pageSize"
            class="settle-pager"
            :total="total"
            :page-sizes="[20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            small
            background
            @current-change="loadSettlements()"
            @size-change="onPageSizeChange"
          />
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

    <el-dialog
      v-model="meterDialog"
      :title="editingMeter == null ? '新建计量表' : '编辑计量表'"
      width="560px"
    >
      <el-form label-width="104px">
        <el-form-item label="编号" required>
          <el-input
            v-model.trim="draft.code"
            placeholder="如 M-EM1-D"
            :disabled="editingMeter != null"
          />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model.trim="draft.name" placeholder="如 1# 应急照明回路" />
        </el-form-item>
        <el-form-item label="表类型">
          <el-select v-model="draft.meterKind" style="width: 100%">
            <el-option label="物理表（绑定点位）" value="PHYSICAL" />
            <el-option label="虚拟表（公式计算）" value="VIRTUAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="能源类型">
          <el-select v-model="draft.energyType" style="width: 100%">
            <el-option
              v-for="item in ENERGY_TYPES"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model.trim="draft.unit" />
        </el-form-item>
        <el-form-item v-if="draft.meterKind === 'PHYSICAL'" label="累加点位" required>
          <el-select
            v-model="draft.pointId"
            filterable
            clearable
            style="width: 100%"
            placeholder="仅显示累加值（ACCUM）点位"
          >
            <el-option
              v-for="point in accumPoints"
              :key="point.id"
              :label="`${point.name}（${point.code}）`"
              :value="point.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="计算公式" required>
          <el-input
            v-model.trim="draft.formula"
            placeholder="引用其它表编号，如 ${M-EM1-A}+${M-EM1-B}"
          />
        </el-form-item>
        <el-form-item label="上级表">
          <el-select
            v-model="draft.parentId"
            clearable
            style="width: 100%"
            placeholder="不选表示顶层表"
          >
            <el-option
              v-for="meter in parentOptions"
              :key="meter.id"
              :label="`${meter.name}（${meter.code}）`"
              :value="meter.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="分项编码">
          <el-select
            v-model="draft.categoryCode"
            clearable
            style="width: 100%"
            placeholder="用于分项占比统计"
          >
            <el-option
              v-for="category in categories"
              :key="category.code"
              :label="`${category.name}（${category.code}）`"
              :value="category.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="计入账单">
          <el-switch v-model="draft.isBilling" />
        </el-form-item>
        <el-form-item label="损耗阈值 %">
          <el-input-number
            v-model="draft.lossThresholdPct"
            :min="0"
            :max="100"
            :precision="2"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="draft.enabled" />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="meterError != null"
        :title="meterError"
        type="error"
        :closable="false"
        show-icon
      />
      <template #footer>
        <el-button @click="meterDialog = false">取消</el-button>
        <el-button type="primary" :loading="meterSaving" @click="submitMeter">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="ratioDialog" title="倍率历史" width="640px">
      <p class="dialog-hint">倍率只增不改：新增记录后，原记录自动截止到新记录生效前一天。</p>
      <el-table :data="ratios" size="small" border empty-text="暂无倍率记录">
        <el-table-column label="生效时间" min-width="150">
          <template #default="{ row }">{{ formatTime(row.effectiveFrom) }}</template>
        </el-table-column>
        <el-table-column prop="ctRatio" label="CT" width="70" />
        <el-table-column prop="ptRatio" label="PT" width="70" />
        <el-table-column prop="multiplier" label="倍率" width="80" />
        <el-table-column prop="reason" label="原因" min-width="140" />
      </el-table>
      <el-form label-width="96px" class="ratio-form">
        <el-form-item label="CT 变比">
          <el-input-number
            v-model="ratioDraft.ctRatio"
            :min="0"
            :precision="2"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="PT 变比">
          <el-input-number
            v-model="ratioDraft.ptRatio"
            :min="0"
            :precision="2"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="倍率" required>
          <el-input-number
            v-model="ratioDraft.multiplier"
            :min="0"
            :precision="4"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="生效时间" required>
          <el-date-picker
            v-model="ratioDraft.effectiveFrom"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ssZ"
            placeholder="选择生效时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="原因" required>
          <el-input v-model.trim="ratioDraft.reason" placeholder="如 CT 更换为 75/5" />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="ratioError != null"
        :title="ratioError"
        type="error"
        :closable="false"
        show-icon
      />
      <template #footer>
        <el-button @click="ratioDialog = false">关闭</el-button>
        <el-button type="primary" :loading="ratioSaving" @click="submitRatio">新增倍率</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { assetApi, type Point } from '@/api/assets'
import {
  energyApi,
  type EnergyCategory,
  type EnergyMeter,
  type EnergyMeterDraft,
  type EnergyMeterNode,
  type EnergyMeterRatio,
  type EnergyMeterRatioDraft,
  type EnergySettlement,
} from '@/api/energy'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

import MeterTreeNode from '../components/MeterTreeNode.vue'
import QualityTag from '../components/QualityTag.vue'

const auth = useAuthStore()

const ENERGY_TYPES = [
  { value: 'ELEC', label: '电' },
  { value: 'WATER', label: '水' },
  { value: 'GAS', label: '燃气' },
  { value: 'COOLING', label: '冷量' },
  { value: 'HEATING', label: '热量' },
  { value: 'STEAM', label: '蒸汽' },
] as const

const tree = ref<EnergyMeterNode[]>([])

const selectedMeterId = ref<string | null>(null)

const keyword = ref('')

const fromDate = ref(defaultFrom())

const toDate = ref(today())

const qualityFilter = ref('')

const settlements = ref<EnergySettlement[]>([])

const total = ref(0)

const page = ref(1)

const pageSize = ref(50)

const loading = ref(false)

const saving = ref(false)

const errorMessage = ref<string | null>(null)

const successMessage = ref<string | null>(null)

const editing = ref<EnergySettlement | null>(null)

const adjustUsage = ref(0)

const adjustReason = ref('')

const adjustError = ref<string | null>(null)

const canWrite = computed(() => auth.hasPermission('nrg:meter:write'))

const canAdjust = computed(() => auth.hasPermission('nrg:settlement:adjust'))

const canRecalc = computed(() => auth.hasPermission('nrg:summary:recalc'))

const recalculating = ref(false)

const meterDialog = ref(false)

const meterSaving = ref(false)

const meterError = ref<string | null>(null)

const editingMeter = ref<EnergyMeter | null>(null)

const draft = ref<EnergyMeterDraft>(emptyDraft())

const points = ref<Point[]>([])

const categories = ref<EnergyCategory[]>([])

const ratioDialog = ref(false)

const ratioSaving = ref(false)

const ratioError = ref<string | null>(null)

const ratios = ref<EnergyMeterRatio[]>([])

const ratioDraft = ref<EnergyMeterRatioDraft>(emptyRatioDraft())

const accumPoints = computed(() => points.value.filter((point) => point.valueType === 'ACCUM'))

/** 上级表候选：排除自身，避免把表挂到自己下面。 */
const parentOptions = computed(() =>
  meters.value.filter((meter) => meter.id !== editingMeter.value?.id),
)

const meters = computed(() => flatten(tree.value))

const selectedMeter = computed<EnergyMeter | null>(() => {
  const found = meters.value.find((meter) => meter.id === selectedMeterId.value)
  return found ?? null
})

/** 拓扑检索：命中节点保留，并保留其命中子节点所在的父级链路。 */
const filteredTree = computed<EnergyMeterNode[]>(() => filterNodes(tree.value, keyword.value))

const physicalCount = computed(
  () => meters.value.filter((meter) => meter.meterKind === 'PHYSICAL').length,
)

const virtualCount = computed(() => meters.value.length - physicalCount.value)

const billingCount = computed(() => meters.value.filter((meter) => meter.isBilling).length)

const pageUsage = computed(() =>
  round(settlements.value.reduce((sum, item) => sum + item.usage, 0)),
)

const adjustedCount = computed(() => settlements.value.filter((item) => item.adjusted).length)

const estimatedCount = computed(
  () => settlements.value.filter((item) => item.quality === 'ESTIMATED').length,
)

const incompleteCount = computed(
  () => settlements.value.filter((item) => item.quality === 'INCOMPLETE').length,
)

const attentionCount = computed(() => estimatedCount.value + incompleteCount.value)

function filterNodes(nodes: EnergyMeterNode[], text: string): EnergyMeterNode[] {
  const needle = text.trim().toLowerCase()
  if (needle === '') {
    return nodes
  }
  const result: EnergyMeterNode[] = []
  for (const node of nodes) {
    const children = filterNodes(node.children, needle)
    const hit = `${node.meter.name} ${node.meter.code}`.toLowerCase().includes(needle)
    if (hit || children.length > 0) {
      result.push({ meter: node.meter, children: hit ? node.children : children })
    }
  }
  return result
}

onMounted(() => {
  void loadTree()
  void loadCategories()
})

watch(
  () => auth.activeProjectId,
  () => {
    tree.value = []
    settlements.value = []
    selectedMeterId.value = null
    keyword.value = ''
    page.value = 1
    successMessage.value = null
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
  page.value = 1
  await loadSettlements()
}

async function loadSettlements(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const result = await energyApi.settlements({
      meterId: selectedMeterId.value ?? undefined,
      from: fromDate.value,
      to: toDate.value,
      quality:
        qualityFilter.value === ''
          ? undefined
          : (qualityFilter.value as EnergySettlement['quality']),
      page: page.value,
      size: pageSize.value,
    })
    settlements.value = result.items
    total.value = result.total
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function onPageSizeChange(): void {
  page.value = 1
  void loadSettlements()
}

/** 筛选条件变化后从第一页重新查询。 */
function searchSettlements(): void {
  page.value = 1
  void loadSettlements()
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

async function recalculate(): Promise<void> {
  const meter = selectedMeter.value
  if (meter == null) {
    return
  }
  try {
    await ElMessageBox.confirm(
      `将按原始读数重算「${meter.name}」在 ${fromDate.value} 至 ${toDate.value} 的日结算，人工修正会被覆盖。`,
      '重算日结算',
      { type: 'warning', confirmButtonText: '确认重算', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  recalculating.value = true
  errorMessage.value = null
  try {
    const task = await energyApi.recalculate({
      meterIds: [meter.id],
      from: fromDate.value,
      to: toDate.value,
    })
    successMessage.value = `重算任务已提交（${task.taskId}），完成后刷新即可看到结果`
    await loadSettlements()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    recalculating.value = false
  }
}

function openCreateMeter(): void {
  editingMeter.value = null
  draft.value = emptyDraft()
  meterError.value = null
  meterDialog.value = true
  void ensurePoints()
}

function openEditMeter(): void {
  const meter = selectedMeter.value
  if (meter == null) {
    return
  }
  editingMeter.value = meter
  draft.value = {
    code: meter.code,
    name: meter.name,
    meterKind: meter.meterKind,
    pointId: meter.pointId ?? null,
    formula: meter.formula ?? null,
    energyType: meter.energyType,
    unit: meter.unit,
    parentId: meter.parentId ?? null,
    categoryCode: meter.categoryCode ?? null,
    isBilling: meter.isBilling,
    rolloverValue: meter.rolloverValue ?? null,
    maxHourlyUsage: meter.maxHourlyUsage ?? null,
    lossThresholdPct: meter.lossThresholdPct ?? null,
    enabled: meter.enabled,
    version: meter.version,
  }
  meterError.value = null
  meterDialog.value = true
  void ensurePoints()
}

async function submitMeter(): Promise<void> {
  const value = cleanDraft(draft.value)
  if (value.code.trim() === '' || value.name.trim() === '') {
    meterError.value = '编号与名称必填'
    return
  }
  if (value.meterKind === 'PHYSICAL' && value.pointId == null) {
    meterError.value = '物理表必须绑定一个累加点位'
    return
  }
  if (value.meterKind === 'VIRTUAL' && (value.formula ?? '').trim() === '') {
    meterError.value = '虚拟表必须填写计算公式'
    return
  }
  meterSaving.value = true
  meterError.value = null
  try {
    if (editingMeter.value == null) {
      const created = await energyApi.createMeter(value)
      ElMessage.success(`计量表「${created.name}」已建档`)
      meterDialog.value = false
      await loadTree()
      selectedMeterId.value = created.id
      await loadSettlements()
    } else {
      await energyApi.updateMeter(editingMeter.value.id, value)
      ElMessage.success('计量表已更新')
      meterDialog.value = false
      await loadTree()
    }
  } catch (error) {
    meterError.value = toMessage(error)
  } finally {
    meterSaving.value = false
  }
}

async function openRatios(): Promise<void> {
  const meter = selectedMeter.value
  if (meter == null) {
    return
  }
  ratioDraft.value = emptyRatioDraft()
  ratioError.value = null
  ratioDialog.value = true
  await loadRatios(meter.id)
}

async function loadRatios(meterId: string): Promise<void> {
  try {
    ratios.value = await energyApi.meterRatios(meterId)
  } catch (error) {
    ratioError.value = toMessage(error)
  }
}

async function submitRatio(): Promise<void> {
  const meter = selectedMeter.value
  if (meter == null) {
    return
  }
  const value = ratioDraft.value
  if (!Number.isFinite(value.multiplier) || value.multiplier <= 0) {
    ratioError.value = '倍率必须大于 0'
    return
  }
  if (value.effectiveFrom.trim() === '') {
    ratioError.value = '请选择生效时间'
    return
  }
  if (value.reason.trim() === '') {
    ratioError.value = '必须填写倍率变更原因'
    return
  }
  ratioSaving.value = true
  ratioError.value = null
  try {
    await energyApi.addMeterRatio(meter.id, value)
    ElMessage.success('倍率记录已新增')
    ratioDraft.value = emptyRatioDraft()
    await loadRatios(meter.id)
  } catch (error) {
    ratioError.value = toMessage(error)
  } finally {
    ratioSaving.value = false
  }
}

async function loadCategories(): Promise<void> {
  try {
    categories.value = await energyApi.categories()
  } catch {
    categories.value = []
  }
}

async function ensurePoints(): Promise<void> {
  if (points.value.length > 0) {
    return
  }
  try {
    points.value = (await assetApi.listPoints({ size: 500 })).items
  } catch (error) {
    meterError.value = toMessage(error)
  }
}

function cleanDraft(value: EnergyMeterDraft): EnergyMeterDraft {
  return {
    ...value,
    pointId: value.meterKind === 'PHYSICAL' ? (value.pointId ?? null) : null,
    formula: value.meterKind === 'VIRTUAL' ? (value.formula ?? null) : null,
    parentId: value.parentId === '' ? null : (value.parentId ?? null),
    categoryCode: value.categoryCode === '' ? null : (value.categoryCode ?? null),
    rolloverValue: value.rolloverValue ?? null,
    maxHourlyUsage: value.maxHourlyUsage ?? null,
  }
}

function emptyDraft(): EnergyMeterDraft {
  return {
    code: '',
    name: '',
    meterKind: 'PHYSICAL',
    pointId: null,
    formula: null,
    energyType: 'ELEC',
    unit: 'kWh',
    parentId: null,
    categoryCode: null,
    isBilling: true,
    lossThresholdPct: 5,
    enabled: true,
    version: null,
  }
}

function emptyRatioDraft(): EnergyMeterRatioDraft {
  return {
    ctRatio: null,
    ptRatio: null,
    multiplier: 1,
    effectiveFrom: isoOffsetNow(),
    reason: '',
  }
}

function formatTime(value: string): string {
  return value.replace('T', ' ').slice(0, 19)
}

/** 当前本地时间按 OffsetDateTime 形式输出（Element Plus 的 Z 占位符同格式）。 */
function isoOffsetNow(): string {
  const date = new Date()
  const pad = (input: number): string => `${input}`.padStart(2, '0')
  const offset = -date.getTimezoneOffset()
  const sign = offset >= 0 ? '+' : '-'
  const abs = Math.abs(offset)
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}${sign}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`
}

function energyLabel(energyType: string): string {
  return ENERGY_TYPES.find((item) => item.value === energyType)?.label ?? energyType
}

function categoryName(code: string | null | undefined): string {
  if (code == null || code === '') {
    return '未设置分项'
  }
  return categories.value.find((item) => item.code === code)?.name ?? code
}

function parentName(parentId: string | null | undefined): string {
  if (parentId == null || parentId === '') {
    return '顶层表'
  }
  return meters.value.find((meter) => meter.id === parentId)?.name ?? parentId
}

function round(value: number): number {
  return Math.round(value * 100) / 100
}

function formatValue(value: number): string {
  return round(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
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
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 640px;
  overflow: auto;
}

.meter-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 4px 0 0;
  padding-top: 10px;
  border-top: 1px dashed var(--bms-border);
}

.meta-row {
  display: flex;
  gap: 8px;
  font-size: 12px;
}

.meta-row dt {
  flex: 0 0 92px;
  color: var(--bms-text-secondary);
}

.meta-row dd {
  margin: 0;
  word-break: break-all;
}

.meta-version {
  margin-left: 8px;
}

.settle-pager {
  justify-content: flex-end;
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
