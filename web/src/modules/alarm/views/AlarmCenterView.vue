<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">活动告警</h2>
        <p class="page-subtitle">实时接收告警推送，按级别、来源与空间确认或关闭未处理的告警</p>
      </div>
      <div class="toolbar">
        <el-button :loading="alarm.loading" @click="reload">刷新</el-button>
        <el-button
          type="primary"
          :disabled="alarm.selectedIds.length === 0"
          @click="onBatchAck"
        >
          批量确认（{{ alarm.selectedIds.length }}）
        </el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">活动告警</div>
        <div class="stat-value">{{ alarm.active.length }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">未确认</div>
        <div class="stat-value" :class="{ danger: alarm.unackedCount > 0 }">
          {{ alarm.unackedCount }}
        </div>
      </li>
      <li class="stat-card warn">
        <div class="stat-label">紧急（1 级）</div>
        <div class="stat-value">{{ urgentCount }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">重要（2 级）</div>
        <div class="stat-value">{{ importantCount }}</div>
      </li>
    </ul>

    <el-alert
      v-if="alarm.errorMessage != null"
      :title="alarm.errorMessage ?? ''"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <div class="panel-head">
        <div class="filter-bar">
          <el-input
            v-model.trim="keyword"
            size="small"
            placeholder="搜索规则、点位或空间"
            clearable
            class="keyword-input"
          />
          <el-select v-model="levelFilter" size="small" style="width: 120px">
            <el-option label="全部级别" value="" />
            <el-option label="1 紧急" value="1" />
            <el-option label="2 重要" value="2" />
            <el-option label="3 一般" value="3" />
            <el-option label="4 提示" value="4" />
          </el-select>
          <el-select v-model="statusFilter" size="small" style="width: 130px">
            <el-option label="全部状态" value="" />
            <el-option label="活动未确认" value="ACTIVE_UNACK" />
            <el-option label="活动已确认" value="ACTIVE_ACK" />
          </el-select>
          <el-select v-model="sourceFilter" size="small" style="width: 110px">
            <el-option label="全部来源" value="" />
            <el-option label="规则触发" value="RULE" />
            <el-option label="AI 分析" value="AI" />
          </el-select>
          <el-select v-model="spaceFilter" size="small" placeholder="全部空间" style="width: 160px">
            <el-option label="全部空间" value="" />
            <el-option
              v-for="space in spaceOptions"
              :key="space.id"
              :label="space.label"
              :value="space.id"
            />
          </el-select>
          <span class="filter-item">
            <span>告警声音</span>
            <el-switch :model-value="alarm.soundEnabled" @change="onSoundChange" />
          </span>
        </div>
        <span class="hint">
          未确认 {{ alarm.unackedCount }} / 活动 {{ alarm.active.length }}，当前显示
          {{ filtered.length }} 条
        </span>
      </div>
      <div class="panel-body">
        <el-table
          v-loading="alarm.loading"
          :data="filtered"
          row-key="id"
          size="small"
          border
          empty-text="当前没有符合条件的活动告警"
          @selection-change="onSelectionChange"
        >
          <el-table-column type="selection" width="46" />
          <el-table-column label="级别" width="90">
            <template #default="{ row }">
              <el-tag :type="levelTagType(row.level)" size="small">{{ levelLabel(row.level) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="触发时间" width="180">
            <template #default="{ row }">{{ formatTime(row.triggeredAt) }}</template>
          </el-table-column>
          <el-table-column label="规则 / 点位" min-width="220">
            <template #default="{ row }">
              <div class="rule-name">{{ row.ruleName ?? '告警规则' }}</div>
              <div class="point-name">
                {{ row.pointName ?? row.pointId }}
                <span v-if="spaceName(row.spaceId) != null" class="space-name">
                  · {{ spaceName(row.spaceId) }}
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="触发值" width="110">
            <template #default="{ row }">{{ row.triggerValue ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="次数" width="80">
            <template #default="{ row }">{{ row.occurrenceCount ?? 1 }}</template>
          </el-table-column>
          <el-table-column label="来源" width="90">
            <template #default="{ row }">
              <span class="hint">{{ sourceLabel(row.source) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="130">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">
                {{ statusLabel(row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="处置备注" min-width="140">
            <template #default="{ row }">
              <span v-if="row.note != null && row.note !== ''" class="note" :title="row.note">
                {{ row.note }}
              </span>
              <span v-else class="empty-inline">—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status === 'ACTIVE_UNACK'"
                link
                type="primary"
                @click="onAck(row)"
              >
                确认
              </el-button>
              <el-button link type="primary" @click="onClose(row)">关闭</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import type { AlarmEventItem } from '@/api/alarm'
import { assetApi, type SpaceNode } from '@/api/assets'
import { useAlarmStore } from '@/stores/alarms'
import { useAuthStore } from '@/stores/auth'

const alarm = useAlarmStore()
const auth = useAuthStore()

const levelFilter = ref('')
const statusFilter = ref('')
const sourceFilter = ref('')
const spaceFilter = ref('')
const keyword = ref('')
const spaceOptions = ref<{ id: string; label: string }[]>([])
const spaceNameById = ref<Record<string, string>>({})

const filtered = computed(() => {
  const text = keyword.value.toLowerCase()
  return alarm.sorted.filter((event) => {
    if (levelFilter.value !== '' && event.level !== Number(levelFilter.value)) {
      return false
    }
    if (statusFilter.value !== '' && event.status !== statusFilter.value) {
      return false
    }
    if (sourceFilter.value !== '' && (event.source ?? 'RULE') !== sourceFilter.value) {
      return false
    }
    if (spaceFilter.value !== '' && (event.spaceId ?? '') !== spaceFilter.value) {
      return false
    }
    if (text === '') {
      return true
    }
    const space = spaceName(event.spaceId) ?? ''
    return (
      (event.ruleName ?? '').toLowerCase().includes(text) ||
      (event.pointName ?? '').toLowerCase().includes(text) ||
      space.toLowerCase().includes(text)
    )
  })
})

const urgentCount = computed(() => alarm.active.filter((event) => event.level === 1).length)

const importantCount = computed(() => alarm.active.filter((event) => event.level === 2).length)

onMounted(async () => {
  alarm.ensurePushListener()
  void loadSpaces()
  await alarm.loadActive()
})

onBeforeUnmount(() => {
  alarm.setSelected([])
})

watch(
  () => auth.activeProjectId,
  () => {
    alarm.setSelected([])
    void loadSpaces()
    void alarm.loadActive()
  },
)

async function loadSpaces(): Promise<void> {
  try {
    const nodes = await assetApi.spaceTree()
    const options: { id: string; label: string }[] = []
    const names: Record<string, string> = {}
    flattenSpaces(nodes, 0, options, names)
    spaceOptions.value = options
    spaceNameById.value = names
  } catch {
    spaceOptions.value = []
    spaceNameById.value = {}
  }
}

function flattenSpaces(
  nodes: SpaceNode[],
  depth: number,
  options: { id: string; label: string }[],
  names: Record<string, string>,
): void {
  for (const node of nodes) {
    options.push({ id: node.id, label: `${'　'.repeat(depth)}${node.name}` })
    names[node.id] = node.name
    if (node.children != null && node.children.length > 0) {
      flattenSpaces(node.children, depth + 1, options, names)
    }
  }
}

function spaceName(spaceId: string | null | undefined): string | null {
  if (spaceId == null) {
    return null
  }
  return spaceNameById.value[spaceId] ?? null
}

async function reload(): Promise<void> {
  await alarm.loadActive()
}

function onSelectionChange(rows: AlarmEventItem[]): void {
  alarm.setSelected(rows.map((event) => event.id))
}

function onSoundChange(value: string | number | boolean): void {
  alarm.setSoundEnabled(value === true)
}

async function onAck(event: AlarmEventItem): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认「${event.ruleName ?? '该告警'}」已接收并开始处置？`,
      '确认告警',
      { type: 'info', confirmButtonText: '确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await alarm.ack(event.id, '人工确认')
    ElMessage.success('告警已确认')
  } catch (error) {
    ElMessage.error(errorMessageOf(error, '确认告警失败'))
  }
}

async function onClose(event: AlarmEventItem): Promise<void> {
  let note = '人工关闭'
  try {
    const result = await ElMessageBox.prompt(
      `关闭「${event.ruleName ?? '该告警'}」后不再参与活动告警统计，请填写处置说明。`,
      '关闭告警',
      {
        type: 'warning',
        confirmButtonText: '关闭告警',
        cancelButtonText: '取消',
        inputValue: '人工关闭',
        inputPlaceholder: '如：现场复位完成',
      },
    )
    note = result.value?.trim() === '' || result.value == null ? '人工关闭' : result.value.trim()
  } catch {
    return
  }
  try {
    await alarm.close(event.id, note)
    ElMessage.success('告警已关闭')
  } catch (error) {
    ElMessage.error(errorMessageOf(error, '关闭告警失败'))
  }
}

async function onBatchAck(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认选中的 ${alarm.selectedIds.length} 条告警已接收并开始处置？`,
      '批量确认',
      { type: 'info', confirmButtonText: '批量确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    const succeeded = await alarm.batchAck('批量确认')
    if (succeeded > 0) {
      ElMessage.success(`已确认 ${succeeded} 条告警`)
    } else {
      ElMessage.warning('没有可确认的告警')
    }
  } catch (error) {
    ElMessage.error(errorMessageOf(error, '批量确认失败'))
  }
}

function errorMessageOf(error: unknown, fallback: string): string {
  return error instanceof Error && error.message !== '' ? error.message : fallback
}

function levelLabel(level: number): string {
  return { 1: '紧急', 2: '重要', 3: '一般', 4: '提示' }[level] ?? String(level)
}

function levelTagType(level: number): 'danger' | 'warning' | 'primary' | 'info' {
  if (level === 1) {
    return 'danger'
  }
  if (level === 2) {
    return 'warning'
  }
  if (level === 3) {
    return 'primary'
  }
  return 'info'
}

function sourceLabel(source: string | undefined): string {
  if (source === 'AI') {
    return 'AI 分析'
  }
  return '规则触发'
}

function statusLabel(status: string): string {
  const labels: Record<string, string> = {
    ACTIVE_UNACK: '活动未确认',
    ACTIVE_ACK: '活动已确认',
    CLEARED_UNACK: '已恢复未确认',
    CLOSED: '已关闭',
  }
  return labels[status] ?? status
}

function statusTagType(status: string): 'danger' | 'warning' | 'success' | 'info' {
  if (status === 'ACTIVE_UNACK') {
    return 'danger'
  }
  if (status === 'ACTIVE_ACK') {
    return 'warning'
  }
  if (status === 'CLOSED') {
    return 'success'
  }
  return 'info'
}

function formatTime(raw: string): string {
  const date = new Date(raw)
  return Number.isNaN(date.getTime()) ? raw : date.toLocaleString()
}
</script>

<style scoped>
.stat-value.danger {
  color: var(--bms-danger);
}

.stat-card.warn .stat-value {
  color: var(--bms-warning);
}

.keyword-input {
  width: 220px;
}

.rule-name {
  font-weight: 500;
}

.point-name {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.space-name {
  color: var(--bms-text-muted);
}

.note {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
  color: var(--bms-text-secondary);
}
</style>
