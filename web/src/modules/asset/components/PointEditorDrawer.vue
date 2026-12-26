<template>
  <el-drawer
    :model-value="modelValue"
    :title="isEdit ? '编辑点位' : '新建点位'"
    size="720px"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
    @open="initialize"
  >
    <div v-loading="referenceLoading" class="point-editor">
      <el-alert
        v-if="!isEdit"
        title="先完成基础与采集配置；允许写入后请按现场风险确认控制级别，首次开放默认 L3。"
        type="info"
        :closable="false"
        show-icon
        class="editor-tip"
      />

      <el-form label-position="top" @submit.prevent>
        <el-tabs v-model="activeTab" class="editor-tabs">
          <el-tab-pane label="基础信息" name="basic">
            <section class="form-section">
              <div class="section-heading">
                <h4>标识与归属</h4>
                <p>编码在项目内唯一；点位至少归属一个空间或逻辑设备。</p>
              </div>
              <el-row :gutter="16">
                <el-col :span="12">
                  <el-form-item label="点位编码" required>
                    <el-input v-model="form.code" maxlength="96" placeholder="如 AHU01_SAT" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="点位名称" required>
                    <el-input v-model="form.name" maxlength="128" placeholder="如 1 号空调箱送风温度" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="所属空间">
                    <el-select v-model="form.spaceId" clearable filterable placeholder="选择空间" style="width: 100%">
                      <el-option
                        v-for="space in spaces"
                        :key="space.id"
                        :label="space.code + ' · ' + space.name"
                        :value="space.id"
                      />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="逻辑设备">
                    <el-select
                      v-model="form.equipId"
                      clearable
                      filterable
                      remote
                      :remote-method="searchEquipments"
                      :loading="equipmentLoading"
                      placeholder="输入编码或名称检索"
                      style="width: 100%"
                      @focus="searchEquipments('')"
                    >
                      <el-option
                        v-for="equipment in equipmentOptions"
                        :key="equipment.id"
                        :label="`${equipment.code} · ${equipment.name}`"
                        :value="equipment.id"
                      />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="数据来源" required>
                    <el-select v-model="form.sourceType" style="width: 100%">
                      <el-option label="现场采集" value="FIELD" />
                      <el-option label="计算点" value="VIRTUAL" />
                      <el-option label="人工录入" value="MANUAL" />
                      <el-option label="外部数据" value="EXTERNAL" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="值类型" required>
                    <el-select v-model="form.valueType" :disabled="isEdit" style="width: 100%">
                      <el-option label="模拟量" value="ANALOG" />
                      <el-option label="数字量" value="DIGITAL" />
                      <el-option label="枚举" value="ENUM" />
                      <el-option label="累计量" value="ACCUM" />
                    </el-select>
                    <span v-if="isEdit" class="field-help">创建后不可修改，避免历史数据失去一致性</span>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="工程单位">
                    <el-select v-model="form.unit" clearable filterable placeholder="选择单位" style="width: 100%">
                      <el-option
                        v-for="unit in units"
                        :key="unit.code"
                        :label="`${unit.code}${unit.symbol ? `（${unit.symbol}）` : ''}`"
                        :value="unit.code"
                      />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="显示精度">
                    <el-input-number v-model="form.precision" :min="0" :max="10" placeholder="默认" style="width: 100%" />
                  </el-form-item>
                </el-col>
              </el-row>
              <div class="switch-row">
                <div>
                  <strong>启用点位</strong>
                  <span>停用后不再采集、告警和参与控制</span>
                </div>
                <el-switch v-model="form.enabled" />
              </div>
            </section>
          </el-tab-pane>

          <el-tab-pane label="采集与量程" name="acquisition">
            <section v-if="form.sourceType === 'FIELD'" class="form-section">
              <div class="section-heading">
                <h4>通信设备与协议地址</h4>
                <p>逻辑设备决定业务语义，通信设备决定平台从哪里采集，两者不可混淆。</p>
              </div>
              <el-form-item label="通信设备" required>
                <el-select
                  v-model="form.fieldDeviceId"
                  filterable
                  placeholder="选择已建档的 DDC、PLC 或计量表"
                  style="width: 100%"
                  @change="onDeviceChange"
                >
                  <el-option
                    v-for="device in fieldDevices"
                    :key="device.id"
                    :label="`${device.name}${device.enabled === false ? '（已停用）' : ''}`"
                    :value="device.id"
                  />
                </el-select>
                <span class="field-help">如列表为空，请先在“采集配置”中建立网关、通道与通信设备</span>
              </el-form-item>
              <el-alert
                v-if="selectedProtocol != null"
                :title="`当前协议：${protocolLabel(selectedProtocol)}`"
                :type="selectedProtocol.startsWith('MODBUS') && form.writable ? 'warning' : 'info'"
                :closable="false"
                class="protocol-alert"
              >
                <template v-if="selectedProtocol.startsWith('MODBUS') && form.writable" #default>
                  Modbus 无优先级保护，请确认现场无其他系统写入同一寄存器。
                </template>
              </el-alert>

              <el-row v-if="selectedProtocol === 'BACNET_IP'" :gutter="16" class="address-grid">
                <el-col :span="12">
                  <el-form-item label="对象类型" required>
                    <el-select v-model="bacnet.objectType" style="width: 100%">
                      <el-option v-for="item in bacnetObjectTypes" :key="item" :label="item" :value="item" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="对象实例号" required>
                    <el-input-number v-model="bacnet.objectInstance" :min="0" style="width: 100%" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="属性">
                    <el-input v-model="bacnet.property" placeholder="PRESENT_VALUE" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="数组下标">
                    <el-input-number v-model="bacnet.arrayIndex" :min="0" placeholder="可选" style="width: 100%" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-row v-else-if="selectedProtocol === 'MODBUS_TCP' || selectedProtocol === 'MODBUS_RTU'" :gutter="16">
                <el-col :span="12">
                  <el-form-item label="功能码" required>
                    <el-select v-model="modbus.functionCode" style="width: 100%">
                      <el-option label="1 · 线圈" :value="1" />
                      <el-option label="2 · 离散输入" :value="2" />
                      <el-option label="3 · 保持寄存器" :value="3" />
                      <el-option label="4 · 输入寄存器" :value="4" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="寄存器地址（从 0 开始）" required>
                    <el-input-number v-model="modbus.registerAddress" :min="0" :max="65535" style="width: 100%" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="数据类型" required>
                    <el-select v-model="modbus.dataType" style="width: 100%">
                      <el-option v-for="item in modbusDataTypes" :key="item" :label="item" :value="item" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col v-if="needsByteOrder" :span="12">
                  <el-form-item label="字节序" required>
                    <el-select v-model="modbus.byteOrder" style="width: 100%">
                      <el-option v-for="item in ['ABCD', 'CDAB', 'BADC', 'DCBA']" :key="item" :label="item" :value="item" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col v-if="modbus.dataType === 'bit'" :span="12">
                  <el-form-item label="位下标" required>
                    <el-input-number v-model="modbus.bitIndex" :min="0" :max="15" style="width: 100%" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item v-else-if="selectedProtocol === 'DLT645'" label="8 位数据标识（DI）" required>
                <el-input v-model="dlt645.dataIdentifier" maxlength="8" placeholder="如 00010000（正向有功总电能）" />
              </el-form-item>
              <el-form-item v-else label="协议地址 JSON" required>
                <el-input v-model="rawAddressText" type="textarea" :rows="4" placeholder='如 {"nodeId":"ns=2;s=Channel1.Device1.Tag1"}' />
              </el-form-item>

              <el-divider content-position="left">采集策略</el-divider>
              <el-row :gutter="16">
                <el-col :span="12">
                  <el-form-item label="采集方式">
                    <el-select v-model="form.acquireMode" style="width: 100%">
                      <el-option label="周期轮询" value="POLL" />
                      <el-option label="变化上报（COV）" value="COV" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="轮询周期（秒）">
                    <el-input-number v-model="form.pollS" :min="1" placeholder="使用设备默认值" style="width: 100%" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="存储死区">
                    <el-input-number v-model="form.storeDeadband" :min="0" :step="0.1" style="width: 100%" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="心跳周期（秒）">
                    <el-input-number v-model="form.heartbeatS" :min="0" style="width: 100%" />
                  </el-form-item>
                </el-col>
              </el-row>
              <el-form-item label="工程量换算（高级，JSON）">
                <el-input v-model="transformText" type="textarea" :rows="3" placeholder="留空表示不换算" />
              </el-form-item>
            </section>

            <section v-else-if="form.sourceType === 'VIRTUAL'" class="form-section">
              <div class="section-heading">
                <h4>计算表达式</h4>
                <p>引用格式为 ${点位ID}，保存时校验引用存在性与循环依赖。</p>
              </div>
              <el-form-item label="表达式" required>
                <el-input v-model="form.expression" type="textarea" :rows="5" placeholder="如 (${1900000000000000101} + ${1900000000000000102}) / 2" />
              </el-form-item>
            </section>

            <section v-else class="form-section">
              <el-empty description="人工录入与外部数据点无需配置现场采集地址" :image-size="72" />
            </section>

            <section class="form-section compact-section">
              <div class="section-heading">
                <h4>有效量程与枚举</h4>
                <p>超出有效量程的数据会携带质量异常标记。</p>
              </div>
              <el-row :gutter="16">
                <el-col :span="12">
                  <el-form-item label="有效下限">
                    <el-input-number v-model="form.validMin" style="width: 100%" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="有效上限">
                    <el-input-number v-model="form.validMax" style="width: 100%" />
                  </el-form-item>
                </el-col>
              </el-row>
              <el-form-item v-if="form.valueType === 'ENUM'" label="枚举映射（JSON 对象）">
                <el-input v-model="enumMapText" type="textarea" :rows="3" placeholder='如 {"0":"停止","1":"运行"}' />
              </el-form-item>
            </section>
          </el-tab-pane>

          <el-tab-pane label="语义标签" name="semantic">
            <section class="form-section">
              <div class="section-heading">
                <h4>标准语义</h4>
                <p>语义键由系统自动计算，供告警规则、设备模板、能耗分项和 AI 分析复用。</p>
              </div>
              <el-form-item label="标记标签">
                <el-select
                  v-model="form.markers"
                  multiple
                  filterable
                  allow-create
                  default-first-option
                  placeholder="选择功能、物理量、介质和位置标签"
                  style="width: 100%"
                >
                  <el-option
                    v-for="tag in tagDefs"
                    :key="tag.name"
                    :label="`${tag.name}${tag.labelZh ? ` · ${tag.labelZh}` : ''}`"
                    :value="tag.name"
                  />
                </el-select>
              </el-form-item>
              <div v-if="point?.semanticKey" class="semantic-preview">
                <span>当前语义键</span>
                <code>{{ point.semanticKey }}</code>
                <span v-if="point.brickClass" class="brick-class">{{ point.brickClass }}</span>
              </div>
              <el-form-item label="值标签（JSON 对象）">
                <el-input v-model="tagValuesText" type="textarea" :rows="4" placeholder='如 {"floorNo":3,"location":"东区"}' />
              </el-form-item>
            </section>
          </el-tab-pane>

          <el-tab-pane label="控制安全" name="control">
            <section class="form-section">
              <div class="switch-row control-switch">
                <div>
                  <strong>允许平台反向控制</strong>
                  <span>仅对确需控制且已完成现场安全确认的点位开放</span>
                </div>
                <el-switch v-model="form.writable" />
              </div>
              <template v-if="form.writable">
                <el-alert
                  title="写点属于高风险操作。L2 需要二次确认，L3 仅允许 UI 人工操作且必须填写原因。"
                  type="warning"
                  :closable="false"
                  show-icon
                  class="editor-tip"
                />
                <el-row :gutter="16">
                  <el-col :span="12">
                    <el-form-item label="控制级别" required>
                      <el-select v-model="writePolicy.level" style="width: 100%" @change="onLevelChange">
                        <el-option label="L1 · 低风险" value="L1" />
                        <el-option label="L2 · 中风险" value="L2" />
                        <el-option label="L3 · 高风险（默认）" value="L3" />
                      </el-select>
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="同点写入最小间隔（秒）">
                      <el-input-number v-model="writePolicy.minIntervalS" :min="0" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="8">
                    <el-form-item label="目标值下限">
                      <el-input-number v-model="writePolicy.min" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="8">
                    <el-form-item label="目标值上限">
                      <el-input-number v-model="writePolicy.max" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="8">
                    <el-form-item label="目标值步长">
                      <el-input-number v-model="writePolicy.step" :min="0" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col v-if="selectedProtocol === 'BACNET_IP'" :span="12">
                    <el-form-item label="BACnet 写优先级">
                      <el-input-number v-model="writePolicy.bacnetPriority" :min="8" :max="16" style="width: 100%" />
                      <span class="field-help">平台永远禁止使用 1～7</span>
                    </el-form-item>
                  </el-col>
                  <el-col :span="selectedProtocol === 'BACNET_IP' ? 12 : 24">
                    <el-form-item label="允许的指令来源">
                      <el-checkbox-group v-model="writePolicy.allowedSources" :disabled="writePolicy.level === 'L3'">
                        <el-checkbox v-for="source in availableSources" :key="source" :value="source">
                          {{ sourceLabel(source) }}
                        </el-checkbox>
                      </el-checkbox-group>
                    </el-form-item>
                  </el-col>
                </el-row>
                <el-form-item v-if="form.valueType === 'DIGITAL' || form.valueType === 'ENUM'" label="允许值清单">
                  <el-input v-model="allowedValuesText" placeholder="逗号分隔，如 0,1；留空表示不限制" />
                </el-form-item>
                <el-divider content-position="left">回读确认</el-divider>
                <el-row :gutter="16">
                  <el-col :span="8">
                    <el-form-item label="回读延迟（毫秒）">
                      <el-input-number v-model="writePolicy.readbackDelayMs" :min="0" :step="100" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="8">
                    <el-form-item label="允许偏差">
                      <el-input-number v-model="writePolicy.readbackTolerance" :min="0" :step="0.1" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="8">
                    <el-form-item label="回读超时（毫秒）">
                      <el-input-number v-model="writePolicy.readbackTimeoutMs" :min="1" :step="1000" style="width: 100%" />
                    </el-form-item>
                  </el-col>
                </el-row>
                <el-form-item label="互锁条件（JSON 数组，高级）">
                  <el-input
                    v-model="interlocksText"
                    type="textarea"
                    :rows="4"
                    placeholder='如 [{"expr":"${100050} == 1","message":"冷冻水泵未运行"}]'
                  />
                </el-form-item>
              </template>
              <el-empty v-else description="当前为只读点位，平台与自动化策略均不能写入" :image-size="80" />
            </section>
          </el-tab-pane>
        </el-tabs>
      </el-form>
    </div>
    <template #footer>
      <div class="drawer-footer">
        <span>{{ isEdit ? `版本 ${form.version ?? 0}` : '保存后立即生成网关配置版本' }}</span>
        <div>
          <el-button @click="emit('update:modelValue', false)">取消</el-button>
          <el-button type="primary" :loading="saving" :disabled="referenceLoading" @click="save">保存点位</el-button>
        </div>
      </div>
    </template>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'

import { assetApi, type FieldDevice as ApiFieldDevice, type TagDef, type UnitDef } from '@/api/assets'
import { assetAdminApi, type Equipment, type Point, type SpaceNode } from '@/api/assetAdmin'

interface Props {
  modelValue: boolean
  point: Point | null
  spaces: SpaceNode[]
  defaultSpaceId: string | null
}

const props = defineProps<Props>()
const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: []
}>()

const activeTab = ref('basic')
const referenceLoading = ref(false)
const equipmentLoading = ref(false)
const saving = ref(false)
const units = ref<UnitDef[]>([])
const tagDefs = ref<TagDef[]>([])
const fieldDevices = ref<ApiFieldDevice[]>([])
const equipmentOptions = ref<Equipment[]>([])
const channelProtocols = ref(new Map<string, string>())
const rawAddressText = ref('')
const transformText = ref('')
const enumMapText = ref('')
const tagValuesText = ref('')
const interlocksText = ref('')
const allowedValuesText = ref('')

const form = reactive({
  id: null as string | null,
  code: '',
  name: '',
  spaceId: null as string | null,
  equipId: null as string | null,
  sourceType: 'FIELD',
  valueType: 'ANALOG',
  fieldDeviceId: null as string | null,
  expression: '',
  unit: null as string | null,
  precision: null as number | null,
  validMin: null as number | null,
  validMax: null as number | null,
  acquireMode: 'POLL',
  pollS: null as number | null,
  storeDeadband: null as number | null,
  heartbeatS: null as number | null,
  writable: false,
  enabled: true,
  markers: [] as string[],
  version: null as number | null,
})

const bacnet = reactive({
  objectType: 'ANALOG_INPUT',
  objectInstance: 0,
  property: 'PRESENT_VALUE',
  arrayIndex: null as number | null,
})
const modbus = reactive({
  functionCode: 3,
  registerAddress: 0,
  dataType: 'float32',
  byteOrder: 'ABCD',
  bitIndex: 0,
})
const dlt645 = reactive({ dataIdentifier: '00010000' })
const writePolicy = reactive({
  level: 'L3',
  min: null as number | null,
  max: null as number | null,
  step: null as number | null,
  minIntervalS: 10,
  bacnetPriority: 8,
  allowedSources: ['UI'] as string[],
  readbackDelayMs: 2000,
  readbackTolerance: 0.1,
  readbackTimeoutMs: 10000,
})

const isEdit = computed(() => props.point != null)
const needsByteOrder = computed(() => ['int32', 'uint32', 'float32', 'float64'].includes(modbus.dataType))
const selectedProtocol = computed(() => {
  const device = fieldDevices.value.find((item) => item.id === form.fieldDeviceId)
  return device == null ? null : (channelProtocols.value.get(device.channelId) ?? null)
})
const availableSources = computed(() =>
  writePolicy.level === 'L3'
    ? ['UI']
    : writePolicy.level === 'L2'
      ? ['UI', 'SCHEDULE', 'SCENE', 'RULE']
      : ['UI', 'SCHEDULE', 'SCENE', 'RULE', 'API'],
)
const bacnetObjectTypes = [
  'ANALOG_INPUT',
  'ANALOG_OUTPUT',
  'ANALOG_VALUE',
  'BINARY_INPUT',
  'BINARY_OUTPUT',
  'BINARY_VALUE',
  'MULTI_STATE_INPUT',
  'MULTI_STATE_OUTPUT',
  'MULTI_STATE_VALUE',
]
const modbusDataTypes = ['int16', 'uint16', 'int32', 'uint32', 'float32', 'float64', 'bit']

function protocolLabel(protocol: string): string {
  return (
    {
      BACNET_IP: 'BACnet/IP',
      MODBUS_TCP: 'Modbus TCP',
      MODBUS_RTU: 'Modbus RTU',
      OPC_UA: 'OPC UA',
      DLT645: 'DL/T645',
    }[protocol] ?? protocol
  )
}

function sourceLabel(source: string): string {
  return { UI: '人工界面', SCHEDULE: '日程', SCENE: '场景', RULE: '联动规则', API: '开放 API' }[source] ?? source
}

function onLevelChange(): void {
  writePolicy.allowedSources = writePolicy.allowedSources.filter((source) => availableSources.value.includes(source))
  if (writePolicy.level === 'L3' || writePolicy.allowedSources.length === 0) writePolicy.allowedSources = ['UI']
}

function stringify(value: unknown): string {
  return value == null ? '' : JSON.stringify(value, null, 2)
}

function resetForm(): void {
  const point = props.point
  form.id = point?.id ?? null
  form.code = point?.code ?? ''
  form.name = point?.name ?? ''
  form.spaceId = point?.spaceId ?? props.defaultSpaceId
  form.equipId = point?.equipId ?? null
  form.sourceType = point?.sourceType ?? 'FIELD'
  form.valueType = point?.valueType ?? 'ANALOG'
  form.fieldDeviceId = point?.fieldDeviceId ?? null
  form.expression = point?.expression ?? ''
  form.unit = point?.unit ?? null
  form.precision = point?.precision ?? null
  form.validMin = point?.validMin ?? null
  form.validMax = point?.validMax ?? null
  form.acquireMode = point?.acquireMode ?? 'POLL'
  form.pollS = point?.pollS ?? null
  form.storeDeadband = point?.storeDeadband ?? null
  form.heartbeatS = point?.heartbeatS ?? null
  form.writable = point?.writable === true
  form.enabled = point?.enabled !== false
  form.markers = [...(point?.markers ?? [])]
  form.version = point?.version ?? null
  rawAddressText.value = stringify(point?.address)
  transformText.value = stringify(point?.transform)
  enumMapText.value = stringify(point?.enumMap)
  tagValuesText.value = stringify(point?.tagValues)

  const policy = point?.writePolicy ?? {}
  writePolicy.level = String(policy.level ?? 'L3')
  writePolicy.min = numberOrNull(policy.min)
  writePolicy.max = numberOrNull(policy.max)
  writePolicy.step = numberOrNull(policy.step)
  writePolicy.minIntervalS = numberOrNull(policy.minIntervalS) ?? 10
  writePolicy.bacnetPriority = numberOrNull(policy.bacnetPriority) ?? 8
  writePolicy.allowedSources = Array.isArray(policy.allowedSources)
    ? policy.allowedSources.map(String)
    : ['UI']
  const readback = (policy.readback ?? {}) as Record<string, unknown>
  writePolicy.readbackDelayMs = numberOrNull(readback.delayMs) ?? 2000
  writePolicy.readbackTolerance = numberOrNull(readback.tolerance) ?? 0.1
  writePolicy.readbackTimeoutMs = numberOrNull(readback.timeoutMs) ?? 10000
  interlocksText.value = stringify(policy.interlocks)
  allowedValuesText.value = Array.isArray(policy.allowedValues) ? policy.allowedValues.join(',') : ''
}

function numberOrNull(value: unknown): number | null {
  return typeof value === 'number' ? value : null
}

async function initialize(): Promise<void> {
  activeTab.value = 'basic'
  resetForm()
  referenceLoading.value = true
  try {
    const gateways = await assetApi.listGateways()
    const [channels, devices, unitRows, tags] = await Promise.all([
      Promise.all(gateways.map((gateway) => assetApi.listChannels(gateway.id))).then((rows) => rows.flat()),
      assetApi.listFieldDevices(),
      assetApi.listUnits(),
      assetApi.listTagDefs('POINT'),
    ])
    channelProtocols.value = new Map(channels.map((channel) => [channel.id, channel.protocol]))
    fieldDevices.value = devices
    units.value = unitRows
    tagDefs.value = tags
    await searchEquipments('')
    hydrateProtocolAddress(props.point?.address)
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    referenceLoading.value = false
  }
}

async function searchEquipments(keyword: string): Promise<void> {
  equipmentLoading.value = true
  try {
    const result = await assetApi.listEquipments({ keyword: keyword.trim() || undefined, page: 1, size: 50 })
    const rows = result.items as unknown as Equipment[]
    if (form.equipId != null && !rows.some((item) => item.id === form.equipId)) {
      const current = (await assetApi.getEquipment(form.equipId)) as unknown as Equipment
      rows.unshift(current)
    }
    equipmentOptions.value = rows
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    equipmentLoading.value = false
  }
}

function hydrateProtocolAddress(address: Record<string, unknown> | null | undefined): void {
  if (address == null) return
  if (selectedProtocol.value === 'BACNET_IP') {
    bacnet.objectType = String(address.objectType ?? 'ANALOG_INPUT')
    bacnet.objectInstance = Number(address.objectInstance ?? 0)
    bacnet.property = String(address.property ?? 'PRESENT_VALUE')
    bacnet.arrayIndex = numberOrNull(address.arrayIndex)
  } else if (selectedProtocol.value?.startsWith('MODBUS')) {
    modbus.functionCode = Number(address.functionCode ?? 3)
    modbus.registerAddress = Number(address.registerAddress ?? 0)
    modbus.dataType = String(address.dataType ?? 'float32')
    modbus.byteOrder = String(address.byteOrder ?? 'ABCD')
    modbus.bitIndex = Number(address.bitIndex ?? 0)
  } else if (selectedProtocol.value === 'DLT645') {
    dlt645.dataIdentifier = String(address.dataIdentifier ?? '')
  } else {
    rawAddressText.value = stringify(address)
  }
}

function onDeviceChange(): void {
  rawAddressText.value = ''
  bacnet.objectType = 'ANALOG_INPUT'
  bacnet.objectInstance = 0
  bacnet.property = 'PRESENT_VALUE'
  bacnet.arrayIndex = null
  modbus.functionCode = 3
  modbus.registerAddress = 0
  modbus.dataType = 'float32'
  modbus.byteOrder = 'ABCD'
  modbus.bitIndex = 0
  dlt645.dataIdentifier = '00010000'
}

function parseObject(text: string, label: string): Record<string, unknown> | null {
  if (text.trim() === '') return null
  const value = JSON.parse(text) as unknown
  if (value == null || Array.isArray(value) || typeof value !== 'object') {
    throw new Error(`${label}必须是 JSON 对象`)
  }
  return value as Record<string, unknown>
}

function buildAddress(): Record<string, unknown> {
  if (selectedProtocol.value === 'BACNET_IP') {
    const address: Record<string, unknown> = {
      objectType: bacnet.objectType,
      objectInstance: bacnet.objectInstance,
      property: bacnet.property.trim() || 'PRESENT_VALUE',
    }
    if (bacnet.arrayIndex != null) address.arrayIndex = bacnet.arrayIndex
    return address
  }
  if (selectedProtocol.value?.startsWith('MODBUS')) {
    const address: Record<string, unknown> = {
      functionCode: modbus.functionCode,
      registerAddress: modbus.registerAddress,
      dataType: modbus.dataType,
    }
    if (needsByteOrder.value) address.byteOrder = modbus.byteOrder
    if (modbus.dataType === 'bit') address.bitIndex = modbus.bitIndex
    return address
  }
  if (selectedProtocol.value === 'DLT645') {
    if (!/^[0-9A-Fa-f]{8}$/.test(dlt645.dataIdentifier)) {
      throw new Error('DL/T645 数据标识必须是 8 位十六进制字符')
    }
    return { dataIdentifier: dlt645.dataIdentifier.toUpperCase() }
  }
  const address = parseObject(rawAddressText.value, '协议地址')
  if (address == null || Object.keys(address).length === 0) throw new Error('请填写协议地址')
  return address
}

function parseAllowedValues(): Array<number | boolean | null> | null {
  if (allowedValuesText.value.trim() === '') return null
  return allowedValuesText.value.split(/[,，\s]+/).filter(Boolean).map((item) => {
    if (item === 'true') return true
    if (item === 'false') return false
    if (item === 'null') return null
    const value = Number(item)
    if (!Number.isFinite(value)) throw new Error(`允许值“${item}”不是数字或布尔值`)
    return value
  })
}

function buildWritePolicy(): Record<string, unknown> | null {
  if (!form.writable) return null
  if (writePolicy.min != null && writePolicy.max != null && writePolicy.min > writePolicy.max) {
    throw new Error('目标值下限不能大于上限')
  }
  if (writePolicy.step != null && writePolicy.step <= 0) throw new Error('目标值步长必须大于 0')
  if (writePolicy.allowedSources.length === 0) throw new Error('至少允许一个指令来源')
  const policy: Record<string, unknown> = {
    level: writePolicy.level,
    minIntervalS: writePolicy.minIntervalS,
    allowedSources: writePolicy.level === 'L3' ? ['UI'] : writePolicy.allowedSources,
    readback: {
      delayMs: writePolicy.readbackDelayMs,
      tolerance: writePolicy.readbackTolerance,
      timeoutMs: writePolicy.readbackTimeoutMs,
    },
  }
  if (writePolicy.min != null) policy.min = writePolicy.min
  if (writePolicy.max != null) policy.max = writePolicy.max
  if (writePolicy.step != null) policy.step = writePolicy.step
  if (selectedProtocol.value === 'BACNET_IP') policy.bacnetPriority = writePolicy.bacnetPriority
  const allowedValues = parseAllowedValues()
  if (allowedValues != null) policy.allowedValues = allowedValues
  if (interlocksText.value.trim() !== '') {
    const interlocks = JSON.parse(interlocksText.value) as unknown
    if (!Array.isArray(interlocks)) throw new Error('互锁条件必须是 JSON 数组')
    policy.interlocks = interlocks
  }
  return policy
}

async function save(): Promise<void> {
  try {
    if (form.code.trim() === '' || form.name.trim() === '') {
      activeTab.value = 'basic'
      throw new Error('请填写点位编码与名称')
    }
    if (form.spaceId == null && form.equipId == null) {
      activeTab.value = 'basic'
      throw new Error('请选择所属空间或逻辑设备')
    }
    let address: Record<string, unknown> | null = null
    if (form.sourceType === 'FIELD') {
      if (form.fieldDeviceId == null) {
        activeTab.value = 'acquisition'
        throw new Error('现场采集点必须选择通信设备')
      }
      address = buildAddress()
    }
    if (form.sourceType === 'VIRTUAL' && form.expression.trim() === '') {
      activeTab.value = 'acquisition'
      throw new Error('计算点必须填写表达式')
    }
    if (form.validMin != null && form.validMax != null && form.validMin > form.validMax) {
      activeTab.value = 'acquisition'
      throw new Error('有效下限不能大于有效上限')
    }
    const body = {
      code: form.code.trim(),
      name: form.name.trim(),
      spaceId: form.spaceId,
      equipId: form.equipId,
      sourceType: form.sourceType,
      valueType: form.valueType,
      fieldDeviceId: form.sourceType === 'FIELD' ? form.fieldDeviceId : null,
      address,
      expression: form.sourceType === 'VIRTUAL' ? form.expression.trim() : null,
      transform: form.sourceType === 'FIELD' ? parseObject(transformText.value, '工程量换算') : null,
      unit: form.unit,
      precision: form.precision,
      validMin: form.validMin,
      validMax: form.validMax,
      enumMap: form.valueType === 'ENUM' ? parseObject(enumMapText.value, '枚举映射') : null,
      acquireMode: form.sourceType === 'FIELD' ? form.acquireMode : null,
      pollS: form.sourceType === 'FIELD' ? form.pollS : null,
      storeDeadband: form.storeDeadband,
      heartbeatS: form.heartbeatS,
      writable: form.writable,
      writePolicy: buildWritePolicy(),
      markers: form.markers,
      tagValues: parseObject(tagValuesText.value, '值标签'),
      enabled: form.enabled,
      version: form.version,
    }
    saving.value = true
    if (form.id == null) {
      await assetAdminApi.createPoint(body)
    } else {
      await assetAdminApi.updatePoint(form.id, body)
    }
    ElMessage.success('点位已保存')
    emit('update:modelValue', false)
    emit('saved')
  } catch (error) {
    ElMessage.error(error instanceof SyntaxError ? 'JSON 配置格式不正确，请检查输入' : errorText(error))
  } finally {
    saving.value = false
  }
}

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}
</script>

<style scoped>
.point-editor {
  min-height: 240px;
}

.editor-tip,
.protocol-alert {
  margin-bottom: 16px;
}

.editor-tabs {
  margin-top: -4px;
}

.form-section {
  padding: 4px 2px 20px;
}

.compact-section {
  padding-top: 8px;
  border-top: 1px solid var(--bms-border);
}

.section-heading {
  margin-bottom: 18px;
}

.section-heading h4 {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.section-heading p {
  margin: 5px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--bms-text-secondary);
}

.field-help {
  display: block;
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--bms-text-muted);
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  background: #f8fafc;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
}

.switch-row strong,
.switch-row span {
  display: block;
}

.switch-row strong {
  font-size: 13px;
}

.switch-row span {
  margin-top: 4px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.control-switch {
  margin-bottom: 16px;
  background: var(--bms-warning-soft);
  border-color: #fde68a;
}

.semantic-preview {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin: -4px 0 18px;
  padding: 10px 12px;
  font-size: 12px;
  color: var(--bms-text-secondary);
  background: var(--bms-primary-soft);
  border-radius: 6px;
}

.semantic-preview code {
  color: var(--bms-primary);
}

.brick-class {
  margin-left: auto;
  color: var(--bms-text-muted);
}

.drawer-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}

.drawer-footer > span {
  font-size: 12px;
  color: var(--bms-text-muted);
}

@media (max-width: 768px) {
  .brick-class {
    width: 100%;
    margin-left: 0;
  }
}
</style>
