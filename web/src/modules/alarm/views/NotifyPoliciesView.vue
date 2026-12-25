<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">通知策略</h2>
        <p class="page-subtitle">
          定义告警通知渠道与升级规则，告警规则引用策略后按渠道推送，超时未确认可自动升级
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
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">策略列表</h3>
        <span class="panel-hint">被告警规则引用的策略请先调整规则再删除</span>
      </header>
      <el-table
        v-loading="loading"
        :data="policies"
        size="small"
        border
        empty-text="暂无通知策略，告警只会在平台内产生记录"
      >
        <el-table-column prop="name" label="策略名称" min-width="180" />
        <el-table-column label="通知渠道" min-width="320">
          <template #default="{ row }">
            <span v-if="(row.channels ?? []).length === 0" class="hint">未配置渠道</span>
            <span v-else class="channel-list">
              <el-tag
                v-for="channel in row.channels"
                :key="channel.kind"
                size="small"
                effect="plain"
              >
                {{ channelLabel(channel.kind) }}
                <template v-if="(channel.targets ?? []).length > 0">
                  · {{ channel.targets?.join('、') }}
                </template>
              </el-tag>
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
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled === false ? 'info' : 'success'">
              {{ row.enabled === false ? '停用' : '启用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canWrite" link type="danger" @click="removePolicy(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">渠道说明</h3>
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
      width="560px"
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
                v-if="form.channels[item.kind].enabled"
                v-model.trim="form.channels[item.kind].targets"
                placeholder="接收人 / 群组 / 手机号，多个用逗号分隔"
                size="small"
              />
            </div>
          </div>
        </el-form-item>

        <el-form-item label="升级时间">
          <el-input-number
            v-model="form.escalateAfterMinutes"
            :min="1"
            :controls="false"
            placeholder="留空表示不升级"
            style="width: 100%"
          />
          <p class="form-hint">超过该时长仍未确认时通知上级；留空表示不升级。</p>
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
}

const CHANNEL_KINDS: ChannelKindMeta[] = [
  { kind: 'IN_APP', label: '站内消息', tip: '平台右上角消息中心，默认渠道，无需额外配置。' },
  { kind: 'SMS', label: '短信', tip: '发送到 targets 中的手机号，按短信网关计费。' },
  { kind: 'WECOM', label: '企业微信', tip: '推送到企业微信机器人或成员账号。' },
  { kind: 'DINGTALK', label: '钉钉', tip: '推送到钉钉群机器人或工作通知。' },
]

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('alm:notify:write'))

const policies = ref<NotifyPolicy[]>([])
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref<string | null>(null)
const formError = ref<string | null>(null)
const formVisible = ref(false)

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

async function savePolicy(): Promise<void> {
  formError.value = null
  if (form.name === '') {
    formError.value = '请填写策略名称'
    return
  }
  const channels = CHANNEL_KINDS.filter((item) => form.channels[item.kind].enabled).map(
    (item) => {
      const targets = splitList(form.channels[item.kind].targets)
      return targets.length > 0 ? { kind: item.kind, targets } : { kind: item.kind }
    },
  )
  if (channels.length === 0) {
    formError.value = '至少选择一个通知渠道'
    return
  }
  const payload: NotifyPolicyUpsert = {
    name: form.name,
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
}
</style>
