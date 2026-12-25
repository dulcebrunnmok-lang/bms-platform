<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">活动告警</h2>
        <p class="page-subtitle">实时接收告警推送，按级别确认或关闭未处理的告警</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="alarm.loading" @click="reload">刷新</el-button>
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
      <li class="stat-card">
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
          <el-select v-model="levelFilter" placeholder="全部级别" style="width: 140px">
            <el-option label="全部级别" value="" />
            <el-option label="1 紧急" value="1" />
            <el-option label="2 重要" value="2" />
            <el-option label="3 一般" value="3" />
            <el-option label="4 提示" value="4" />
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
          empty-text="当前没有活动告警"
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
              <div class="point-name">{{ row.pointName ?? row.pointId }}</div>
            </template>
          </el-table-column>
          <el-table-column label="触发值" width="110">
            <template #default="{ row }">{{ row.triggerValue ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="次数" width="80">
            <template #default="{ row }">{{ row.occurrenceCount ?? 1 }}</template>
          </el-table-column>
          <el-table-column label="状态" width="130">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">
                {{ statusLabel(row.status) }}
              </el-tag>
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

import type { AlarmEventItem } from '@/api/alarm'
import { useAlarmStore } from '@/stores/alarms'
import { useAuthStore } from '@/stores/auth'

const alarm = useAlarmStore()
const auth = useAuthStore()

const levelFilter = ref('')

const filtered = computed(() =>
  levelFilter.value === ''
    ? alarm.sorted
    : alarm.sorted.filter((event) => event.level === Number(levelFilter.value)),
)

const urgentCount = computed(() => alarm.active.filter((event) => event.level === 1).length)

const importantCount = computed(() => alarm.active.filter((event) => event.level === 2).length)

onMounted(async () => {
  alarm.ensurePushListener()
  await alarm.loadActive()
})

onBeforeUnmount(() => {
  alarm.setSelected([])
})

watch(
  () => auth.activeProjectId,
  () => {
    alarm.setSelected([])
    void alarm.loadActive()
  },
)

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
    await alarm.ack(event.id)
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '确认告警失败')
  }
}

async function onClose(event: AlarmEventItem): Promise<void> {
  if (!window.confirm(`确认关闭“${event.ruleName ?? '该告警'}”吗？关闭后不再参与活动告警统计。`)) {
    return
  }
  try {
    await alarm.close(event.id, '人工关闭')
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '关闭告警失败')
  }
}

async function onBatchAck(): Promise<void> {
  try {
    const succeeded = await alarm.batchAck('批量确认')
    if (succeeded > 0) {
      window.alert(`已确认 ${succeeded} 条告警`)
    }
  } catch (error) {
    window.alert(error instanceof Error ? error.message : '批量确认失败')
  }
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

.rule-name {
  font-weight: 500;
}

.point-name {
  font-size: 12px;
  color: var(--bms-text-secondary);
}
</style>
