<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">控制设置</h2>
        <p class="page-subtitle">
          控制总开关、指令限流与 BACnet 优先级，保存后立即作用于手动控制、日程、场景与规则下发
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button
          v-if="canWrite"
          type="primary"
          :loading="saving"
          :disabled="!dirty"
          @click="save"
        >
          保存设置
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <el-alert
      v-if="form.enabled === false && loaded"
      title="控制总开关已关闭：手动控制、日程、场景与规则下发都会被拒绝，仅保留只读监控。"
      type="warning"
      :closable="false"
      show-icon
    />

    <div class="settings-grid">
      <section v-loading="loading" class="panel">
        <header class="panel-head">
          <h3 class="panel-title">安全与限流</h3>
          <span class="panel-hint">限流按项目维度生效</span>
        </header>
        <div class="panel-body">
          <el-form :model="form" label-width="150px">
            <el-form-item label="控制总开关">
              <el-switch v-model="form.enabled" active-text="允许下发" inactive-text="全部拒绝" />
            </el-form-item>
            <el-form-item label="每用户每分钟上限">
              <el-input-number
                v-model="form.maxCommandsPerUserPerMinute"
                :min="1"
                :max="1000"
                :controls="false"
                style="width: 160px"
              />
              <span class="unit-hint">条</span>
            </el-form-item>
            <el-form-item label="每项目每秒上限">
              <el-input-number
                v-model="form.maxCommandsPerProjectPerSecond"
                :min="1"
                :max="1000"
                :controls="false"
                style="width: 160px"
              />
              <span class="unit-hint">条</span>
            </el-form-item>
          </el-form>
        </div>
      </section>

      <section v-loading="loading" class="panel">
        <header class="panel-head">
          <h3 class="panel-title">BACnet 默认优先级</h3>
          <span class="panel-hint">数值越小优先级越高（1–16）</span>
        </header>
        <div class="panel-body">
          <el-form :model="form" label-width="150px">
            <el-form-item label="手动控制（UI）">
              <el-input-number
                v-model="form.defaultBacnetPriorityUi"
                :min="1"
                :max="16"
                :controls="false"
                style="width: 160px"
              />
            </el-form-item>
            <el-form-item label="日程">
              <el-input-number
                v-model="form.defaultBacnetPrioritySchedule"
                :min="1"
                :max="16"
                :controls="false"
                style="width: 160px"
              />
            </el-form-item>
            <el-form-item label="规则">
              <el-input-number
                v-model="form.defaultBacnetPriorityRule"
                :min="1"
                :max="16"
                :controls="false"
                style="width: 160px"
              />
            </el-form-item>
          </el-form>
        </div>
      </section>
    </div>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">最近指令记录</h3>
        <div class="panel-toolbar">
          <el-select v-model="statusFilter" clearable placeholder="状态" style="width: 130px">
            <el-option
              v-for="item in STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
          <el-button :loading="commandLoading" @click="loadCommands">刷新</el-button>
        </div>
      </header>
      <el-table
        v-loading="commandLoading"
        :data="commands"
        size="small"
        border
        empty-text="暂无控制指令记录"
      >
        <el-table-column label="下发时间" width="180">
          <template #default="{ row }">{{ formatTime(row.sentAt) }}</template>
        </el-table-column>
        <el-table-column label="点位" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ pointLabel(row.pointId) }}</template>
        </el-table-column>
        <el-table-column label="目标值" width="100">
          <template #default="{ row }">{{ targetText(row.targetValue) }}</template>
        </el-table-column>
        <el-table-column label="来源" width="100">
          <template #default="{ row }">{{ sourceLabel(row.source) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTone(row.status)">
              {{ statusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="回读值" width="100">
          <template #default="{ row }">{{ row.readbackValue ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="说明" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'timeout-text': row.status === 'TIMEOUT' }">
              {{ row.rejectReason ?? row.reason ?? '—' }}
            </span>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="commandTotal"
          :page-sizes="[20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="loadCommands"
          @size-change="onPageSizeChange"
        />
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, onMounted, reactive, ref, watch } from 'vue'

import { assetApi, type Point } from '@/api/assets'
import {
  controlApi,
  type ControlCommand,
  type ControlCommandStatus,
  type ControlSettings,
} from '@/api/control'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const STATUS_OPTIONS: { value: ControlCommandStatus; label: string }[] = [
  { value: 'PENDING', label: '排队中' },
  { value: 'SENT', label: '已下发' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FAILED', label: '失败' },
  { value: 'REJECTED', label: '已拒绝' },
  { value: 'TIMEOUT', label: '结果未知' },
]

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('ctl:setting:write'))

const form = reactive<ControlSettings>({
  enabled: true,
  maxCommandsPerUserPerMinute: 30,
  maxCommandsPerProjectPerSecond: 20,
  defaultBacnetPriorityUi: 8,
  defaultBacnetPrioritySchedule: 12,
  defaultBacnetPriorityRule: 14,
})

const loaded = ref(false)
const loading = ref(false)
const saving = ref(false)
const dirty = ref(false)
const errorMessage = ref<string | null>(null)

const commands = ref<ControlCommand[]>([])
const commandLoading = ref(false)
const commandTotal = ref(0)
const page = ref(1)
const pageSize = ref(20)
const statusFilter = ref<ControlCommandStatus | ''>('')
const points = ref<Point[]>([])

const pointNameById = computed(() => {
  const map: Record<string, string> = {}
  for (const point of points.value) {
    map[point.id] = `${point.code} · ${point.name}`
  }
  return map
})

onMounted(() => {
  void reload()
  void loadPoints()
})

watch(
  () => auth.activeProjectId,
  () => {
    page.value = 1
    void reload()
    void loadCommands()
    void loadPoints()
  },
)

watch(
  () => [
    form.enabled,
    form.maxCommandsPerUserPerMinute,
    form.maxCommandsPerProjectPerSecond,
    form.defaultBacnetPriorityUi,
    form.defaultBacnetPrioritySchedule,
    form.defaultBacnetPriorityRule,
  ],
  () => {
    if (loaded.value) {
      dirty.value = true
    }
  },
)

watch(statusFilter, () => {
  page.value = 1
  void loadCommands()
})

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const settings = await controlApi.settings()
    Object.assign(form, settings)
    loaded.value = true
    dirty.value = false
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
  await loadCommands()
}

async function save(): Promise<void> {
  if (!canWrite.value) {
    return
  }
  if (form.maxCommandsPerUserPerMinute < 1 || form.maxCommandsPerProjectPerSecond < 1) {
    ElMessage.error('限流值至少为 1 条')
    return
  }
  const priorities = [
    form.defaultBacnetPriorityUi,
    form.defaultBacnetPrioritySchedule,
    form.defaultBacnetPriorityRule,
  ]
  if (priorities.some((value) => value < 1 || value > 16)) {
    ElMessage.error('BACnet 优先级必须在 1~16 之间')
    return
  }
  saving.value = true
  errorMessage.value = null
  try {
    const updated = await controlApi.updateSettings({ ...form })
    Object.assign(form, updated)
    dirty.value = false
    ElMessage.success('控制设置已保存')
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function loadCommands(): Promise<void> {
  commandLoading.value = true
  try {
    const result = await controlApi.list({
      status: statusFilter.value === '' ? undefined : statusFilter.value,
      page: page.value,
      size: pageSize.value,
    })
    commands.value = result.items
    commandTotal.value = result.total
  } catch {
    commands.value = []
    commandTotal.value = 0
  } finally {
    commandLoading.value = false
  }
}

function onPageSizeChange(): void {
  page.value = 1
  void loadCommands()
}

async function loadPoints(): Promise<void> {
  try {
    points.value = (await assetApi.listPoints({ size: 500 })).items
  } catch {
    points.value = []
  }
}

function pointLabel(id: string): string {
  return pointNameById.value[id] ?? id
}

function targetText(value: number | boolean | null): string {
  if (value == null) {
    return '—'
  }
  return typeof value === 'boolean' ? (value ? '开' : '关') : String(value)
}

function sourceLabel(source: ControlCommand['source']): string {
  switch (source) {
    case 'UI':
      return '手动'
    case 'SCHEDULE':
      return '日程'
    case 'SCENE':
      return '场景'
    case 'RULE':
      return '规则'
    case 'AI':
      return 'AI'
    default:
      return 'API'
  }
}

function statusLabel(status: ControlCommandStatus): string {
  return STATUS_OPTIONS.find((item) => item.value === status)?.label ?? status
}

function statusTone(
  status: ControlCommandStatus,
): 'success' | 'warning' | 'danger' | 'info' | 'primary' {
  if (status === 'SUCCESS') {
    return 'success'
  }
  if (status === 'FAILED' || status === 'REJECTED') {
    return 'danger'
  }
  if (status === 'SENT' || status === 'TIMEOUT') {
    return 'warning'
  }
  return 'info'
}

function formatTime(value: string | undefined | null): string {
  if (value == null) {
    return '—'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载失败，请稍后重试'
}
</script>

<style scoped>
.settings-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(380px, 1fr));
  gap: 16px;
}

.unit-hint {
  margin-left: 8px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 16px;
  border-top: 1px solid var(--bms-border);
}

.timeout-text {
  color: var(--bms-warning);
}
</style>
