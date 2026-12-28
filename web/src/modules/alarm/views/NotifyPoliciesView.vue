<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">通知策略</h2>
        <p class="page-subtitle">
          告警规则引用策略后按渠道推送；超时未确认会自动升级，停用策略后规则只入库不推送
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" type="primary" @click="openCreate">新建策略</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">策略总数</div>
        <div class="stat-value">{{ policies.length }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">启用中</div>
        <div class="stat-value">{{ enabledCount }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">启用渠道</div>
        <div class="stat-value">{{ channelKindsInUse }}<span class="stat-unit">种</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">待补充接收人</div>
        <div class="stat-value">{{ missingTargetCount }}<span class="stat-unit">条</span></div>
        <p class="stat-note">短信、企业微信、钉钉推送需要明确的接收对象</p>
      </li>
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <el-alert
      v-if="!loading && policies.length === 0"
      title="还没有通知策略：当前告警只会在平台内产生记录，不会主动推送。建议至少创建一条站内消息策略。"
      type="info"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-input
          v-model="keyword"
          placeholder="按策略名称筛选"
          clearable
          style="width: 220px"
        />
        <el-select v-model="channelFilter" placeholder="全部渠道" clearable style="width: 140px">
          <el-option
            v-for="item in CHANNEL_KINDS"
            :key="item.kind"
            :label="item.label"
            :value="item.kind"
          />
        </el-select>
        <el-select v-model="enabledFilter" placeholder="全部状态" clearable style="width: 120px">
          <el-option label="启用" value="true" />
          <el-option label="停用" value="false" />
        </el-select>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">共 {{ filteredPolicies.length }} 条策略</span>
      </div>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">策略列表</h3>
        <span class="panel-hint">被告警规则引用的策略请先调整规则再删除</span>
      </header>
      <el-table
        v-loading="loading"
        :data="filteredPolicies"
        size="small"
        border
        empty-text="没有符合条件的通知策略"
      >
        <el-table-column prop="name" label="策略名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="通知渠道" min-width="320">
          <template #default="{ row }">
            <span v-if="(row.channels ?? []).length === 0" class="empty-inline">未配置渠道</span>
            <span v-else class="channel-list">
              <el-tooltip
                v-for="channel in row.channels"
                :key="channel.kind"
                :content="channelTooltip(channel)"
                placement="top"
              >
                <el-tag size="small" effect="plain">
                  {{ channelLabel(channel.kind) }}
                  <template v-if="(channel.targets ?? []).length > 0">
                    · {{ (channel.targets ?? []).join('、') }}
                  </template>
                </el-tag>
              </el-tooltip>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="升级规则" width="160">
          <template #default="{ row }">
            {{
              row.escalateAfterMinutes == null
                ? '不升级'
                : `${row.escalateAfterMinutes} 分钟未确认升级`
            }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              v-if="canWrite"
              :model-value="row.enabled !== false"
              size="small"
              :loading="togglingId === row.id"
              @change="togglePolicy(row, $event)"
            />
            <el-tag v-else size="small" :type="row.enabled === false ? 'info' : 'success'">
              {{ row.enabled === false ? '停用' : '启用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canWrite" label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPreview(row)">推送预览</el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="duplicatePolicy(row)">复制</el-button>
            <el-button link type="danger" @click="removePolicy(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">渠道说明</h3>
        <span class="panel-hint">渠道由服务端适配器发送，接收人按渠道要求填写</span>
      </header>
      <div class="panel-body channel-guide">
        <div v-for="item in CHANNEL_KINDS" :key="item.kind" class="guide-item">
          <strong>{{ item.label }}</strong>
          <p>{{ item.tip }}</p>
        </div>
      </div>
    </section>

    <el-dialog
      v-model="formVisible"
      :title="form.id == null ? '新建通知策略' : '编辑通知策略'"
      width="580px"
    >
      <el-form :model="form" label-width="96px">
        <el-form-item label="策略名称" required>
          <el-input v-model.trim="form.name" maxlength="128" placeholder="如：值班工程师通知" />
        </el-form-item>

        <el-form-item label="通知渠道" required>
          <div class="channel-editor">
            <div v-for="item in CHANNEL_KINDS" :key="item.kind" class="channel-row">
              <el-checkbox v-model="form.channels[item.kind].enabled">
                {{ item.label }}
              </el-checkbox>
              <el-input
                v-if="form.channels[item.kind].enabled && item.needsTargets"
                v-model.trim="form.channels[item.kind].targets"
                :placeholder="item.placeholder"
                size="small"
              />
              <span v-else-if="form.channels[item.kind].enabled" class="hint">
                无需配置接收人
              </span>
            </div>
          </div>
        </el-form-item>

        <el-form-item label="升级时间">
          <el-input-number
            v-model="form.escalateAfterMinutes"
            :min="1"
            :max="1440"
            :controls="false"
            placeholder="留空表示不升级"
            style="width: 100%"
          />
          <p class="form-hint">超时仍未确认时通知上级，最长 1440 分钟；留空表示不升级。</p>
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
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePolicy">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="previewVisible" title="推送预览" width="520px">
      <template v-if="previewPolicy != null">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="策略名称">{{ previewPolicy.name }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="previewPolicy.enabled === false ? 'info' : 'success'">
              {{ previewPolicy.enabled === false ? '停用' : '启用' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="升级规则">
            {{
              previewPolicy.escalateAfterMinutes == null
                ? '不升级'
                : `${previewPolicy.escalateAfterMinutes} 分钟未确认升级`
            }}
          </el-descriptions-item>
        </el-descriptions>
        <h4 class="preview-title">推送渠道</h4>
        <ul class="preview-list">
          <li v-for="channel in previewPolicy.channels ?? []" :key="channel.kind">
            <strong>{{ channelLabel(channel.kind) }}</strong>
            <span class="hint">
              {{
                (channel.targets ?? []).length > 0
                  ? `接收人：${(channel.targets ?? []).join('、')}`
                  : channelRequiresTargets(channel.kind)
                    ? '接收人未配置，实际发送会被跳过'
                    : '平台内消息中心'
              }}
            </span>
          </li>
        </ul>
        <p class="hint preview-note">
          预览仅展示策略配置，实际推送在告警触发后由服务端按渠道适配器发送。
        </p>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, reactive, ref, watch } from 'vue'

import { alarmApi, type NotifyPolicy, type NotifyPolicyUpsert } from '@/api/alarm'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

type ChannelKind = 'IN_APP' | 'SMS' | 'WECOM' | 'DINGTALK'

interface ChannelKindMeta {
  kind: ChannelKind
  label: string
  tip: string
  needsTargets: boolean
  placeholder: string
}

const CHANNEL_KINDS: ChannelKindMeta[] = [
  {
    kind: 'IN_APP',
    label: '站内消息',
    tip: '平台右上角消息中心，默认渠道，无需额外配置。',
    needsTargets: false,
    placeholder: '',
  },
  {
    kind: 'SMS',
    label: '短信',
    tip: '发送到接收人手机号，按短信网关计费，建议只发给值班人员。',
    needsTargets: true,
    placeholder: '手机号，多个用逗号分隔',
  },
  {
    kind: 'WECOM',
    label: '企业微信',
    tip: '推送到企业微信机器人或成员账号，需填写成员账号或群机器人标识。',
    needsTargets: true,
    placeholder: '成员账号 / 群机器人标识，多个用逗号分隔',
  },
  {
    kind: 'DINGTALK',
    label: '钉钉',
    tip: '推送到钉钉群机器人或工作通知，需填写手机号或机器人标识。',
    needsTargets: true,
    placeholder: '手机号 / 群机器人标识，多个用逗号分隔',
  },
]

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('alm:notify:write'))

const policies = ref<NotifyPolicy[]>([])
const loading = ref(false)
const saving = ref(false)
const togglingId = ref<string | null>(null)
const errorMessage = ref<string | null>(null)
const formError = ref<string | null>(null)
const formVisible = ref(false)
const previewVisible = ref(false)
const previewPolicy = ref<NotifyPolicy | null>(null)

const keyword = ref('')
const channelFilter = ref<ChannelKind | ''>('')
const enabledFilter = ref<'' | 'true' | 'false'>('')

interface ChannelDraft {
  enabled: boolean
  targets: string
}

interface PolicyForm {
  id: string | null
  name: string
  escalateAfterMinutes: number | undefined
  enabled: boolean
  channels: Record<ChannelKind, ChannelDraft>
}

const form = reactive<PolicyForm>(emptyForm())

const enabledCount = computed(
  () => policies.value.filter((policy) => policy.enabled !== false).length,
)

const channelKindsInUse = computed(() => {
  const kinds = new Set<string>()
  for (const policy of policies.value) {
    for (const channel of policy.channels ?? []) {
      kinds.add(channel.kind)
    }
  }
  return kinds.size
})

const missingTargetCount = computed(
  () =>
    policies.value.filter((policy) =>
      (policy.channels ?? []).some(
        (channel) => channelRequiresTargets(channel.kind) && (channel.targets ?? []).length === 0,
      ),
    ).length,
)

const hasFilter = computed(
  () => keyword.value.trim() !== '' || channelFilter.value !== '' || enabledFilter.value !== '',
)

const filteredPolicies = computed(() =>
  policies.value.filter((policy) => {
    const trimmed = keyword.value.trim().toLowerCase()
    if (trimmed !== '' && !policy.name.toLowerCase().includes(trimmed)) {
      return false
    }
    if (
      channelFilter.value !== '' &&
      !(policy.channels ?? []).some((channel) => channel.kind === channelFilter.value)
    ) {
      return false
    }
    if (enabledFilter.value !== '' && (policy.enabled !== false) !== (enabledFilter.value === 'true')) {
      return false
    }
    return true
  }),
)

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
  try {
    policies.value = await alarmApi.notifyPolicies()
  } catch (error) {
    policies.value = []
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

function emptyChannels(): Record<ChannelKind, ChannelDraft> {
  return {
    IN_APP: { enabled: false, targets: '' },
    SMS: { enabled: false, targets: '' },
    WECOM: { enabled: false, targets: '' },
    DINGTALK: { enabled: false, targets: '' },
  }
}

function emptyForm(): PolicyForm {
  return {
    id: null,
    name: '',
    escalateAfterMinutes: undefined,
    enabled: true,
    channels: emptyChannels(),
  }
}

function resetForm(): void {
  Object.assign(form, emptyForm())
  form.channels = emptyChannels()
  formError.value = null
}

function openCreate(): void {
  resetForm()
  form.channels.IN_APP.enabled = true
  formVisible.value = true
}

function openEdit(policy: NotifyPolicy): void {
  resetForm()
  form.id = policy.id
  form.name = policy.name
  form.escalateAfterMinutes = policy.escalateAfterMinutes ?? undefined
  form.enabled = policy.enabled !== false
  for (const channel of policy.channels ?? []) {
    form.channels[channel.kind].enabled = true
    form.channels[channel.kind].targets = (channel.targets ?? []).join(',')
  }
  formVisible.value = true
}

function duplicatePolicy(policy: NotifyPolicy): void {
  resetForm()
  form.name = `${policy.name}（副本）`.slice(0, 128)
  form.escalateAfterMinutes = policy.escalateAfterMinutes ?? undefined
  form.enabled = false
  for (const channel of policy.channels ?? []) {
    form.channels[channel.kind].enabled = true
    form.channels[channel.kind].targets = (channel.targets ?? []).join(',')
  }
  formVisible.value = true
  ElMessage.info('已复制策略配置，副本默认停用，确认接收人后再启用')
}

function toPayload(policy: NotifyPolicy): NotifyPolicyUpsert {
  const payload: NotifyPolicyUpsert = {
    name: policy.name,
    channels: (policy.channels ?? []).map((channel) =>
      (channel.targets ?? []).length > 0
        ? { kind: channel.kind, targets: [...(channel.targets ?? [])] }
        : { kind: channel.kind },
    ),
    enabled: policy.enabled !== false,
  }
  if (policy.escalateAfterMinutes != null) {
    payload.escalateAfterMinutes = policy.escalateAfterMinutes
  }
  return payload
}

async function togglePolicy(policy: NotifyPolicy, value: string | number | boolean): Promise<void> {
  if (!canWrite.value) {
    return
  }
  const enabled = Boolean(value)
  togglingId.value = policy.id
  try {
    const updated = await alarmApi.updateNotifyPolicy(
      policy.id,
      toPayload({ ...policy, enabled }),
    )
    policy.enabled = updated.enabled ?? enabled
    ElMessage.success(`策略「${policy.name}」已${enabled ? '启用' : '停用'}`)
  } catch (error) {
    ElMessage.error(toMessage(error))
    await reload()
  } finally {
    togglingId.value = null
  }
}

async function savePolicy(): Promise<void> {
  formError.value = null
  const name = form.name.trim()
  if (name === '') {
    formError.value = '请填写策略名称'
    return
  }
  if (
    policies.value.some(
      (policy) => policy.id !== form.id && policy.name.trim().toLowerCase() === name.toLowerCase(),
    )
  ) {
    formError.value = '策略名称已存在，请换一个便于识别的名称'
    return
  }
  const enabledKinds = CHANNEL_KINDS.filter((item) => form.channels[item.kind].enabled)
  if (enabledKinds.length === 0) {
    formError.value = '至少选择一个通知渠道'
    return
  }
  const missing = enabledKinds.find(
    (item) =>
      item.needsTargets && splitList(form.channels[item.kind].targets).length === 0,
  )
  if (missing != null) {
    formError.value = `${missing.label}需要填写接收人，否则推送会被跳过`
    return
  }
  if (form.escalateAfterMinutes != null && form.escalateAfterMinutes < 1) {
    formError.value = '升级时间至少 1 分钟'
    return
  }
  const channels = enabledKinds.map((item) => {
    const targets = splitList(form.channels[item.kind].targets)
    return targets.length > 0 ? { kind: item.kind, targets } : { kind: item.kind }
  })
  const payload: NotifyPolicyUpsert = {
    name,
    channels,
    enabled: form.enabled,
  }
  if (form.escalateAfterMinutes != null) {
    payload.escalateAfterMinutes = form.escalateAfterMinutes
  }
  saving.value = true
  try {
    if (form.id == null) {
      await alarmApi.createNotifyPolicy(payload)
      ElMessage.success('通知策略已创建')
    } else {
      await alarmApi.updateNotifyPolicy(form.id, payload)
      ElMessage.success('通知策略已更新')
    }
    formVisible.value = false
    await reload()
  } catch (error) {
    formError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

function openPreview(policy: NotifyPolicy): void {
  previewPolicy.value = policy
  previewVisible.value = true
}

async function removePolicy(policy: NotifyPolicy): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除通知策略「${policy.name}」？引用该策略的规则将不再推送通知。`,
      '删除通知策略',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await alarmApi.deleteNotifyPolicy(policy.id)
    ElMessage.success('通知策略已删除')
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function channelLabel(kind: ChannelKind): string {
  return CHANNEL_KINDS.find((item) => item.kind === kind)?.label ?? kind
}

function channelRequiresTargets(kind: ChannelKind): boolean {
  return CHANNEL_KINDS.find((item) => item.kind === kind)?.needsTargets ?? true
}

function channelTooltip(channel: NotifyPolicy['channels'][number]): string {
  const label = channelLabel(channel.kind)
  if ((channel.targets ?? []).length === 0) {
    return channelRequiresTargets(channel.kind)
      ? `${label}：未配置接收人，推送会被跳过`
      : `${label}：平台内消息中心`
  }
  return `${label}：${(channel.targets ?? []).join('、')}`
}

function resetFilters(): void {
  keyword.value = ''
  channelFilter.value = ''
  enabledFilter.value = ''
}

function splitList(value: string): string[] {
  return value
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter((item) => item !== '')
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.channel-list {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 6px;
}

.channel-guide {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 12px;
}

.guide-item {
  padding: 12px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
}

.guide-item strong {
  font-size: 13px;
}

.guide-item p {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
  line-height: 1.6;
}

.channel-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.channel-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.channel-row .el-checkbox {
  flex-shrink: 0;
  width: 96px;
}

.form-hint {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
  line-height: 1.6;
}

.preview-title {
  margin: 20px 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.preview-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.preview-list li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
}

.preview-note {
  margin: 12px 0 0;
}
</style>
