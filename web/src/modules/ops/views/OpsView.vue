<template>
  <section class="ops-page">
    <header class="page-head">
      <h2 class="page-title">系统运维</h2>
      <span class="hint">网关状态每 30 秒自动刷新（离线 90 秒内可见）</span>
      <span class="spacer" />
      <button v-if="canReadHealth" type="button" class="tool-button" @click="downloadGrafana">
        下载 Grafana 看板
      </button>
      <button type="button" class="tool-button" :disabled="loading" @click="reload()">刷新</button>
    </header>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <section v-if="canReadQuality" class="stats">
      <div class="stat-card">
        <span class="stat-label">网关在线率</span>
        <span class="stat-value">{{ percent(quality?.onlineRate) }}</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">统计点数</span>
        <span class="stat-value">{{ quality?.totalPoints ?? 0 }}</span>
      </div>
      <div class="stat-card warn">
        <span class="stat-label">超时点数</span>
        <span class="stat-value">{{ quality?.stalePoints ?? 0 }}</span>
      </div>
      <div class="stat-card danger">
        <span class="stat-label">通讯失败点数</span>
        <span class="stat-value">{{ quality?.commFailPoints ?? 0 }}</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">越限点数</span>
        <span class="stat-value">{{ quality?.outOfRangePoints ?? 0 }}</span>
      </div>
    </section>

    <section v-if="canReadGateway" class="panel">
      <h3 class="panel-title">网关状态</h3>
      <table class="data-table">
        <thead>
          <tr>
            <th>网关</th>
            <th>状态</th>
            <th>配置版本</th>
            <th>时钟偏差</th>
            <th>积压</th>
            <th>通道状态</th>
            <th>最近心跳</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="gateway in gateways" :key="gateway.gatewayId">
            <td>
              <span class="gateway-name">{{ gateway.name }}</span>
              <span class="gateway-code">{{ gateway.code }}</span>
            </td>
            <td>
              <span class="tag" :class="gateway.online ? 'ok' : 'offline'">
                {{ gateway.online ? '在线' : '离线' }}
              </span>
            </td>
            <td class="mono">
              {{ gateway.appliedConfigVersion ?? '—' }} / {{ gateway.configVersion ?? '—' }}
            </td>
            <td class="mono" :class="{ dangerText: clockAbnormal(gateway) }">
              {{ gateway.clockOffsetMs == null ? '—' : `${gateway.clockOffsetMs} ms` }}
            </td>
            <td class="mono">{{ gateway.backlog ?? 0 }}</td>
            <td>
              <span v-if="gateway.channels.length === 0" class="muted">—</span>
              <span
                v-for="channel in gateway.channels"
                :key="String(channel.id)"
                class="channel-chip"
                :class="{ failed: String(channel.state) !== 'OK' }"
              >
                #{{ channel.id }} {{ channel.state }}
                <template v-if="channel.devFail != null">· 失败 {{ channel.devFail }}</template>
              </span>
            </td>
            <td class="mono">{{ formatTime(gateway.lastSeenAt) }}</td>
          </tr>
          <tr v-if="gateways.length === 0">
            <td colspan="7" class="empty">暂无网关</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="canReadHealth" class="panel">
      <h3 class="panel-title">服务健康</h3>
      <table class="data-table">
        <thead>
          <tr>
            <th>服务</th>
            <th>状态</th>
            <th>版本</th>
            <th>检查时间</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="service in services" :key="service.service">
            <td>{{ service.service }}</td>
            <td>
              <span class="tag" :class="healthClass(service.status)">{{ service.status }}</span>
            </td>
            <td>{{ service.version ?? '—' }}</td>
            <td class="mono">{{ formatTime(service.checkedAt) }}</td>
          </tr>
          <tr v-if="services.length === 0">
            <td colspan="4" class="empty">暂无健康数据</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section class="panel">
      <div class="panel-head">
        <h3 class="panel-title">设备发现采纳</h3>
        <button type="button" class="tool-button" @click="loadDiscovery">刷新结果</button>
      </div>
      <div class="adopt-row">
        <label class="field">
          <span>目标通道 ID</span>
          <input v-model.trim="channelId" type="text" placeholder="channelId" />
        </label>
        <button type="button" class="primary" :disabled="adopting" @click="adopt">
          采纳选中（{{ selectedResultIds.length }}）
        </button>
      </div>
      <table class="data-table">
        <thead>
          <tr>
            <th />
            <th>设备实例</th>
            <th>设备名称</th>
            <th>对象数</th>
            <th>发现时间</th>
            <th>状态</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="result in discoveryResults" :key="result.id">
            <td>
              <input
                v-model="selectedResultIds"
                type="checkbox"
                :value="result.id"
                :disabled="result.adopted"
              />
            </td>
            <td class="mono">{{ result.deviceInstance }}</td>
            <td>{{ result.deviceName ?? '—' }}</td>
            <td class="mono">{{ result.objects?.length ?? 0 }}</td>
            <td class="mono">{{ formatTime(result.discoveredAt) }}</td>
            <td>
              <span class="tag" :class="result.adopted ? 'ok' : 'muted'">
                {{ result.adopted ? '已采纳' : '待采纳' }}
              </span>
            </td>
          </tr>
          <tr v-if="discoveryResults.length === 0">
            <td colspan="6" class="empty">暂无发现结果</td>
          </tr>
        </tbody>
      </table>
    </section>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'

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

const channelId = ref('')

const loading = ref(false)

const adopting = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

let timer: number | null = null

const canReadGateway = computed(() => auth.hasPermission('ops:gateway:read'))

const canReadQuality = computed(() => auth.hasPermission('ops:quality:read'))

const canReadHealth = computed(() => auth.hasPermission('ops:health:read'))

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
  await Promise.all([loadGateways(), loadQuality(), loadHealth(), loadDiscovery()])
  loading.value = false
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
  const to = new Date()
  const from = new Date(to.getTime() - 60 * 60 * 1000)
  try {
    quality.value = await opsApi.dataQuality({
      from: from.toISOString(),
      to: to.toISOString(),
    })
  } catch {
    quality.value = null
  }
}

async function loadHealth(): Promise<void> {
  if (!canReadHealth.value) {
    return
  }
  try {
    services.value = await opsApi.health()
  } catch {
    services.value = []
  }
}

async function loadDiscovery(): Promise<void> {
  try {
    discoveryResults.value = await assetApi.listDiscoveryResults()
  } catch {
    discoveryResults.value = []
  }
}

async function adopt(): Promise<void> {
  if (channelId.value === '' || selectedResultIds.value.length === 0) {
    errorMessage.value = '请填写目标通道 ID 并至少选择一条发现结果'
    return
  }
  adopting.value = true
  errorMessage.value = null
  try {
    const response = await assetApi.adoptDiscoveryResults(selectedResultIds.value, channelId.value)
    notice.value = `已生成通信设备 ${response.fieldDeviceIds.length} 个、点位 ${response.pointIds.length} 个`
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

function healthClass(status: ServiceHealth['status']): string {
  if (status === 'UP') {
    return 'ok'
  }
  return status === 'DEGRADED' ? 'warn' : 'offline'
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
.ops-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head,
.panel-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.page-title,
.panel-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.panel-title {
  font-size: 13px;
}

.spacer {
  flex: 1;
}

.stats {
  display: grid;
  grid-template-columns: repeat(5, minmax(120px, 1fr));
  gap: 10px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.stat-label {
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.stat-value {
  font-size: 20px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.stat-card.warn .stat-value {
  color: #b45309;
}

.stat-card.danger .stat-value {
  color: #b91c1c;
}

.panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.data-table th,
.data-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--bms-border);
  text-align: left;
  vertical-align: top;
}

.data-table th {
  color: var(--bms-text-secondary);
  font-weight: 500;
}

.mono {
  font-variant-numeric: tabular-nums;
}

.gateway-name {
  display: block;
  font-weight: 500;
}

.gateway-code {
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.channel-chip {
  display: inline-block;
  margin: 0 4px 4px 0;
  padding: 1px 6px;
  border-radius: 3px;
  background: #f1f5f9;
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.channel-chip.failed {
  background: #fef2f2;
  color: #b91c1c;
}

.tag {
  padding: 1px 6px;
  border-radius: 3px;
  background: #f1f5f9;
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.tag.ok {
  background: #f0fdf4;
  color: #15803d;
}

.tag.warn {
  background: #fffbeb;
  color: #b45309;
}

.tag.offline {
  background: #fef2f2;
  color: #b91c1c;
}

.tag.muted {
  background: #f1f5f9;
  color: var(--bms-text-secondary);
}

.dangerText {
  color: #b91c1c;
}

.muted {
  color: var(--bms-text-secondary);
}

.adopt-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field input {
  width: 180px;
  padding: 4px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.tool-button,
.primary {
  height: 26px;
  padding: 0 10px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
  cursor: pointer;
}

.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #ffffff;
}

.primary:disabled,
.tool-button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.empty {
  color: var(--bms-text-secondary);
  text-align: center;
}

.hint {
  margin: 0;
  color: var(--bms-text-secondary);
  font-size: 11px;
}

.page-error,
.page-notice {
  margin: 0;
  padding: 8px 12px;
  border-radius: 4px;
  font-size: 13px;
}

.page-error {
  border: 1px solid #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.page-notice {
  border: 1px solid #bbf7d0;
  background: #f0fdf4;
  color: #15803d;
}

@media (max-width: 1100px) {
  .stats {
    grid-template-columns: repeat(2, minmax(120px, 1fr));
  }
}
</style>
