<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">控制设置</h2>
        <p class="page-subtitle">
          控制总开关、指令限流与 BACnet 优先级；关闭总开关与调整优先级都会写入控制审计
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" :disabled="saving || loading" @click="applyRecommended">
          填入推荐优先级
        </el-button>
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

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">控制状态</div>
        <div class="stat-state">
          <el-tag :type="form.enabled ? 'success' : 'danger'" effect="dark" size="large">
            {{ form.enabled ? '允许下发' : '全部拒绝' }}
          </el-tag>
        </div>
        <p class="stat-note">关闭后所有来源的指令都会被立即拒绝</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">每用户限流</div>
        <div class="stat-value">
          {{ form.maxCommandsPerUserPerMinute }}<span class="stat-unit">条/分钟</span>
        </div>
        <p class="stat-note">防止单人连续操作冲击现场设备</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">项目限流</div>
        <div class="stat-value">
          {{ form.maxCommandsPerProjectPerSecond }}<span class="stat-unit">条/秒</span>
        </div>
        <p class="stat-note">按项目维度统计全部来源的指令</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">BACnet 优先级</div>
        <div class="stat-value stat-value-sm">
          {{ form.defaultBacnetPriorityUi }} / {{ form.defaultBacnetPrioritySchedule }} /
          {{ form.defaultBacnetPriorityRule }}
        </div>
        <p class="stat-note">手动 / 日程 / 规则，平台仅可使用 8~15</p>
      </li>
    </ul>

    <div class="settings-grid">
      <section v-loading="loading" class="panel">
        <header class="panel-head">
          <h3 class="panel-title">安全与限流</h3>
          <span class="panel-hint">限流按项目维度生效</span>
        </header>
        <div class="panel-body">
          <el-form :model="form" label-width="150px">
            <el-form-item label="控制总开关">
              <el-switch
                :model-value="form.enabled"
                :disabled="!canWrite || saving"
                :before-change="confirmMasterSwitch"
                active-text="允许下发"
                inactive-text="全部拒绝"
                @update:model-value="onMasterChange"
              />
              <p class="field-hint">
                开与关都需二次确认；关闭后日程、场景与规则一并停止，恢复后不会补发历史指令。
              </p>
            </el-form-item>
            <el-form-item label="每用户每分钟上限">
              <el-input-number
                v-model="form.maxCommandsPerUserPerMinute"
                :min="1"
                :max="1000"
                :controls="false"
                :disabled="!canWrite"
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
                :disabled="!canWrite"
                style="width: 160px"
              />
              <span class="unit-hint">条</span>
            </el-form-item>
          </el-form>
          <p class="panel-foot">
            控制审计：全部指令（含被拒绝的指令）都会写入 control_command，不允许修改或删除，至少保留 3 年。
          </p>
        </div>
      </section>

      <section v-loading="loading" class="panel">
        <header class="panel-head">
          <h3 class="panel-title">BACnet 默认优先级</h3>
          <span class="panel-hint">数值越小优先级越高，平台仅可使用 8~15</span>
        </header>
        <div class="panel-body">
          <el-alert
            v-if="priorityErrors.length > 0"
            :title="priorityErrors.join('；')"
            type="error"
            :closable="false"
            show-icon
          />
          <el-alert
            v-else-if="priorityWarnings.length > 0"
            :title="priorityWarnings.join('；')"
            type="warning"
            :closable="false"
            show-icon
          />
          <el-form :model="form" label-width="150px" class="priority-form">
            <el-form-item label="手动控制（UI）">
              <el-input-number
                v-model="form.defaultBacnetPriorityUi"
                :min="PLATFORM_PRIORITY_MIN"
                :max="PLATFORM_PRIORITY_MAX"
                :controls="false"
                :disabled="!canWrite"
                style="width: 160px"
              />
              <span class="unit-hint">推荐 {{ RECOMMENDED_PRIORITIES.ui }}</span>
            </el-form-item>
            <el-form-item label="日程">
              <el-input-number
                v-model="form.defaultBacnetPrioritySchedule"
                :min="PLATFORM_PRIORITY_MIN"
                :max="PLATFORM_PRIORITY_MAX"
                :controls="false"
                :disabled="!canWrite"
                style="width: 160px"
              />
              <span class="unit-hint">推荐 {{ RECOMMENDED_PRIORITIES.schedule }}</span>
            </el-form-item>
            <el-form-item label="规则">
              <el-input-number
                v-model="form.defaultBacnetPriorityRule"
                :min="PLATFORM_PRIORITY_MIN"
                :max="PLATFORM_PRIORITY_MAX"
                :controls="false"
                :disabled="!canWrite"
                style="width: 160px"
              />
              <span class="unit-hint">推荐 {{ RECOMMENDED_PRIORITIES.rule }}</span>
            </el-form-item>
          </el-form>
          <p class="panel-foot">
            1~7 由生命安全、原 BMS 与就地手动保留，16 为原系统默认值，平台下发这些优先级会被网关拒绝；
            需要交还控制权时请对点位执行“释放平台控制”。
          </p>
        </div>
      </section>
    </div>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">控制指令审计</h3>
        <div class="panel-toolbar">
          <el-select
            v-model="pointFilter"
            filterable
            clearable
            placeholder="全部点位"
            style="width: 220px"
            @change="onFilterChange"
          >
            <el-option
              v-for="point in points"
              :key="point.id"
              :label="`${point.code} · ${point.name}`"
              :value="point.id"
            />
          </el-select>
          <el-select
            v-model="statusFilter"
            clearable
            placeholder="全部状态"
            style="width: 140px"
            @change="onFilterChange"
          >
            <el-option
              v-for="item in STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
          <el-date-picker
            v-model="range"
            type="datetimerange"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            style="width: 340px"
            @change="onFilterChange"
          />
          <el-button :loading="commandLoading" @click="loadCommands">刷新</el-button>
        </div>
      </header>
      <div class="audit-bar">
        <span class="hint">
          共 {{ commandTotal }} 条记录{{ hasFilter ? '（已筛选）' : '' }}；点击行查看指令详情与回读结果
        </span>
        <span class="spacer" />
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
      </div>
      <el-table
        v-loading="commandLoading"
        :data="commands"
        size="small"
        border
        empty-text="暂无控制指令记录"
        @row-click="openCommandDetail"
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
        <el-table-column label="来源" width="90">
          <template #default="{ row }">{{ sourceLabel(row.source) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }">
            <el-tooltip
              v-if="describeStatus(row.status).hint != null"
              :content="describeStatus(row.status).hint"
              placement="top"
            >
              <el-tag size="small" :type="describeStatus(row.status).tone">
                {{ describeStatus(row.status).label }}
              </el-tag>
            </el-tooltip>
            <el-tag v-else size="small" :type="describeStatus(row.status).tone">
              {{ describeStatus(row.status).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="回读值" width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.readbackValue ?? '—' }}</span>
            <el-tag v-if="readbackMismatch(row)" size="small" type="warning" class="mismatch-tag">
              不一致
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="说明" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'timeout-text': row.status === 'TIMEOUT' }">
              {{ row.rejectReason ?? row.reason ?? (row.status === 'TIMEOUT' ? '执行结果未知，请检查现场状态' : '—') }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openCommandDetail(row)">详情</el-button>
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

    <el-drawer v-model="detailVisible" title="指令详情" size="480px">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail != null">
          <el-alert
            v-if="detailStatus?.hint != null"
            :title="detailStatus.hint"
            type="warning"
            :closable="false"
            show-icon
          />
          <dl class="detail-list">
            <dt>状态</dt>
            <dd>
              <el-tag size="small" :type="detailStatus?.tone ?? 'info'">
                {{ detailStatus?.label ?? '—' }}
              </el-tag>
            </dd>
            <dt>点位</dt>
            <dd>{{ pointLabel(detail.pointId) }}</dd>
            <dt>目标值</dt>
            <dd>{{ targetText(detail.targetValue) }}</dd>
            <dt>回读值</dt>
            <dd>
              <span class="mono">{{ detail.readbackValue ?? '—' }}</span>
              <el-tag
                v-if="readbackMismatch(detail)"
                size="small"
                type="warning"
                class="mismatch-tag"
              >
                回读与目标不一致
              </el-tag>
            </dd>
            <dt>来源</dt>
            <dd>{{ sourceLabel(detail.source) }}</dd>
            <dt>下发时间</dt>
            <dd>{{ formatTime(detail.sentAt) }}</dd>
            <dt>回执时间</dt>
            <dd>{{ formatTime(detail.ackedAt) }}</dd>
            <dt>过期时间</dt>
            <dd>{{ formatTime(detail.expireAt) }}</dd>
            <dt>请求人</dt>
            <dd class="mono">{{ detail.requestedBy }}</dd>
            <dt>业务原因</dt>
            <dd>{{ detail.reason ?? '—' }}</dd>
            <dt>拒绝原因</dt>
            <dd :class="{ 'timeout-text': detail.status === 'TIMEOUT' }">
              {{ detail.rejectReason ?? '—' }}
            </dd>
            <dt>TraceId</dt>
            <dd class="mono">{{ detail.traceId ?? '—' }}</dd>
          </dl>
          <p class="detail-foot">审计记录不可修改或删除；如需排查现场状态，请结合实时监控与网关日志。</p>
        </template>
        <p v-else class="empty">暂无可展示的指令</p>
      </div>
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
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

import { describeStatus } from '../commandStatus'
import {
  PLATFORM_PRIORITY_MAX,
  PLATFORM_PRIORITY_MIN,
  RECOMMENDED_PRIORITIES,
  isRecommendedPriority,
  validatePriorities,
} from '../priority'

const STATUS_OPTIONS: { value: ControlCommandStatus; label: string }[] = [
  { value: 'PENDING', label: '待下发' },
  { value: 'SENT', label: '已下发' },
  { value: 'SUCCESS', label: '执行成功' },
  { value: 'FAILED', label: '执行失败' },
  { value: 'REJECTED', label: '已拒绝' },
  { value: 'TIMEOUT', label: '执行结果未知' },
]

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('ctl:setting:write'))

const form = reactive<ControlSettings>({
  enabled: true,
  maxCommandsPerUserPerMinute: 30,
  maxCommandsPerProjectPerSecond: 20,
  defaultBacnetPriorityUi: RECOMMENDED_PRIORITIES.ui,
  defaultBacnetPrioritySchedule: RECOMMENDED_PRIORITIES.schedule,
  defaultBacnetPriorityRule: RECOMMENDED_PRIORITIES.rule,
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
const pointFilter = ref('')
const range = ref<[Date, Date] | null>(null)
const points = ref<Point[]>([])

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<ControlCommand | null>(null)

const priorityCheck = computed(() =>
  validatePriorities({
    ui: form.defaultBacnetPriorityUi,
    schedule: form.defaultBacnetPrioritySchedule,
    rule: form.defaultBacnetPriorityRule,
  }),
)

const priorityErrors = computed(() => priorityCheck.value.errors)

const priorityWarnings = computed(() => priorityCheck.value.warnings)

const recommended = computed(() =>
  isRecommendedPriority({
    ui: form.defaultBacnetPriorityUi,
    schedule: form.defaultBacnetPrioritySchedule,
    rule: form.defaultBacnetPriorityRule,
  }),
)

const hasFilter = computed(
  () => pointFilter.value !== '' || statusFilter.value !== '' || range.value != null,
)

const detailStatus = computed(() => (detail.value == null ? null : describeStatus(detail.value.status)))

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

async function confirmMasterSwitch(): Promise<boolean> {
  const target = !form.enabled
  const message = target
    ? '恢复控制后，手动控制、日程、场景与规则可以重新下发指令；关闭期间的历史指令不会补发。确认恢复？'
    : '关闭后手动控制、日程、场景与规则的所有指令都会被立即拒绝，仅保留只读监控；该操作会写入控制审计。确认关闭？'
  try {
    await ElMessageBox.confirm(message, target ? '恢复控制总开关' : '关闭控制总开关', {
      type: 'warning',
      confirmButtonText: target ? '恢复控制' : '确认关闭',
      cancelButtonText: '取消',
      confirmButtonClass: target ? undefined : 'el-button--danger',
    })
    return true
  } catch {
    return false
  }
}

function onMasterChange(value: string | number | boolean): void {
  form.enabled = Boolean(value)
  if (!form.enabled) {
    ElMessage.warning('控制已关闭，保存后所有来源的指令都会被拒绝')
  }
}

function applyRecommended(): void {
  form.defaultBacnetPriorityUi = RECOMMENDED_PRIORITIES.ui
  form.defaultBacnetPrioritySchedule = RECOMMENDED_PRIORITIES.schedule
  form.defaultBacnetPriorityRule = RECOMMENDED_PRIORITIES.rule
  ElMessage.info('已填入推荐优先级，保存后生效')
}

async function save(): Promise<void> {
  if (!canWrite.value) {
    return
  }
  if (form.maxCommandsPerUserPerMinute < 1 || form.maxCommandsPerProjectPerSecond < 1) {
    ElMessage.error('限流值至少为 1 条')
    return
  }
  if (priorityErrors.value.length > 0) {
    ElMessage.error(priorityErrors.value[0])
    return
  }
  saving.value = true
  errorMessage.value = null
  try {
    const updated = await controlApi.updateSettings({ ...form })
    Object.assign(form, updated)
    dirty.value = false
    ElMessage.success(recommended.value ? '控制设置已保存' : '控制设置已保存，当前优先级为自定义值')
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
      pointId: pointFilter.value === '' ? undefined : pointFilter.value,
      from: range.value == null ? undefined : range.value[0].toISOString(),
      to: range.value == null ? undefined : range.value[1].toISOString(),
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

function onFilterChange(): void {
  page.value = 1
  void loadCommands()
}

function resetFilters(): void {
  pointFilter.value = ''
  statusFilter.value = ''
  range.value = null
  onFilterChange()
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

async function openCommandDetail(row: ControlCommand): Promise<void> {
  detail.value = row
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await controlApi.get(row.id)
  } catch {
    // 详情接口不可用时继续展示列表行数据
  } finally {
    detailLoading.value = false
  }
}

function readbackMismatch(row: ControlCommand): boolean {
  if (row.readbackValue == null || row.targetValue == null) {
    return false
  }
  const target =
    typeof row.targetValue === 'boolean' ? (row.targetValue ? 1 : 0) : Number(row.targetValue)
  return Math.abs(row.readbackValue - target) > 1e-6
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

.stat-state {
  margin-top: 10px;
}

.stat-value-sm {
  font-size: 20px;
}

.unit-hint {
  margin-left: 8px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field-hint {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--bms-text-secondary);
}

.panel-foot {
  margin: 4px 0 0;
  padding-top: 10px;
  border-top: 1px dashed var(--bms-border);
  font-size: 12px;
  line-height: 1.6;
  color: var(--bms-text-muted);
}

.priority-form {
  margin-top: 12px;
}

.audit-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--bms-border);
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

.mismatch-tag {
  margin-left: 6px;
}

.detail-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.detail-list {
  display: grid;
  grid-template-columns: 92px minmax(0, 1fr);
  gap: 10px 12px;
  margin: 12px 0 0;
  font-size: 13px;
}

.detail-list dt {
  color: var(--bms-text-secondary);
}

.detail-list dd {
  margin: 0;
  word-break: break-all;
}

.detail-foot {
  margin: 16px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--bms-text-muted);
}
</style>
