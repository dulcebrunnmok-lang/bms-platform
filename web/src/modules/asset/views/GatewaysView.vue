<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">采集配置</h2>
        <p class="page-subtitle">维护网关、通道与现场设备，并发起设备自动发现</p>
      </div>
      <div class="toolbar">
        <el-button @click="loadGateways">刷新</el-button>
        <el-button type="primary" @click="openGatewayDialog()">新增网关</el-button>
      </div>
    </header>

    <div class="layout">
      <aside class="panel gateway-panel">
        <div class="panel-head">
          <h3 class="panel-title">网关</h3>
          <span class="hint">{{ gateways.length }} 台</span>
        </div>
        <ul class="gateway-list">
          <li
            v-for="gateway in gateways"
            :key="gateway.id"
            class="gateway-item"
            :class="{ active: gateway.id === selectedGatewayId }"
            @click="selectGateway(gateway.id)"
          >
            <div class="gateway-main">
              <strong>{{ gateway.name }}</strong>
              <span class="mono">{{ gateway.code }}</span>
            </div>
            <div class="gateway-meta">
              <span :class="['status', gateway.status === 'ONLINE' ? 'online' : 'offline']">
                {{ gateway.status === 'ONLINE' ? '在线' : '离线' }}
              </span>
              <span class="mono">v{{ gateway.configVersion ?? 0 }}</span>
            </div>
            <div class="gateway-actions">
              <el-button link size="small" type="primary" @click.stop="openGatewayDialog(gateway)">
                编辑
              </el-button>
              <el-button link size="small" type="danger" @click.stop="removeGateway(gateway)">
                删除
              </el-button>
            </div>
          </li>
          <li v-if="gateways.length === 0" class="empty">暂无网关</li>
        </ul>
      </aside>

      <section class="panel main-panel">
        <el-tabs v-model="activeTab">
          <el-tab-pane label="通道" name="channel">
            <div class="toolbar tab-toolbar">
              <span class="hint">网关：{{ selectedGateway?.name ?? '未选择' }}</span>
              <span class="spacer" />
              <el-button :disabled="selectedGatewayId == null" @click="loadChannels">刷新</el-button>
              <el-button type="primary" :disabled="selectedGatewayId == null" @click="openChannelDialog()">
                新增通道
              </el-button>
            </div>
            <el-table :data="channels" size="small" border empty-text="该网关暂无通道">
              <el-table-column prop="name" label="名称" min-width="140" />
              <el-table-column prop="protocol" label="协议" width="120" />
              <el-table-column label="参数" min-width="200">
                <template #default="{ row }">
                  <span class="mono">{{ JSON.stringify(row.params) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="启用" width="80">
                <template #default="{ row }">{{ row.enabled ? '是' : '否' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="130" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openChannelDialog(row)">编辑</el-button>
                  <el-button link type="danger" @click="removeChannel(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="通信设备" name="device">
            <div class="toolbar tab-toolbar">
              <el-select
                v-model="selectedChannelId"
                clearable
                placeholder="全部通道"
                style="width: 200px"
                @change="loadFieldDevices"
              >
                <el-option v-for="item in channels" :key="item.id" :label="item.name" :value="item.id" />
              </el-select>
              <span class="spacer" />
              <el-button type="primary" :disabled="selectedGatewayId == null" @click="openDeviceDialog()">
                新增通信设备
              </el-button>
            </div>
            <el-table :data="fieldDevices" size="small" border empty-text="暂无通信设备">
              <el-table-column prop="name" label="名称" min-width="140" />
              <el-table-column prop="vendor" label="厂商" width="120" />
              <el-table-column prop="model" label="型号" width="120" />
              <el-table-column label="地址" min-width="180">
                <template #default="{ row }">
                  <span class="mono">{{ JSON.stringify(row.address) }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="defaultPollS" label="轮询(s)" width="90" />
              <el-table-column label="操作" width="130" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openDeviceDialog(row)">编辑</el-button>
                  <el-button link type="danger" @click="removeDevice(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="自动发现" name="discovery">
            <div class="toolbar tab-toolbar">
              <el-select
                v-model="discoverChannelId"
                placeholder="选择 BACnet 通道"
                style="width: 200px"
              >
                <el-option
                  v-for="item in bacnetChannels"
                  :key="item.id"
                  :label="item.name"
                  :value="item.id"
                />
              </el-select>
              <el-button
                type="primary"
                :disabled="selectedGatewayId == null || discoverChannelId == null"
                :loading="discovering"
                @click="startDiscovery"
              >
                发起 Who-Is 发现
              </el-button>
              <span class="spacer" />
              <el-button @click="loadDiscoveries">刷新结果</el-button>
              <el-button
                type="primary"
                :disabled="selectedDiscoveries.length === 0 || selectedChannelId == null"
                @click="adoptDiscoveries"
              >
                采纳选中设备
              </el-button>
            </div>
            <el-table
              :data="discoveries"
              size="small"
              border
              empty-text="暂无发现结果，先发起发现或等待网关上报"
              @selection-change="onDiscoverySelect"
            >
              <el-table-column type="selection" width="46" :selectable="isSelectable" />
              <el-table-column prop="deviceInstance" label="实例号" width="100" />
              <el-table-column prop="deviceName" label="设备名称" min-width="160" />
              <el-table-column label="对象数" width="90">
                <template #default="{ row }">{{ row.objects?.length ?? 0 }}</template>
              </el-table-column>
              <el-table-column label="状态" width="90">
                <template #default="{ row }">{{ row.adopted ? '已采纳' : '待处理' }}</template>
              </el-table-column>
              <el-table-column prop="discoveredAt" label="发现时间" width="190" />
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </section>
    </div>

    <el-dialog v-model="gatewayDialog" :title="gatewayForm.id == null ? '新增网关' : '编辑网关'" width="480px">
      <el-form :model="gatewayForm" label-width="96px">
        <el-form-item label="编码" required>
          <el-input v-model="gatewayForm.code" placeholder="小写字母、数字与连字符，如 gw-01" />
        </el-form-item>
        <el-form-item label="名称" required><el-input v-model="gatewayForm.name" /></el-form-item>
        <el-form-item label="所属空间">
          <el-select v-model="gatewayForm.spaceId" clearable style="width: 100%">
            <el-option v-for="node in spaces" :key="node.id" :label="node.path ?? node.name" :value="node.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="证书指纹">
          <el-input v-model="gatewayForm.certFingerprint" placeholder="可选，用于 mTLS 绑定" />
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="gatewayForm.enabled" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="gatewayDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveGateway">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="channelDialog" :title="channelForm.id == null ? '新增通道' : '编辑通道'" width="520px">
      <el-form :model="channelForm" label-width="96px">
        <el-form-item label="名称" required><el-input v-model="channelForm.name" /></el-form-item>
        <el-form-item label="协议" required>
          <el-select v-model="channelForm.protocol" style="width: 100%">
            <el-option v-for="item in protocols" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="参数" required>
          <el-input
            v-model="channelParamsText"
            type="textarea"
            :rows="4"
            placeholder='JSON，如 {"udpPort":47808} 或 {"host":"10.0.0.10","port":502}'
          />
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="channelForm.enabled" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="channelDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveChannel">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="deviceDialog" :title="deviceForm.id == null ? '新增通信设备' : '编辑通信设备'" width="520px">
      <el-form :model="deviceForm" label-width="96px">
        <el-form-item label="所属通道" required>
          <el-select v-model="deviceForm.channelId" style="width: 100%">
            <el-option v-for="item in channels" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称" required><el-input v-model="deviceForm.name" /></el-form-item>
        <el-form-item label="地址" required>
          <el-input
            v-model="deviceAddressText"
            type="textarea"
            :rows="3"
            placeholder='JSON，如 {"deviceInstance":1001} 或 {"slaveId":1}'
          />
        </el-form-item>
        <el-form-item label="厂商"><el-input v-model="deviceForm.vendor" /></el-form-item>
        <el-form-item label="型号"><el-input v-model="deviceForm.model" /></el-form-item>
        <el-form-item label="轮询(s)">
          <el-input-number v-model="deviceForm.defaultPollS" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="deviceForm.enabled" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deviceDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDevice">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { assetApi } from '@/api/assets'
import {
  assetAdminApi,
  type Channel,
  type DiscoveryResult,
  type FieldDevice,
  type Gateway,
  type SpaceNode,
} from '@/api/assetAdmin'

const protocols = [
  { value: 'BACNET_IP', label: 'BACnet/IP' },
  { value: 'MODBUS_TCP', label: 'Modbus TCP' },
  { value: 'MODBUS_RTU', label: 'Modbus RTU' },
  { value: 'OPC_UA', label: 'OPC UA' },
  { value: 'DLT645', label: 'DL/T 645' },
]

const gateways = ref<Gateway[]>([])
const channels = ref<Channel[]>([])
const fieldDevices = ref<FieldDevice[]>([])
const discoveries = ref<DiscoveryResult[]>([])
const spaces = ref<SpaceNode[]>([])
const selectedGatewayId = ref<string | null>(null)
const selectedChannelId = ref<string | null>(null)
const discoverChannelId = ref<string | null>(null)
const selectedDiscoveries = ref<DiscoveryResult[]>([])
const activeTab = ref('channel')
const saving = ref(false)
const discovering = ref(false)

const gatewayDialog = ref(false)
const channelDialog = ref(false)
const deviceDialog = ref(false)

const gatewayForm = reactive<{
  id: string | null
  code: string
  name: string
  spaceId: string | null
  certFingerprint: string
  enabled: boolean
  version: number | null
}>({
  id: null,
  code: '',
  name: '',
  spaceId: null,
  certFingerprint: '',
  enabled: true,
  version: null,
})

const channelForm = reactive<{
  id: string | null
  name: string
  protocol: string
  enabled: boolean
}>({ id: null, name: '', protocol: 'BACNET_IP', enabled: true })

const channelParamsText = ref('')

const deviceForm = reactive<{
  id: string | null
  channelId: string | null
  name: string
  vendor: string
  model: string
  defaultPollS: number | null
  enabled: boolean
}>({
  id: null,
  channelId: null,
  name: '',
  vendor: '',
  model: '',
  defaultPollS: 30,
  enabled: true,
})

const deviceAddressText = ref('')

const selectedGateway = computed(
  () => gateways.value.find((item) => item.id === selectedGatewayId.value) ?? null,
)

const bacnetChannels = computed(() =>
  channels.value.filter((item) => item.protocol === 'BACNET_IP'),
)

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}

async function loadGateways(): Promise<void> {
  try {
    gateways.value = await assetApi.listGateways()
    if (selectedGatewayId.value == null && gateways.value.length > 0) {
      await selectGateway(gateways.value[0].id)
    }
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function selectGateway(id: string): Promise<void> {
  selectedGatewayId.value = id
  selectedChannelId.value = null
  await Promise.all([loadChannels(), loadFieldDevices(), loadDiscoveries()])
}

async function loadChannels(): Promise<void> {
  if (selectedGatewayId.value == null) {
    channels.value = []
    return
  }
  try {
    channels.value = (await assetApi.listChannels(selectedGatewayId.value)) as unknown as Channel[]
    if (discoverChannelId.value == null && bacnetChannels.value.length > 0) {
      discoverChannelId.value = bacnetChannels.value[0].id
    }
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadFieldDevices(): Promise<void> {
  try {
    fieldDevices.value = await assetApi.listFieldDevices(selectedChannelId.value ?? undefined)
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadDiscoveries(): Promise<void> {
  if (selectedGatewayId.value == null) {
    discoveries.value = []
    return
  }
  try {
    discoveries.value = await assetApi.listDiscoveryResults(selectedGatewayId.value)
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadSpaces(): Promise<void> {
  try {
    spaces.value = (await assetApi.spaceTree()) as unknown as SpaceNode[]
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

function openGatewayDialog(gateway?: Gateway): void {
  gatewayForm.id = gateway?.id ?? null
  gatewayForm.code = gateway?.code ?? ''
  gatewayForm.name = gateway?.name ?? ''
  gatewayForm.spaceId = gateway?.spaceId ?? null
  gatewayForm.certFingerprint = gateway?.certFingerprint ?? ''
  gatewayForm.enabled = gateway?.enabled !== false
  gatewayForm.version = gateway?.version ?? null
  gatewayDialog.value = true
}

async function saveGateway(): Promise<void> {
  if (gatewayForm.code.trim() === '' || gatewayForm.name.trim() === '') {
    ElMessage.warning('请填写编码与名称')
    return
  }
  saving.value = true
  try {
    const body = {
      code: gatewayForm.code.trim(),
      name: gatewayForm.name.trim(),
      spaceId: gatewayForm.spaceId,
      certFingerprint: gatewayForm.certFingerprint.trim() === '' ? null : gatewayForm.certFingerprint.trim(),
      enabled: gatewayForm.enabled,
      version: gatewayForm.version,
    }
    if (gatewayForm.id == null) {
      await assetAdminApi.createGateway(body)
    } else {
      await assetAdminApi.updateGateway(gatewayForm.id, body)
    }
    gatewayDialog.value = false
    ElMessage.success('网关已保存')
    await loadGateways()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removeGateway(gateway: Gateway): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除网关「${gateway.name}」？`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteGateway(gateway.id)
    ElMessage.success('已删除')
    if (selectedGatewayId.value === gateway.id) {
      selectedGatewayId.value = null
      channels.value = []
      fieldDevices.value = []
      discoveries.value = []
    }
    await loadGateways()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

function openChannelDialog(channel?: Channel): void {
  channelForm.id = channel?.id ?? null
  channelForm.name = channel?.name ?? ''
  channelForm.protocol = channel?.protocol ?? 'BACNET_IP'
  channelForm.enabled = channel?.enabled !== false
  channelParamsText.value =
    channel?.params == null ? (channelForm.protocol === 'BACNET_IP' ? '{"udpPort":47808}' : '{}') : JSON.stringify(channel.params)
  channelDialog.value = true
}

async function saveChannel(): Promise<void> {
  if (selectedGatewayId.value == null) {
    ElMessage.warning('请先选择网关')
    return
  }
  if (channelForm.name.trim() === '') {
    ElMessage.warning('请填写通道名称')
    return
  }
  let params: Record<string, unknown>
  try {
    params = JSON.parse(channelParamsText.value) as Record<string, unknown>
  } catch {
    ElMessage.error('通道参数不是合法 JSON')
    return
  }
  saving.value = true
  try {
    const body = {
      gatewayId: selectedGatewayId.value,
      name: channelForm.name.trim(),
      protocol: channelForm.protocol,
      params,
      enabled: channelForm.enabled,
    }
    if (channelForm.id == null) {
      await assetAdminApi.createChannel(body)
    } else {
      await assetAdminApi.updateChannel(channelForm.id, body)
    }
    channelDialog.value = false
    ElMessage.success('通道已保存')
    await loadChannels()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removeChannel(channel: Channel): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除通道「${channel.name}」？`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteChannel(channel.id)
    ElMessage.success('已删除')
    await loadChannels()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

function openDeviceDialog(device?: FieldDevice): void {
  deviceForm.id = device?.id ?? null
  deviceForm.channelId = device?.channelId ?? selectedChannelId.value ?? channels.value[0]?.id ?? null
  deviceForm.name = device?.name ?? ''
  deviceForm.vendor = device?.vendor ?? ''
  deviceForm.model = device?.model ?? ''
  deviceForm.defaultPollS = device?.defaultPollS ?? 30
  deviceForm.enabled = device?.enabled !== false
  deviceAddressText.value = device?.address == null ? '{}' : JSON.stringify(device.address)
  deviceDialog.value = true
}

async function saveDevice(): Promise<void> {
  if (deviceForm.channelId == null) {
    ElMessage.warning('请选择通道')
    return
  }
  if (deviceForm.name.trim() === '') {
    ElMessage.warning('请填写设备名称')
    return
  }
  let address: Record<string, unknown>
  try {
    address = JSON.parse(deviceAddressText.value) as Record<string, unknown>
  } catch {
    ElMessage.error('设备地址不是合法 JSON')
    return
  }
  saving.value = true
  try {
    const body = {
      channelId: deviceForm.channelId,
      name: deviceForm.name.trim(),
      address,
      vendor: deviceForm.vendor.trim() === '' ? null : deviceForm.vendor.trim(),
      model: deviceForm.model.trim() === '' ? null : deviceForm.model.trim(),
      defaultPollS: deviceForm.defaultPollS,
      enabled: deviceForm.enabled,
    }
    if (deviceForm.id == null) {
      await assetAdminApi.createFieldDevice(body)
    } else {
      await assetAdminApi.updateFieldDevice(deviceForm.id, body)
    }
    deviceDialog.value = false
    ElMessage.success('通信设备已保存')
    await loadFieldDevices()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removeDevice(device: FieldDevice): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除通信设备「${device.name}」？`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteFieldDevice(device.id)
    ElMessage.success('已删除')
    await loadFieldDevices()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

async function startDiscovery(): Promise<void> {
  if (selectedGatewayId.value == null || discoverChannelId.value == null) {
    ElMessage.warning('请选择网关与通道')
    return
  }
  discovering.value = true
  try {
    const { apiRequest } = await import('@/api/http')
    await apiRequest<{ reqId: string }>(`/api/v1/gateways/${selectedGatewayId.value}:discover`, {
      method: 'POST',
      body: { channelId: discoverChannelId.value, kind: 'BACNET_WHOIS', params: {} },
    })
    ElMessage.success('发现指令已下发，稍后刷新结果')
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    discovering.value = false
  }
}

function onDiscoverySelect(rows: DiscoveryResult[]): void {
  selectedDiscoveries.value = rows
}

function isSelectable(row: DiscoveryResult): boolean {
  return !row.adopted
}

async function adoptDiscoveries(): Promise<void> {
  if (selectedChannelId.value == null) {
    ElMessage.warning('请先在“通信设备”页选择所属通道')
    return
  }
  try {
    await assetAdminApi.adoptDiscovery(
      selectedDiscoveries.value.map((item) => item.id),
      selectedChannelId.value,
    )
    ElMessage.success('已采纳，生成通信设备与点位')
    await Promise.all([loadDiscoveries(), loadFieldDevices()])
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

onMounted(async () => {
  await Promise.all([loadGateways(), loadSpaces()])
})
</script>

<style scoped>
.layout {
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.gateway-panel {
  min-height: 520px;
}

.gateway-list {
  margin: 0;
  padding: 6px;
  list-style: none;
  max-height: 600px;
  overflow: auto;
}

.gateway-item {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 8px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
}

.gateway-item:hover {
  background: var(--bms-bg-muted);
}

.gateway-item.active {
  background: var(--bms-primary-soft);
}

.gateway-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.35;
}

.gateway-main strong {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.gateway-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: flex-end;
  font-size: 12px;
}

.status {
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
}

.status.online {
  background: var(--bms-success-soft);
  color: var(--bms-success);
}

.status.offline {
  background: var(--bms-bg-muted);
  color: var(--bms-text-muted);
}

.gateway-actions {
  grid-column: 1 / -1;
  display: none;
}

.gateway-item:hover .gateway-actions {
  display: flex;
}

.main-panel {
  padding: 4px 16px 16px;
  min-height: 520px;
}

.tab-toolbar {
  margin-bottom: 12px;
}

.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.spacer {
  flex: 1;
}
</style>
