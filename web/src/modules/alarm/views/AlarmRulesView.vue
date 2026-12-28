<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">告警规则</h2>
        <p class="page-subtitle">
          按单点位或语义选择器定义阈值、状态与通讯告警；规则保存后立即作用于实时数据
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" type="primary" @click="openCreate">新建规则</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">规则总数</div>
        <div class="stat-value">{{ rules.length }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">启用中</div>
        <div class="stat-value">{{ enabledCount }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">语义选择器规则</div>
        <div class="stat-value">{{ selectorCount }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">覆盖点位</div>
        <div class="stat-value">{{ matchedPointTotal }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">未配置通知</div>
        <div class="stat-value">{{ missingPolicyCount }}<span class="stat-unit">条</span></div>
        <p class="stat-note">告警只入库不推送，建议至少绑定一个通知策略</p>
      </li>
    </ul>

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-input
          v-model="keyword"
          placeholder="按规则名称筛选"
          clearable
          style="width: 200px"
        />
        <el-select v-model="typeFilter" placeholder="规则类型" clearable style="width: 130px">
          <el-option
            v-for="item in RULE_TYPES"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-select v-model="levelFilter" placeholder="告警级别" clearable style="width: 130px">
          <el-option
            v-for="item in LEVELS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-select v-model="policyFilter" placeholder="通知策略" clearable style="width: 170px">
          <el-option
            v-for="policy in notifyPolicies"
            :key="policy.id"
            :label="policy.name"
            :value="policy.id"
          />
          <el-option label="未配置通知" value="__NONE__" />
        </el-select>
        <el-select v-model="enabledFilter" placeholder="状态" clearable style="width: 110px">
          <el-option label="启用" value="true" />
          <el-option label="停用" value="false" />
        </el-select>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">共 {{ filteredRules.length }} 条规则</span>
      </div>
    </section>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <el-table
        v-loading="loading"
        :data="filteredRules"
        size="small"
        border
        empty-text="暂无告警规则，点击右上角新建"
      >
        <el-table-column prop="name" label="规则名称" min-width="180" show-overflow-tooltip />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ ruleTypeLabel(row.ruleType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="作用范围" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ scopeText(row) }}</template>
        </el-table-column>
        <el-table-column label="阈值参数" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ paramsText(row) }}</template>
        </el-table-column>
        <el-table-column label="级别" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="levelTone(row.level)">{{ levelLabel(row.level) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="通知策略" width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ policyName(row.notifyPolicyId) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              v-if="canWrite"
              :model-value="row.enabled"
              size="small"
              :loading="togglingId === row.id"
              @change="toggleRule(row, $event)"
            />
            <el-tag v-else size="small" :type="row.enabled ? 'success' : 'info'">
              {{ row.enabled ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="匹配点位" width="110" align="right">
          <template #default="{ row }">
            <el-tooltip
              v-if="row.scopeKind === 'SELECTOR' && (row.matchedPointCount ?? 0) === 0"
              content="选择器当前没有匹配到点位，可点击“预览匹配”核对条件"
              placement="top"
            >
              <el-tag size="small" type="warning">0</el-tag>
            </el-tooltip>
            <span v-else>{{ row.matchedPointCount ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.scopeKind === 'SELECTOR'"
              link
              type="primary"
              @click="previewRule(row)"
            >
              预览匹配
            </el-button>
            <el-button v-if="canWrite" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canWrite" link type="primary" @click="duplicateRule(row)">复制</el-button>
            <el-button v-if="canWrite" link type="danger" @click="removeRule(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-drawer
      :model-value="formVisible"
      :title="form.id == null ? '新建告警规则' : '编辑告警规则'"
      size="560px"
      @update:model-value="formVisible = $event"
    >
      <el-form :model="form" label-width="104px" label-position="right">
        <el-form-item label="规则名称" required>
          <el-input v-model.trim="form.name" maxlength="128" placeholder="如：空调箱送风温度过高" />
        </el-form-item>

        <el-form-item label="作用范围">
          <el-radio-group v-model="form.scopeKind">
            <el-radio value="POINT">单点位</el-radio>
            <el-radio value="SELECTOR">语义选择器</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item v-if="form.scopeKind === 'POINT'" label="点位" required>
          <el-select
            v-model="form.pointId"
            filterable
            clearable
            placeholder="按编码或名称搜索点位"
            style="width: 100%"
          >
            <el-option
              v-for="point in points"
              :key="point.id"
              :label="`${point.code} · ${point.name}`"
              :value="point.id"
            />
          </el-select>
        </el-form-item>

        <template v-else>
          <el-form-item label="语义键">
            <el-input
              v-model.trim="form.selectorSemanticKeys"
              placeholder="supply-air-temp-sensor，多个用逗号分隔"
            />
          </el-form-item>
          <el-form-item label="设备类型">
            <el-input v-model.trim="form.selectorEquipTypes" placeholder="ahu，多个用逗号分隔" />
          </el-form-item>
          <el-form-item label="点位标记">
            <el-input v-model.trim="form.selectorMarkers" placeholder="analog，需同时具备全部标记" />
          </el-form-item>
          <el-form-item label="空间 ID">
            <el-input v-model.trim="form.selectorSpaceId" placeholder="可选，留空表示整个项目" />
          </el-form-item>
          <el-form-item v-if="form.selectorSpaceId !== ''" label="包含子树">
            <el-switch v-model="form.selectorIncludeSubtree" />
          </el-form-item>
          <p class="form-hint">
            选择器条件同时生效；新增设备只要满足条件会自动纳入规则，保存后可用“预览匹配”确认范围。
          </p>
        </template>

        <el-form-item label="规则类型" required>
          <el-select v-model="form.ruleType" style="width: 100%">
            <el-option
              v-for="item in RULE_TYPES"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item v-if="form.ruleType === 'HIGH'" label="上限阈值" required>
          <el-input-number v-model="form.high" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="form.ruleType === 'LOW'" label="下限阈值" required>
          <el-input-number v-model="form.low" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="form.ruleType === 'STATE'" label="告警状态值" required>
          <el-input v-model.trim="form.stateValue" placeholder="如 1、true、FAULT" />
        </el-form-item>
        <el-form-item v-if="form.ruleType === 'ROC'" label="变化率阈值" required>
          <el-input-number
            v-model="form.rocThreshold"
            :controls="false"
            placeholder="单位/秒，取绝对值"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item v-if="form.ruleType === 'ROC'" label="时间窗口" required>
          <el-input-number v-model="form.rocWindowS" :min="1" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="form.ruleType === 'COMM'" label="通讯超时">
          <el-input-number
            v-model="form.commTimeoutS"
            :min="1"
            :controls="false"
            placeholder="默认 90 秒"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="死区">
          <el-input-number v-model="form.deadband" :min="0" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item label="持续时间">
          <el-input-number v-model="form.durationS" :min="0" :controls="false" style="width: 100%" />
        </el-form-item>
        <p class="form-hint form-hint-block">
          死区：越过阈值后需回落到阈值 ± 死区之外才恢复；持续时间为条件需连续满足的秒数，0 表示立即触发。
        </p>

        <el-form-item label="告警级别" required>
          <el-select v-model="form.level" style="width: 100%">
            <el-option
              v-for="item in LEVELS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="通知策略">
          <el-select v-model="form.notifyPolicyId" clearable placeholder="不通知" style="width: 100%">
            <el-option
              v-for="policy in notifyPolicies"
              :key="policy.id"
              :label="policy.name"
              :value="policy.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>

        <el-alert
          v-if="formError != null"
          :title="formError"
          type="error"
          :closable="false"
          show-icon
          style="margin-bottom: 12px"
        />

        <div class="form-actions">
          <el-button @click="formVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveRule">保存</el-button>
        </div>
      </el-form>
    </el-drawer>

    <el-dialog v-model="previewVisible" title="选择器匹配结果" width="640px">
      <p v-if="preview != null" class="hint" style="margin-bottom: 12px">
        当前匹配 {{ preview.matchedCount }} 个点位；新增满足条件的设备后再次预览即可看到。
      </p>
      <el-table :data="preview?.points ?? []" size="small" border empty-text="没有匹配到点位">
        <el-table-column prop="code" label="点位编码" min-width="160" />
        <el-table-column prop="semanticKey" label="语义键" min-width="160" />
        <el-table-column prop="pointId" label="点位 ID" min-width="160" show-overflow-tooltip />
      </el-table>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, reactive, ref, watch } from 'vue'

import {
  alarmApi,
  type AlarmRule,
  type AlarmRuleType,
  type AlarmRuleUpsert,
  type NotifyPolicy,
  type RulePreview,
} from '@/api/alarm'
import { assetApi, type Point } from '@/api/assets'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const RULE_TYPES: { value: AlarmRuleType; label: string }[] = [
  { value: 'HIGH', label: '高限' },
  { value: 'LOW', label: '低限' },
  { value: 'STATE', label: '状态' },
  { value: 'ROC', label: '变化率' },
  { value: 'COMM', label: '通讯中断' },
]

const LEVELS = [
  { value: 1, label: '1 紧急' },
  { value: 2, label: '2 重要' },
  { value: 3, label: '3 一般' },
  { value: 4, label: '4 提示' },
]

interface RuleForm {
  id: string | null
  name: string
  scopeKind: 'POINT' | 'SELECTOR'
  pointId: string
  ruleType: AlarmRuleType
  level: number
  notifyPolicyId: string
  enabled: boolean
  version: number | null
  high: number | undefined
  low: number | undefined
  stateValue: string
  rocThreshold: number | undefined
  rocWindowS: number | undefined
  commTimeoutS: number | undefined
  deadband: number | undefined
  durationS: number | undefined
  selectorSemanticKeys: string
  selectorEquipTypes: string
  selectorMarkers: string
  selectorSpaceId: string
  selectorIncludeSubtree: boolean
}

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('alm:rule:write'))

const rules = ref<AlarmRule[]>([])
const points = ref<Point[]>([])
const notifyPolicies = ref<NotifyPolicy[]>([])
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref<string | null>(null)
const formError = ref<string | null>(null)
const keyword = ref('')
const typeFilter = ref<AlarmRuleType | ''>('')
const levelFilter = ref<number | ''>('')
const policyFilter = ref('')
const enabledFilter = ref<'' | 'true' | 'false'>('')
const togglingId = ref<string | null>(null)
const formVisible = ref(false)
const previewVisible = ref(false)
const preview = ref<RulePreview | null>(null)

const form = reactive<RuleForm>(emptyForm())

const pointNameById = computed(() => {
  const map: Record<string, string> = {}
  for (const point of points.value) {
    map[point.id] = `${point.code} · ${point.name}`
  }
  return map
})

const hasFilter = computed(
  () =>
    keyword.value.trim() !== '' ||
    typeFilter.value !== '' ||
    levelFilter.value !== '' ||
    policyFilter.value !== '' ||
    enabledFilter.value !== '',
)

const filteredRules = computed(() =>
  rules.value.filter((rule) => {
    const trimmed = keyword.value.trim().toLowerCase()
    if (trimmed !== '' && !rule.name.toLowerCase().includes(trimmed)) {
      return false
    }
    if (typeFilter.value !== '' && rule.ruleType !== typeFilter.value) {
      return false
    }
    if (levelFilter.value !== '' && rule.level !== levelFilter.value) {
      return false
    }
    if (policyFilter.value === '__NONE__' && rule.notifyPolicyId != null) {
      return false
    }
    if (
      policyFilter.value !== '' &&
      policyFilter.value !== '__NONE__' &&
      rule.notifyPolicyId !== policyFilter.value
    ) {
      return false
    }
    if (enabledFilter.value !== '' && rule.enabled !== (enabledFilter.value === 'true')) {
      return false
    }
    return true
  }),
)

const enabledCount = computed(() => rules.value.filter((rule) => rule.enabled).length)

const selectorCount = computed(
  () => rules.value.filter((rule) => rule.scopeKind === 'SELECTOR').length,
)

const missingPolicyCount = computed(
  () => rules.value.filter((rule) => rule.notifyPolicyId == null).length,
)

const matchedPointTotal = computed(() =>
  rules.value.reduce((total, rule) => total + (rule.matchedPointCount ?? 0), 0),
)

function resetFilters(): void {
  keyword.value = ''
  typeFilter.value = ''
  levelFilter.value = ''
  policyFilter.value = ''
  enabledFilter.value = ''
}

onMounted(() => {
  void reload()
})

watch(
  () => auth.activeProjectId,
  () => {
    void reload()
  },
)

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  await Promise.all([loadRules(), loadPoints(), loadPolicies()])
  loading.value = false
}

async function loadRules(): Promise<void> {
  try {
    rules.value = (await alarmApi.listRules({ size: 200 })).items
  } catch (error) {
    rules.value = []
    errorMessage.value = toMessage(error)
  }
}

async function loadPoints(): Promise<void> {
  try {
    points.value = (await assetApi.listPoints({ size: 500 })).items
  } catch {
    points.value = []
  }
}

async function loadPolicies(): Promise<void> {
  try {
    notifyPolicies.value = await alarmApi.notifyPolicies()
  } catch {
    notifyPolicies.value = []
  }
}

function emptyForm(): RuleForm {
  return {
    id: null,
    name: '',
    scopeKind: 'POINT',
    pointId: '',
    ruleType: 'HIGH',
    level: 3,
    notifyPolicyId: '',
    enabled: true,
    version: null,
    high: undefined,
    low: undefined,
    stateValue: '',
    rocThreshold: undefined,
    rocWindowS: 60,
    commTimeoutS: 90,
    deadband: undefined,
    durationS: undefined,
    selectorSemanticKeys: '',
    selectorEquipTypes: '',
    selectorMarkers: '',
    selectorSpaceId: '',
    selectorIncludeSubtree: true,
  }
}

function resetForm(): void {
  Object.assign(form, emptyForm())
  formError.value = null
}

function openCreate(): void {
  resetForm()
  formVisible.value = true
}

function openEdit(rule: AlarmRule): void {
  resetForm()
  const params = rule.params as Record<string, unknown>
  form.id = rule.id
  form.name = rule.name
  form.scopeKind = rule.scopeKind
  form.pointId = rule.pointId ?? ''
  form.ruleType = rule.ruleType
  form.level = rule.level
  form.notifyPolicyId = rule.notifyPolicyId ?? ''
  form.enabled = rule.enabled
  form.version = rule.version ?? null
  form.high = toNumber(params.high)
  form.low = toNumber(params.low)
  form.stateValue = params.stateValue == null ? '' : String(params.stateValue)
  form.rocThreshold = toNumber(params.rocThreshold)
  form.rocWindowS = toNumber(params.rocWindowS)
  form.commTimeoutS = toNumber(params.commTimeoutS)
  form.deadband = toNumber(params.deadband)
  form.durationS = toNumber(params.durationS)
  const selector = (rule.selector ?? {}) as Record<string, unknown>
  form.selectorSemanticKeys = toStringList(selector.semanticKeys).join(',')
  form.selectorEquipTypes = toStringList(selector.equipTypes).join(',')
  form.selectorMarkers = toStringList(selector.markers).join(',')
  form.selectorSpaceId = selector.spaceId == null ? '' : String(selector.spaceId)
  form.selectorIncludeSubtree = selector.includeSubtree !== false
  formVisible.value = true
}

/** 以现有规则的完整内容生成更新请求体，避免快速启停时丢失条件。 */
function ruleUpsert(rule: AlarmRule, patch: Partial<AlarmRuleUpsert>): AlarmRuleUpsert {
  const payload: AlarmRuleUpsert = {
    name: rule.name,
    scopeKind: rule.scopeKind,
    ruleType: rule.ruleType,
    level: rule.level,
    enabled: rule.enabled,
    params: { ...(rule.params as Record<string, unknown>) },
  }
  if (rule.scopeKind === 'POINT') {
    payload.pointId = rule.pointId
  } else {
    payload.selector = { ...(rule.selector as Record<string, unknown>) }
  }
  if (rule.notifyPolicyId != null) {
    payload.notifyPolicyId = rule.notifyPolicyId
  }
  if (rule.version != null) {
    payload.version = rule.version
  }
  return { ...payload, ...patch }
}

async function toggleRule(rule: AlarmRule, value: string | number | boolean): Promise<void> {
  if (!canWrite.value) {
    return
  }
  const enabled = Boolean(value)
  togglingId.value = rule.id
  try {
    const updated = await alarmApi.updateRule(rule.id, ruleUpsert(rule, { enabled }))
    rule.enabled = updated.enabled ?? enabled
    ElMessage.success(`规则「${rule.name}」已${enabled ? '启用' : '停用'}`)
  } catch (error) {
    ElMessage.error(toMessage(error))
    await loadRules()
  } finally {
    togglingId.value = null
  }
}

function duplicateRule(rule: AlarmRule): void {
  openEdit(rule)
  form.id = null
  form.version = null
  form.name = `${rule.name}（副本）`.slice(0, 128)
  formError.value = null
  ElMessage.info('已复制规则内容，修改名称后保存即可创建')
}

function buildParams(): Record<string, unknown> {
  const params: Record<string, unknown> = {}
  if (form.ruleType === 'HIGH') {
    params.high = form.high
  } else if (form.ruleType === 'LOW') {
    params.low = form.low
  } else if (form.ruleType === 'STATE') {
    params.stateValue = parseStateValue(form.stateValue)
  } else if (form.ruleType === 'ROC') {
    params.rocThreshold = form.rocThreshold
    params.rocWindowS = form.rocWindowS
  } else if (form.commTimeoutS != null) {
    params.commTimeoutS = form.commTimeoutS
  }
  if (form.deadband != null) {
    params.deadband = form.deadband
  }
  if (form.durationS != null) {
    params.durationS = form.durationS
  }
  return params
}

function buildSelector(): Record<string, unknown> {
  const selector: Record<string, unknown> = {}
  const semanticKeys = splitList(form.selectorSemanticKeys)
  const equipTypes = splitList(form.selectorEquipTypes)
  const markers = splitList(form.selectorMarkers)
  if (semanticKeys.length > 0) {
    selector.semanticKeys = semanticKeys
  }
  if (equipTypes.length > 0) {
    selector.equipTypes = equipTypes
  }
  if (markers.length > 0) {
    selector.markers = markers
  }
  if (form.selectorSpaceId !== '') {
    selector.spaceId = form.selectorSpaceId
    selector.includeSubtree = form.selectorIncludeSubtree
  }
  return selector
}

async function saveRule(): Promise<void> {
  formError.value = null
  if (form.name === '') {
    formError.value = '请填写规则名称'
    return
  }
  if (form.scopeKind === 'POINT' && form.pointId === '') {
    formError.value = '单点位规则必须选择点位'
    return
  }
  const selector = form.scopeKind === 'SELECTOR' ? buildSelector() : undefined
  if (selector != null && Object.keys(selector).length === 0) {
    formError.value = '语义选择器至少需要填写一个条件'
    return
  }
  const params = buildParams()
  if (form.ruleType === 'HIGH' && params.high == null) {
    formError.value = '请填写上限阈值'
    return
  }
  if (form.ruleType === 'LOW' && params.low == null) {
    formError.value = '请填写下限阈值'
    return
  }
  if (form.ruleType === 'STATE' && form.stateValue === '') {
    formError.value = '请填写告警状态值'
    return
  }
  if (form.ruleType === 'ROC' && (form.rocThreshold == null || form.rocWindowS == null)) {
    formError.value = '变化率规则需要阈值与时间窗口'
    return
  }
  if (form.ruleType === 'ROC' && (form.rocWindowS ?? 0) < 1) {
    formError.value = '变化率时间窗口至少为 1 秒'
    return
  }
  if (form.ruleType === 'HIGH' && form.high != null && !Number.isFinite(form.high)) {
    formError.value = '上限阈值必须是数字'
    return
  }
  if (form.ruleType === 'LOW' && form.low != null && !Number.isFinite(form.low)) {
    formError.value = '下限阈值必须是数字'
    return
  }
  if (form.deadband != null && form.deadband < 0) {
    formError.value = '死区不能为负数'
    return
  }
  if (form.durationS != null && form.durationS < 0) {
    formError.value = '持续时间不能为负数'
    return
  }
  const payload: AlarmRuleUpsert = {
    name: form.name,
    scopeKind: form.scopeKind,
    ruleType: form.ruleType,
    level: form.level,
    enabled: form.enabled,
    params,
  }
  if (form.scopeKind === 'POINT') {
    payload.pointId = form.pointId
  } else {
    payload.selector = selector
  }
  if (form.notifyPolicyId !== '') {
    payload.notifyPolicyId = form.notifyPolicyId
  }
  saving.value = true
  try {
    if (form.id == null) {
      await alarmApi.createRule(payload, randomKey())
      ElMessage.success('规则已创建')
    } else {
      if (form.version != null) {
        payload.version = form.version
      }
      await alarmApi.updateRule(form.id, payload)
      ElMessage.success('规则已更新')
    }
    formVisible.value = false
    await loadRules()
  } catch (error) {
    formError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function removeRule(rule: AlarmRule): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除规则「${rule.name}」？删除后不再产生新告警。`, '删除告警规则', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await alarmApi.deleteRule(rule.id)
    ElMessage.success('规则已删除')
    await loadRules()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function previewRule(rule: AlarmRule): Promise<void> {
  try {
    preview.value = await alarmApi.previewRule(rule.id)
    previewVisible.value = true
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function ruleTypeLabel(type: AlarmRuleType): string {
  return RULE_TYPES.find((item) => item.value === type)?.label ?? type
}

function levelLabel(level: number): string {
  return LEVELS.find((item) => item.value === level)?.label ?? `级别 ${level}`
}

function levelTone(level: number): 'danger' | 'warning' | 'primary' | 'info' {
  if (level === 1) {
    return 'danger'
  }
  if (level === 2) {
    return 'warning'
  }
  return level === 3 ? 'primary' : 'info'
}

function scopeText(rule: AlarmRule): string {
  if (rule.scopeKind === 'POINT') {
    return pointNameById.value[rule.pointId ?? ''] ?? rule.pointId ?? '—'
  }
  return `语义选择器 · 匹配 ${rule.matchedPointCount ?? 0} 个点位`
}

function paramsText(rule: AlarmRule): string {
  const params = rule.params as Record<string, unknown>
  const parts: string[] = []
  if (rule.ruleType === 'HIGH') {
    parts.push(`上限 ${fmt(params.high)}`)
  } else if (rule.ruleType === 'LOW') {
    parts.push(`下限 ${fmt(params.low)}`)
  } else if (rule.ruleType === 'STATE') {
    parts.push(`状态值 ${params.stateValue == null ? '—' : String(params.stateValue)}`)
  } else if (rule.ruleType === 'ROC') {
    parts.push(`变化率 ${fmt(params.rocThreshold)}/秒 · 窗口 ${fmt(params.rocWindowS)} 秒`)
  } else {
    parts.push(`超时 ${fmt(params.commTimeoutS ?? 90)} 秒`)
  }
  if (params.deadband != null) {
    parts.push(`死区 ${fmt(params.deadband)}`)
  }
  if (params.durationS != null) {
    parts.push(`持续 ${fmt(params.durationS)} 秒`)
  }
  return parts.join(' · ')
}

function policyName(id: string | undefined): string {
  if (id == null) {
    return '不通知'
  }
  return notifyPolicies.value.find((policy) => policy.id === id)?.name ?? id
}

function fmt(value: unknown): string {
  if (value == null) {
    return '—'
  }
  return String(value)
}

function toNumber(value: unknown): number | undefined {
  if (value == null || value === '') {
    return undefined
  }
  const parsed = Number(value)
  return Number.isNaN(parsed) ? undefined : parsed
}

function toStringList(value: unknown): string[] {
  return Array.isArray(value) ? value.map((item) => String(item)) : []
}

function splitList(value: string): string[] {
  return value
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter((item) => item !== '')
}

function parseStateValue(value: string): string | number | boolean {
  const trimmed = value.trim()
  if (trimmed === 'true') {
    return true
  }
  if (trimmed === 'false') {
    return false
  }
  const parsed = Number(trimmed)
  return Number.isNaN(parsed) ? trimmed : parsed
}

function randomKey(): string {
  if (typeof window.crypto?.randomUUID === 'function') {
    return window.crypto.randomUUID()
  }
  return `rule-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.form-hint {
  margin: -4px 0 12px;
  padding-left: 104px;
  font-size: 12px;
  color: var(--bms-text-secondary);
  line-height: 1.6;
}

.form-hint-block {
  padding-left: 104px;
}

.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--bms-border);
}
</style>
