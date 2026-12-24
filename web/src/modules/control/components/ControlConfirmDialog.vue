<template>
  <div v-if="modelValue && point != null" class="control-overlay" @click.self="close">
    <section class="control-dialog" role="dialog" aria-modal="true" aria-labelledby="control-dialog-title">
      <header class="dialog-head">
        <h3 id="control-dialog-title" class="dialog-title">控制点位：{{ point.name }}</h3>
        <button type="button" class="icon-button" aria-label="关闭" @click="close">×</button>
      </header>

      <div class="section">
        <p class="meta-line">
          <span>控制级别：</span>
          <span class="level" :class="`level-${levelTone}`">{{ levelLabel(prepareResult?.level) }}</span>
        </p>
        <p v-if="modbusWarning != null" class="warning" role="note">{{ modbusWarning }}</p>
        <p class="values">
          当前值：<strong>{{ formatCommandValue(displayCurrentValue, point.unit) }}</strong>
          <span class="arrow">→</span>
          目标值：<strong>{{ formatCommandValue(displayTargetValue, point.unit) }}</strong>
        </p>
      </div>

      <div v-if="action === 'WRITE'" class="section">
        <label class="field">
          <span>目标值</span>
          <span v-if="isDigital" class="switch">
            <input v-model="booleanValue" type="checkbox" />
            {{ booleanValue ? '开（1）' : '关（0）' }}
          </span>
          <input
            v-else
            v-model="targetInput"
            class="number-input"
            type="number"
            inputmode="decimal"
            step="any"
          />
        </label>
        <button type="button" class="secondary" :disabled="preparing || targetValue == null" @click="runPrepare">
          {{ preparing ? '校验中…' : '校验目标值' }}
        </button>
      </div>

      <div v-else class="section">
        <p class="note">释放后平台不再占用该优先级，原系统将按自身逻辑接管点位。</p>
        <button type="button" class="secondary" :disabled="preparing" @click="runPrepare">
          {{ preparing ? '校验中…' : '校验释放操作' }}
        </button>
      </div>

      <div v-if="failedChecks.length > 0" class="section checks" role="alert">
        <p v-for="check in failedChecks" :key="check.step" class="check-failed">
          <span class="check-step">{{ check.step }}</span>
          <span class="check-name">{{ check.name }}</span>
          <span class="check-code">{{ check.code }}</span>
          <span class="check-message">{{ check.message }}</span>
        </p>
      </div>
      <p v-else-if="prepareResult?.allowed === true" class="section passed">校验通过（流水线第 1~10 步）</p>

      <label v-if="requiresReason" class="section field reason">
        <span>操作原因（L3 必填）</span>
        <textarea v-model="reason" rows="2" maxlength="200" placeholder="例如：现场确认冷冻水泵已运行"></textarea>
      </label>

      <p v-if="errorMessage != null" class="section error" role="alert">{{ errorMessage }}</p>

      <p v-if="submittedStatus != null" class="section status" :class="`status-${submittedStatus.tone}`" role="status">
        <strong>{{ submittedStatus.label }}</strong>
        <span v-if="submittedStatus.hint != null">：{{ submittedStatus.hint }}</span>
        <span v-if="submitted?.readbackValue != null" class="readback">
          回读值：{{ formatCommandValue(submitted?.readbackValue, point.unit) }}
        </span>
      </p>

      <footer class="dialog-foot">
        <button v-if="canRelease" type="button" class="release" :disabled="busy" @click="startRelease">
          释放平台控制
        </button>
        <button type="button" class="primary" :disabled="!canExecute" @click="submit">
          {{ submitting ? '下发中…' : '确认下发' }}
        </button>
      </footer>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { ApiError } from '@/api/http'
import { type ControlCommand, type ControlCommandStatus, type PrepareResult } from '@/api/control'
import { useControlStore } from '@/stores/control'

import {
  describeStatus,
  formatCommandValue,
  levelLabel,
  protocolWarning,
} from '../commandStatus'
import type { ControlPointInfo } from '../types'

const props = defineProps<{
  modelValue: boolean
  point: ControlPointInfo | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  submitted: [command: ControlCommand]
}>()

const control = useControlStore()

const action = ref<'WRITE' | 'RELEASE'>('WRITE')
const targetInput = ref('')
const booleanValue = ref(false)
const reason = ref('')
const preparing = ref(false)
const submitting = ref(false)
const prepareResult = ref<PrepareResult | null>(null)
const preparedValueKey = ref<string | null>(null)
const errorMessage = ref<string | null>(null)
const submittedId = ref<string | null>(null)

const isDigital = computed(
  () => props.point?.valueType === 'DIGITAL' || props.point?.valueType === 'ENUM',
)

const numericValue = computed<number | null>(() => {
  const text = targetInput.value.trim()
  if (text === '') {
    return null
  }
  const value = Number(text)
  return Number.isFinite(value) ? value : null
})

const targetValue = computed<number | boolean | null>(() => {
  if (action.value === 'RELEASE') {
    return null
  }
  return isDigital.value ? (booleanValue.value ? 1 : 0) : numericValue.value
})

const valueKey = computed(() => JSON.stringify(targetValue.value))

const displayCurrentValue = computed(
  () => prepareResult.value?.currentValue ?? props.point?.currentValue ?? null,
)

const displayTargetValue = computed(() => prepareResult.value?.targetValue ?? targetValue.value)

const failedChecks = computed(() => (prepareResult.value?.checks ?? []).filter((check) => !check.passed))

const requiresReason = computed(() => prepareResult.value?.requiresReason === true)

const busy = computed(() => preparing.value || submitting.value)

const canExecute = computed(
  () =>
    prepareResult.value?.allowed === true &&
    preparedValueKey.value === valueKey.value &&
    !busy.value &&
    (!requiresReason.value || reason.value.trim() !== '') &&
    (prepareResult.value?.requiresConfirm !== true || prepareResult.value?.confirmToken != null),
)

const canRelease = computed(
  () => props.point?.protocol === 'BACNET_IP' && action.value === 'WRITE',
)

const modbusWarning = computed(() => protocolWarning(props.point?.protocol))

const levelTone = computed(() => {
  switch (prepareResult.value?.level) {
    case 'L1':
      return 'low'
    case 'L2':
      return 'medium'
    case 'L3':
      return 'high'
    default:
      return 'high'
  }
})

const submitted = computed<ControlCommand | null>(() => {
  if (submittedId.value == null) {
    return null
  }
  return control.commands[submittedId.value] ?? null
})

const submittedStatus = computed(() => {
  const status = submitted.value?.status as ControlCommandStatus | undefined
  return status == null ? null : describeStatus(status)
})

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      void initialize()
    }
  },
)

watch(valueKey, () => {
  if (preparedValueKey.value != null && preparedValueKey.value !== valueKey.value) {
    prepareResult.value = null
    preparedValueKey.value = null
    submittedId.value = null
  }
})

async function initialize(): Promise<void> {
  if (props.point == null) {
    return
  }
  action.value = 'WRITE'
  reason.value = ''
  prepareResult.value = null
  preparedValueKey.value = null
  errorMessage.value = null
  submittedId.value = null
  const current = props.point.currentValue
  if (isDigital.value) {
    booleanValue.value = current === true || current === 1
  } else {
    targetInput.value = typeof current === 'number' ? String(current) : ''
  }
  if (targetValue.value != null) {
    await runPrepare()
  }
}

async function runPrepare(): Promise<void> {
  if (props.point == null) {
    return
  }
  const value = targetValue.value
  if (action.value === 'WRITE' && value == null) {
    errorMessage.value = '请先输入目标值'
    return
  }
  preparing.value = true
  errorMessage.value = null
  try {
    const result = await control.prepare({
      pointId: props.point.id,
      value,
      action: action.value,
      source: 'UI',
    })
    prepareResult.value = result
    preparedValueKey.value = JSON.stringify(value)
  } catch (error) {
    prepareResult.value = null
    preparedValueKey.value = null
    errorMessage.value = toMessage(error)
  } finally {
    preparing.value = false
  }
}

function startRelease(): void {
  action.value = 'RELEASE'
  prepareResult.value = null
  preparedValueKey.value = null
  submittedId.value = null
  errorMessage.value = null
  void runPrepare()
}

async function submit(): Promise<void> {
  if (props.point == null || prepareResult.value == null) {
    return
  }
  submitting.value = true
  errorMessage.value = null
  try {
    const command = await control.submit(
      {
        pointId: props.point.id,
        value: action.value === 'WRITE' ? targetValue.value : null,
        action: action.value,
        source: 'UI',
        confirmToken: prepareResult.value.confirmToken ?? undefined,
        reason: reason.value.trim() === '' ? undefined : reason.value.trim(),
      },
      createIdempotencyKey(),
    )
    submittedId.value = command.id
    emit('submitted', command)
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    submitting.value = false
  }
}

function close(): void {
  emit('update:modelValue', false)
}

function toMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return error.code == null ? error.message : `${error.code} ${error.message}`
  }
  return '操作失败，请稍后重试'
}

/** 控制接口必须携带 Idempotency-Key（api-design.md 第 1 节）。 */
function createIdempotencyKey(): string {
  const cryptoApi = globalThis.crypto
  if (cryptoApi != null && typeof cryptoApi.randomUUID === 'function') {
    return cryptoApi.randomUUID()
  }
  return `cmd-${Date.now()}-${Math.random().toString(16).slice(2)}`
}
</script>

<style scoped>
.control-overlay {
  position: fixed;
  inset: 0;
  z-index: 50;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgb(15 23 42 / 45%);
}

.control-dialog {
  width: min(560px, 100%);
  max-height: 90vh;
  overflow: auto;
  padding: 16px;
  border-radius: 8px;
  background: var(--bms-bg);
  box-shadow: 0 20px 40px rgb(15 23 42 / 25%);
}

.dialog-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.dialog-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.icon-button {
  border: none;
  background: none;
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
  color: var(--bms-text-secondary);
}

.section {
  margin-top: 12px;
  font-size: 13px;
}

.meta-line {
  margin: 0 0 6px;
}

.level {
  padding: 1px 6px;
  border-radius: 3px;
  font-size: 12px;
}

.level-low {
  background: #ecfdf5;
  color: #047857;
}

.level-medium {
  background: #fffbeb;
  color: #b45309;
}

.level-high {
  background: #fef2f2;
  color: #b91c1c;
}

.warning {
  margin: 6px 0;
  padding: 6px 8px;
  border: 1px solid #fde68a;
  border-radius: 4px;
  background: #fffbeb;
  color: #92400e;
}

.values {
  margin: 6px 0 0;
}

.arrow {
  margin: 0 8px;
  color: var(--bms-text-secondary);
}

.field {
  display: flex;
  align-items: center;
  gap: 8px;
}

.field.reason {
  flex-direction: column;
  align-items: stretch;
}

.number-input,
.reason textarea {
  width: 100%;
  padding: 6px 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  font: inherit;
}

.switch {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.passed {
  color: #047857;
}

.checks {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.check-failed {
  display: grid;
  grid-template-columns: 20px auto auto;
  gap: 4px 8px;
  margin: 0;
  padding: 6px 8px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
}

.check-step {
  font-weight: 600;
}

.check-code {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
}

.check-message {
  grid-column: 1 / -1;
  color: #7f1d1d;
}

.error {
  padding: 6px 8px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
}

.status {
  padding: 6px 8px;
  border-radius: 4px;
  background: var(--bms-bg-muted);
}

.status-success {
  color: #047857;
}

.status-danger {
  color: #b91c1c;
}

.status-warning {
  color: #92400e;
}

.readback {
  display: block;
  margin-top: 2px;
  color: var(--bms-text-secondary);
}

.dialog-foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}

.primary,
.secondary,
.release {
  padding: 6px 12px;
  border-radius: 4px;
  border: 1px solid var(--bms-border);
  background: var(--bms-bg);
  cursor: pointer;
  font-size: 13px;
}

.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #fff;
}

.primary:disabled,
.secondary:disabled,
.release:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.release {
  border-color: #fca5a5;
  color: #b91c1c;
}

.secondary {
  margin-top: 8px;
}
</style>
