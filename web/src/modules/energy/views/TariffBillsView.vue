<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">费率与账单</h2>
        <p class="page-subtitle">按能源类型维护单价；账单 = 计费表当月日结算用量 × 当月生效单价</p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="refreshAll">刷新</el-button>
        <el-button v-if="canWrite" type="primary" @click="openCreate">新增费率</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">费率记录</div>
        <div class="stat-value">{{ tariffs.length }}<span class="stat-unit">条</span></div>
        <p class="stat-note">覆盖 {{ coveredTypeCount }} / {{ ENERGY_TYPES.length }} 种能源</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">当月计费表</div>
        <div class="stat-value">{{ billRows.length }}<span class="stat-unit">块</span></div>
        <p class="stat-note">
          {{ month }}
          <template v-if="billEnergy !== ''">· 筛选后 {{ filteredBillRows.length }} 块</template>
        </p>
      </li>
      <li class="stat-card">
        <div class="stat-label">当月账单金额</div>
        <div class="stat-value">
          {{ formatMoney(totalAmount) }}<span class="stat-unit">元</span>
        </div>
        <p class="stat-note">缺失费率的表不计入金额合计</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">缺失费率</div>
        <div class="stat-value">{{ missingCount }}<span class="stat-unit">块</span></div>
        <p class="stat-note">
          {{ missingCount > 0 ? '补齐费率后重新查询账单' : '全部计费表已匹配当月费率' }}
        </p>
      </li>
    </ul>

    <div class="tariff-grid">
      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">费率配置</h3>
          <div class="panel-toolbar">
            <el-select v-model="tariffEnergy" size="small" style="width: 110px">
              <el-option label="全部能源" value="" />
              <el-option
                v-for="item in ENERGY_TYPES"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
            <span class="panel-hint">{{ filteredTariffs.length }} 条</span>
          </div>
        </header>
        <div class="panel-body">
          <el-table
            v-loading="loading"
            :data="filteredTariffs"
            size="small"
            border
            empty-text="尚未配置费率"
          >
            <el-table-column label="能源类型" width="110">
              <template #default="{ row }">{{ energyLabel(row.energyType) }}</template>
            </el-table-column>
            <el-table-column label="单价" width="150" align="right">
              <template #default="{ row }">
                <span class="num">{{ formatMoney(row.price) }} {{ row.currency }}</span>
              </template>
            </el-table-column>
            <el-table-column label="生效时间" min-width="150">
              <template #default="{ row }">{{ formatTime(row.effectiveFrom) }}</template>
            </el-table-column>
            <el-table-column label="失效时间" min-width="150">
              <template #default="{ row }">
                {{ row.effectiveTo == null ? '长期有效' : formatTime(row.effectiveTo) }}
              </template>
            </el-table-column>
            <el-table-column prop="note" label="备注" min-width="140" />
            <el-table-column v-if="canWrite" label="操作" width="80" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEdit(row)">调整</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">月度账单</h3>
          <div class="panel-toolbar">
            <span class="panel-hint">
              {{ bill == null ? '选择月份后查询' : `${filteredBillRows.length} 块计费表` }}
            </span>
            <el-button
              link
              type="primary"
              :disabled="filteredBillRows.length === 0"
              @click="exportBill"
            >
              导出账单
            </el-button>
          </div>
        </header>
        <div class="panel-body bill-body">
          <div class="filter-bar">
            <span class="filter-item">月份</span>
            <el-date-picker
              v-model="month"
              type="month"
              value-format="YYYY-MM"
              :clearable="false"
              style="width: 140px"
            />
            <span class="filter-item">能源</span>
            <el-select v-model="billEnergy" style="width: 110px">
              <el-option label="全部能源" value="" />
              <el-option
                v-for="item in ENERGY_TYPES"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
            <el-button type="primary" :loading="billLoading" @click="loadBill">查询</el-button>
          </div>

          <el-alert
            v-if="errorMessage != null"
            :title="errorMessage"
            type="error"
            :closable="false"
            show-icon
          />
          <el-alert
            v-if="bill != null && bill.missingTariffMeters.length > 0"
            :title="`以下计费表当月没有生效费率：${bill.missingTariffMeters.join('、')}`"
            type="warning"
            :closable="false"
            show-icon
          />

          <el-empty
            v-if="bill == null && !billLoading"
            :image-size="72"
            description="选择月份后点击“查询”查看月度账单"
          />
          <el-table
            v-loading="billLoading"
            :data="filteredBillRows"
            size="small"
            border
            :empty-text="bill == null ? '尚未查询账单' : '当前筛选下没有计费表'"
          >
            <el-table-column prop="code" label="表编号" width="140" />
            <el-table-column prop="name" label="名称" min-width="160" />
            <el-table-column label="能源" width="90">
              <template #default="{ row }">{{ energyLabel(row.energyType) }}</template>
            </el-table-column>
            <el-table-column label="用量" width="130" align="right">
              <template #default="{ row }">
                <span class="num">{{ formatMoney(row.usage) }} {{ row.unit }}</span>
              </template>
            </el-table-column>
            <el-table-column label="单价" width="110" align="right">
              <template #default="{ row }">
                <span class="num">{{ row.price == null ? '未配置' : formatMoney(row.price) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="金额（元）" width="130" align="right">
              <template #default="{ row }">
                <span class="num">{{ row.amount == null ? '—' : formatMoney(row.amount) }}</span>
              </template>
            </el-table-column>
          </el-table>

          <div v-if="filteredTotals.length > 0" class="totals">
            <span v-for="total in filteredTotals" :key="total.energyType" class="total-item">
              <span class="total-label">{{ energyLabel(total.energyType) }}合计</span>
              <span class="total-value">
                {{ formatMoney(total.usage) }} {{ total.unit }} · {{ formatMoney(total.amount) }} 元
              </span>
            </span>
          </div>
        </div>
      </section>
    </div>

    <el-dialog v-model="dialog" :title="editing == null ? '新增费率' : '调整费率'" width="480px">
      <el-form label-width="96px">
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
        <el-form-item label="单价" required>
          <el-input-number v-model="draft.price" :min="0" :precision="4" style="width: 100%" />
        </el-form-item>
        <el-form-item label="币种">
          <el-input v-model.trim="draft.currency" />
        </el-form-item>
        <el-form-item label="生效时间" required>
          <el-date-picker
            v-model="draft.effectiveFrom"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ssZ"
            placeholder="选择生效时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="失效时间">
          <el-date-picker
            v-model="draft.effectiveTo"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ssZ"
            placeholder="留空表示长期有效"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model.trim="draft.note" placeholder="如 2026 年居民电价" />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="dialogError != null"
        :title="dialogError"
        type="error"
        :closable="false"
        show-icon
      />
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitTariff">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import {
  energyApi,
  type EnergyBill,
  type EnergyBillRow,
  type EnergyBillTotal,
  type EnergyTariff,
  type EnergyTariffDraft,
  type EnergyType,
} from '@/api/energy'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const ENERGY_TYPES = [
  { value: 'ELEC', label: '电' },
  { value: 'WATER', label: '水' },
  { value: 'GAS', label: '燃气' },
  { value: 'COOLING', label: '冷量' },
  { value: 'HEATING', label: '热量' },
  { value: 'STEAM', label: '蒸汽' },
] as const

const canWrite = computed(() => auth.hasPermission('nrg:tariff:write'))

const loading = ref(false)

const billLoading = ref(false)

const saving = ref(false)

const errorMessage = ref<string | null>(null)

const dialogError = ref<string | null>(null)

const tariffs = ref<EnergyTariff[]>([])

const bill = ref<EnergyBill | null>(null)

const tariffEnergy = ref<EnergyType | ''>('')

const billEnergy = ref<EnergyType | ''>('')

const month = ref(currentMonth())

const dialog = ref(false)

const editing = ref<EnergyTariff | null>(null)

const draft = ref<EnergyTariffDraft>(emptyDraft())

const filteredTariffs = computed<EnergyTariff[]>(() =>
  tariffEnergy.value === ''
    ? tariffs.value
    : tariffs.value.filter((item) => item.energyType === tariffEnergy.value),
)

const billRows = computed<EnergyBillRow[]>(() => bill.value?.rows ?? [])

const filteredBillRows = computed<EnergyBillRow[]>(() =>
  billEnergy.value === ''
    ? billRows.value
    : billRows.value.filter((item) => item.energyType === billEnergy.value),
)

const filteredTotals = computed<EnergyBillTotal[]>(() => {
  const totals = bill.value?.totals ?? []
  return billEnergy.value === ''
    ? totals
    : totals.filter((item) => item.energyType === billEnergy.value)
})

const coveredTypeCount = computed(() => new Set(tariffs.value.map((item) => item.energyType)).size)

const missingCount = computed(() => bill.value?.missingTariffMeters.length ?? 0)

const totalAmount = computed(() =>
  filteredBillRows.value.reduce((sum, row) => sum + (row.amount ?? 0), 0),
)

onMounted(() => {
  void refreshAll()
})

async function refreshAll(): Promise<void> {
  await Promise.all([loadTariffs(), loadBill()])
}

async function loadTariffs(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    tariffs.value = await energyApi.tariffs()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadBill(): Promise<void> {
  billLoading.value = true
  errorMessage.value = null
  try {
    bill.value = await energyApi.bill(month.value)
  } catch (error) {
    errorMessage.value = toMessage(error)
    bill.value = null
  } finally {
    billLoading.value = false
  }
}

function openCreate(): void {
  editing.value = null
  draft.value = emptyDraft()
  dialogError.value = null
  dialog.value = true
}

function openEdit(tariff: EnergyTariff): void {
  editing.value = tariff
  draft.value = {
    energyType: tariff.energyType,
    price: tariff.price,
    currency: tariff.currency,
    effectiveFrom: tariff.effectiveFrom,
    effectiveTo: tariff.effectiveTo ?? null,
    note: tariff.note ?? null,
  }
  dialogError.value = null
  dialog.value = true
}

async function submitTariff(): Promise<void> {
  const value = draft.value
  if (!Number.isFinite(value.price) || value.price < 0) {
    dialogError.value = '单价必须大于等于 0'
    return
  }
  if (value.effectiveFrom.trim() === '') {
    dialogError.value = '请选择生效时间'
    return
  }
  saving.value = true
  dialogError.value = null
  try {
    if (editing.value == null) {
      await energyApi.createTariff(value)
      ElMessage.success('费率已新增')
    } else {
      await energyApi.updateTariff(editing.value.id, value)
      ElMessage.success('费率已调整')
    }
    dialog.value = false
    await refreshAll()
  } catch (error) {
    dialogError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

/** 导出当前筛选下的账单明细，金额保留两位小数便于财务核对。 */
function exportBill(): void {
  if (filteredBillRows.value.length === 0) {
    return
  }
  const header = ['表编号', '名称', '能源', '用量单位', '用量', '单价', '金额（元）']
  const rows = filteredBillRows.value.map((row) => [
    row.code,
    row.name,
    energyLabel(row.energyType),
    row.unit,
    row.usage.toFixed(2),
    row.price == null ? '' : row.price.toFixed(4),
    row.amount == null ? '' : row.amount.toFixed(2),
  ])
  const csv = [header, ...rows]
    .map((row) => row.map((cell) => `"${String(cell).replaceAll('"', '""')}"`).join(','))
    .join('\r\n')
  const blob = new Blob([`\ufeff${csv}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `bill-${month.value}${billEnergy.value === '' ? '' : `-${billEnergy.value}`}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

function emptyDraft(): EnergyTariffDraft {
  return {
    energyType: 'ELEC',
    price: 0,
    currency: 'CNY',
    effectiveFrom: isoOffsetNow(),
    effectiveTo: null,
    note: null,
  }
}

function energyLabel(energyType: string): string {
  const found = ENERGY_TYPES.find((item) => item.value === energyType)
  return found?.label ?? energyType
}

function formatMoney(value: number): string {
  return (Math.round(value * 100) / 100).toLocaleString('zh-CN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })
}

function formatTime(value: string): string {
  return value.replace('T', ' ').slice(0, 16)
}

function currentMonth(): string {
  const date = new Date()
  return `${date.getFullYear()}-${`${date.getMonth() + 1}`.padStart(2, '0')}`
}

function isoOffsetNow(): string {
  const date = new Date()
  const pad = (input: number): string => `${input}`.padStart(2, '0')
  const offset = -date.getTimezoneOffset()
  const sign = offset >= 0 ? '+' : '-'
  const abs = Math.abs(offset)
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}${sign}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.tariff-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr);
  gap: 16px;
  align-items: start;
}

.bill-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.num {
  font-variant-numeric: tabular-nums;
}

.totals {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--bms-bg-muted);
}

.total-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 13px;
}

.total-label {
  color: var(--bms-text-secondary);
}

.total-value {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

@media (max-width: 1200px) {
  .tariff-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
