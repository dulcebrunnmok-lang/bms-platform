<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">系统运维</h2>
        <p class="page-subtitle">
          网关状态每 30 秒自动刷新（离线 90 秒内可见），并汇总数据质量与服务健康
        </p>
      </div>
      <div class="toolbar">
        <el-select
          v-if="canReadQuality"
          v-model="qualityWindow"
          size="small"
          style="width: 120px"
          @change="loadQuality"
        >
          <el-option label="近 1 小时" value="1h" />
          <el-option label="近 24 小时" value="24h" />
          <el-option label="近 7 天" value="7d" />
        </el-select>
        <el-button v-if="canReadHealth" @click="downloadGrafana">下载 Grafana 看板</el-button>
        <el-button :loading="loading" @click="reload()">刷新</el-button>
      </div>
    </header>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert v-if="notice != null" :title="notice" type="success" :closable="false" show-icon />

    <ul v-if="canReadQuality" class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">网关在线率</div>
        <div class="stat-value">{{ percent(quality?.onlineRate) }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">统计点数</div>
        <div class="stat-value">{{ quality?.totalPoints ?? 0 }}</div>
      </li>
      <li class="stat-card warn">
        <div class="stat-label">超时点数</div>
        <div class="stat-value">{{ quality?.stalePoints ?? 0 }}</div>
      </li>
      <li class="stat-card danger">
        <div class="stat-label">通讯失败点数</div>
        <div class="stat-value">{{ quality?.commFailPoints ?? 0 }}</div>
      </li>
      <li class="stat-card">
        <div class="stat-label">越限点数</div>
        <div class="stat-value">{{ quality?.outOfRangePoints ?? 0 }}</div>
      </li>
    </ul>

    <section v-if="canReadGateway" class="panel">
      <header class="panel-head">
        <h3 class="panel-title">网关状态</h3>
        <div class="panel-toolbar">
          <span class="filter-item">
            <span>仅看异常</span>
            <el-switch v-model="offlineOnly" size="small" />
          </span>
          <span class="panel-hint">
            在线 {{ onlineCount }} / {{ gateways.length }}，异常 {{ gateways.length - onlineCount }}
          </span>
        </div>
      </header>
      <div class="panel-body">
        <el-table
          v-loading="loading"
          :data="visibleGateways"
          size="small"
          border
          empty-text="暂无网关"
        >
          <el-table-column label="网关" min-width="150">
            <template #default="{ row }">
              <span class="gateway-name">{{ row.name }}</span>
              <span class="gateway-code mono">{{ row.code }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.online ? 'success' : 'danger'">
                {{ row.online ? '在线' : '离线' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="配置版本" width="110">
            <template #default="{ row }">
              <span class="mono">
                {{ row.appliedConfigVersion ?? '—' }} / {{ row.configVersion ?? '—' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="时钟偏差" width="110">
            <template #default="{ row }">
              <span class="mono" :class="{ dangerText: clockAbnormal(row) }">
                {{ row.clockOffsetMs == null ? '—' : `${row.clockOffsetMs} ms` }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="积压" width="80">
            <template #default="{ row }">
              <span class="mono">{{ row.backlog ?? 0 }}</span>
            </template>
          </el-table-column>
          <el-table-column label="通道状态" min-width="220">
            <template #default="{ row }">
              <span v-if="row.channels.length === 0" class="empty-inline">—</span>
              <span
                v-for="channel in row.channels"
                :key="String(channel.id)"
                class="channel-chip"
                :class="{ failed: String(channel.state) !== 'OK' }"
              >
                #{{ channel.id }} {{ channel.state }}
                <template v-if="channel.devFail != null">· 失败 {{ channel.devFail }}</template>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="最近心跳" width="180">
            <template #default="{ row }">
              <span class="mono">{{ formatTime(row.lastSeenAt) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section v-if="canReadHealth" class="panel">
      <header class="panel-head">
        <h3 class="panel-title">服务健康</h3>
        <span class="panel-hint">
          {{ services.length }} 个服务，异常 {{ unhealthyCount }}
        </span>
      </header>
      <div class="panel-body">
        <el-table :data="services" size="small" border empty-text="暂无健康数据">
          <el-table-column prop="service" label="服务" min-width="160" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="
                  row.status === 'UP'
                    ? 'success'
                    : row.status === 'DEGRADED'
                      ? 'warning'
                      : 'danger'
                "
              >
                {{ row.status }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="版本" width="140">
            <template #default="{ row }">{{ row.version ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="检查时间" width="180">
            <template #default="{ row }">
              <span class="mono">{{ formatTime(row.checkedAt) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section class="panel">
      <header class="panel-head">
        <h3 class="panel-title">设备发现采纳</h3>
        <el-button @click="loadDiscovery">刷新结果</el-button>
      </header>
      <div class="panel-body">
        <el-form label-width="88px" class="adopt-form">
          <el-form-item label="目标网关">
            <el-select
              v-model="gatewayId"
              placeholder="选择网关"
              style="width: 220px"
              @change="onGatewayChange"
            >
              <el-option
                v-for="gateway in gatewayOptions"
                :key="gateway.id"
                :label="gateway.name"
                :value="gateway.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="目标通道">
            <el-select
              v-model="channelId"
              placeholder="选择通道"
              style="width: 220px"
              :disabled="gatewayId === ''"
            >
              <el-option
                v-for="channel in channelOptions"
                :key="channel.id"
                :label="`${channel.name}（${channel.protocol}）`"
                :value="channel.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item class="adopt-action">
            <el-button
              type="primary"
              :loading="adopting"
              :disabled="channelId === '' || selectedResultIds.length === 0"
              @click="adopt"
            >
              采纳选中（{{ selectedResultIds.length }}）
            </el-button>
          </el-form-item>
        </el-form>

        <el-table :data="discoveryResults" size="small" border empty-text="暂无发现结果">
          <el-table-column width="46">
            <template #default="{ row }">
              <el-checkbox v-model="selectedResultIds" :value="row.id" :disabled="row.adopted" />
            </template>
          </el-table-column>
          <el-table-column label="设备实例" width="110">
            <template #default="{ row }">
              <span class="mono">{{ row.deviceInstance }}</span>
            </template>
          </el-table-column>
          <el-table-column label="设备名称" min-width="160">
            <template #default="{ row }">{{ row.deviceName ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="对象数" width="90">
            <template #default="{ row }">
              <span class="mono">{{ row.objects?.length ?? 0 }}</span>
            </template>
          </el-table-column>
          <el-table-column label="发现时间" width="180">
            <template #default="{ row }">
              <span class="mono">{{ formatTime(row.discoveredAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.adopted ? 'success' : 'info'">
                {{ row.adopted ? '已采纳' : '待采纳' }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

import { assetApi, type DiscoveryResult } from '@/api/assets'
import { ApiError } from '@/api/http'
import { opsApi, type DataQuality, type GatewayStatus, type ServiceHealth } from '@/api/ops'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const gateways = ref<GatewayStatus[]>([])

const services = ref<ServiceHealth[]>([])

const quality = ref<DataQuality | null>(null)

const discoveryResults = ref<DiscoveryResult[]>([])

const selectedResultIds = ref<string[]>([])

const gatewayOptions = ref<{ id: string; name: string }[]>([])

const channelOptions = ref<{ id: string; name: string; protocol: string }[]>([])

const gatewayId = ref('')

const channelId = ref('')

const qualityWindow = ref<'1h' | '24h' | '7d'>('1h')

const offlineOnly = ref(false)

const loading = ref(false)

const adopting = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

let timer: number | null = null

const canReadGateway = computed(() => auth.hasPermission('ops:gateway:read'))

const canReadQuality = computed(() => auth.hasPermission('ops:quality:read'))

const canReadHealth = computed(() => auth.hasPermission('ops:health:read'))

const onlineCount = computed(() => gateways.value.filter((gateway) => gateway.online).length)

/** 仅看异常：离线网关或存在非 OK 通道。 */
const visibleGateways = computed(() => {
  if (!offlineOnly.value) {
    return gateways.value
  }
  return gateways.value.filter(
    (gateway) =>
      !gateway.online || gateway.channels.some((channel) => String(channel.state) !== 'OK'),
  )
})

const unhealthyCount = computed(
  () => services.value.filter((service) => service.status !== 'UP').length,
)

onMounted(() => {
  void reload()
  timer = window.setInterval(() => {
    void loadGateways()
  }, 30000)
})

onUnmounted(() => {
  if (timer != null) {
    window.clearInterval(timer)
  }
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
  await Promise.all([
    loadGateways(),
    loadQuality(),
    loadHealth(),
    loadDiscovery(),
    loadGatewayOptions(),
  ])
  loading.value = false
}

async function loadGatewayOptions(): Promise<void> {
  try {
    const list = await assetApi.listGateways()
    gatewayOptions.value = list.map((gateway) => ({ id: gateway.id, name: gateway.name }))
    if (gatewayId.value === '' && list.length > 0) {
      gatewayId.value = list[0].id
      await onGatewayChange()
    }
  } catch {
    gatewayOptions.value = []
  }
}

async function loadGateways(): Promise<void> {
  if (!canReadGateway.value) {
    return
  }
  try {
    gateways.value = await opsApi.gateways()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function loadQuality(): Promise<void> {
  if (!canReadQuality.value) {
    return
  }
  const hours = qualityWindow.value === '1h' ? 1 : qualityWindow.value === '24h' ? 24 : 168
  const to = new Date()
  const from = new Date(to.getTime() - hours * 60 * 60 * 1000)
  try {
    quality.value = await opsApi.dataQuality({
      from: from.toISOString(),
      to: to.toISOString(),
    })
  } catch (error) {
    quality.value = null
    errorMessage.value ??= toMessage(error)
  }
}

async function loadHealth(): Promise<void> {
  if (!canReadHealth.value) {
    return
  }
  try {
    services.value = await opsApi.health()
  } catch (error) {
    services.value = []
    errorMessage.value ??= toMessage(error)
  }
}

async function loadDiscovery(): Promise<void> {
  try {
    discoveryResults.value = await assetApi.listDiscoveryResults()
  } catch (error) {
    discoveryResults.value = []
    errorMessage.value ??= toMessage(error)
  }
}

async function onGatewayChange(): Promise<void> {
  channelId.value = ''
  channelOptions.value = []
  if (gatewayId.value === '') {
    return
  }
  try {
    const channels = await assetApi.listChannels(gatewayId.value)
    channelOptions.value = channels.map((channel) => ({
      id: channel.id,
      name: channel.name,
      protocol: channel.protocol,
    }))
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function adopt(): Promise<void> {
  if (channelId.value === '' || selectedResultIds.value.length === 0) {
    errorMessage.value = '请选择目标通道并至少选择一条发现结果'
    return
  }
  adopting.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const response = await assetApi.adoptDiscoveryResults(selectedResultIds.value, channelId.value)
    notice.value = `已生成通信设备 ${response.fieldDeviceIds.length} 个、点位 ${response.pointIds.length} 个`
    ElMessage.success('采纳完成，通信设备与点位已生成')
    selectedResultIds.value = []
    await loadDiscovery()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    adopting.value = false
  }
}

async function downloadGrafana(): Promise<void> {
  errorMessage.value = null
  try {
    await opsApi.downloadGrafanaDashboard()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function percent(value: number | undefined): string {
  return value == null ? '—' : `${(value * 100).toFixed(1)}%`
}

function clockAbnormal(gateway: GatewayStatus): boolean {
  return gateway.clockOffsetMs != null && Math.abs(gateway.clockOffsetMs) > 2000
}

function formatTime(value: string | undefined | null): string {
  if (value == null) {
    return '—'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.stat-card.warn .stat-value {
  color: var(--bms-warning);
}

.stat-card.danger .stat-value {
  color: var(--bms-danger);
}

.gateway-name {
  display: block;
  font-weight: 500;
}

.gateway-code {
  display: block;
  font-size: 11px;
}

.channel-chip {
  display: inline-block;
  margin: 0 4px 4px 0;
  padding: 1px 6px;
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.channel-chip.failed {
  background: var(--bms-danger-soft);
  color: var(--bms-danger);
}

.dangerText {
  color: var(--bms-danger);
}

.adopt-form {
  display: grid;
  grid-template-columns: repeat(3, minmax(180px, 260px));
  gap: 0 12px;
  align-items: start;
}

.adopt-action {
  margin-bottom: 18px;
}

@media (max-width: 900px) {
  .adopt-form {
    grid-template-columns: 1fr;
  }
}
</style>
