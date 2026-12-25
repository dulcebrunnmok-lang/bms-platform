<template>
  <section class="strategy-page">
    <header class="page-head">
      <h2 class="page-title">策略联动</h2>
      <div class="tabs">
        <button
          v-for="item in TABS"
          :key="item.value"
          type="button"
          class="tab"
          :class="{ active: tab === item.value }"
          @click="tab = item.value"
        >
          {{ item.label }}
        </button>
      </div>
      <span class="spacer" />
      <button type="button" class="tool-button" :disabled="loading" @click="reload()">刷新</button>
    </header>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <template v-if="tab === 'schedules'">
      <div class="toolbar">
        <button
          v-if="canWriteSchedule"
          type="button"
          class="primary"
          @click="creatingSchedule = !creatingSchedule"
        >
          {{ creatingSchedule ? '收起' : '新建日程' }}
        </button>
        <span class="hint">周计划 + 例外日；节假日日历中的日期不执行。</span>
      </div>

      <form v-if="creatingSchedule" class="create-panel" @submit.prevent="createSchedule">
        <div class="form-row">
          <label class="field">
            <span>名称</span>
            <input v-model.trim="scheduleForm.name" type="text" required maxlength="128" />
          </label>
          <label class="field">
            <span>节假日日历</span>
            <select v-model="scheduleForm.calendarId">
              <option value="">不启用</option>
              <option v-for="calendar in calendars" :key="calendar.id" :value="calendar.id">
                {{ calendar.name }}
              </option>
            </select>
          </label>
          <label class="check"><input v-model="scheduleForm.enabled" type="checkbox" />启用</label>
        </div>

        <div class="sub-title">时段</div>
        <div v-for="(slot, index) in scheduleForm.slots" :key="`slot-${index}`" class="slot-row">
          <div class="weekdays">
            <label v-for="day in ALL_WEEKDAYS" :key="day" class="check">
              <input v-model="slot.days" type="checkbox" :value="day" />
              {{ WEEKDAY_LABELS[day - 1] }}
            </label>
          </div>
          <label class="field">
            <span>时间</span>
            <input v-model="slot.time" type="time" required />
          </label>
          <ActionRowsEditor v-model="slot.actions" :points="points" />
          <button type="button" class="danger" @click="scheduleForm.slots.splice(index, 1)">
            删除时段
          </button>
        </div>
        <button type="button" class="tool-button" @click="addSlot">添加时段</button>

        <div class="sub-title">例外日</div>
        <div v-for="(exception, index) in scheduleForm.exceptions" :key="`ex-${index}`" class="form-row">
          <label class="field">
            <span>日期</span>
            <input v-model="exception.date" type="date" required />
          </label>
          <label class="check"><input v-model="exception.skip" type="checkbox" />跳过当天</label>
          <button type="button" class="danger" @click="scheduleForm.exceptions.splice(index, 1)">
            删除
          </button>
        </div>
        <button type="button" class="tool-button" @click="addException">添加例外日</button>

        <div class="form-actions">
          <button type="submit" class="primary" :disabled="saving">保存日程</button>
        </div>
      </form>

      <table class="data-table">
        <thead>
          <tr>
            <th>名称</th>
            <th>时段</th>
            <th>节假日日历</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="schedule in schedules" :key="schedule.id">
            <td>{{ schedule.name }}</td>
            <td>{{ scheduleSlotsText(schedule) }}</td>
            <td>{{ calendarName(schedule.calendarId) }}</td>
            <td>{{ schedule.enabled ? '启用' : '停用' }}</td>
            <td class="actions">
              <button type="button" class="link-button" @click="previewSchedule(schedule.id)">
                预览
              </button>
              <button
                v-if="canWriteSchedule"
                type="button"
                class="link-button danger-text"
                @click="removeSchedule(schedule.id)"
              >
                删除
              </button>
            </td>
          </tr>
          <tr v-if="schedules.length === 0">
            <td colspan="5" class="empty">暂无日程</td>
          </tr>
        </tbody>
      </table>

      <section v-if="previewOccurrences.length > 0" class="panel">
        <h3 class="panel-title">未来 7 天执行计划</h3>
        <ul class="occurrence-list">
          <li v-for="(item, index) in previewOccurrences" :key="`occ-${index}`">
            <span class="occurrence-time">{{ formatTime(item.at) }}</span>
            <span v-if="item.skipped" class="tag muted">跳过</span>
            <span v-else class="tag">{{ actionSummary(item.actions) }}</span>
          </li>
        </ul>
      </section>
    </template>

    <template v-else-if="tab === 'scenes'">
      <div class="toolbar">
        <button v-if="canWriteScene" type="button" class="primary" @click="creatingScene = !creatingScene">
          {{ creatingScene ? '收起' : '新建场景' }}
        </button>
        <span class="hint">动作按顺序执行；每个动作以创建人身份通过 M06 控制服务校验。</span>
      </div>

      <form v-if="creatingScene" class="create-panel" @submit.prevent="createScene">
        <div class="form-row">
          <label class="field">
            <span>名称</span>
            <input v-model.trim="sceneForm.name" type="text" required maxlength="128" />
          </label>
          <label class="field">
            <span>间隔（秒）</span>
            <input v-model.number="sceneForm.intervalS" type="number" min="0" max="60" />
          </label>
          <label class="field">
            <span>失败策略</span>
            <select v-model="sceneForm.failureStrategy">
              <option value="STOP">停止后续动作</option>
              <option value="CONTINUE">继续执行</option>
            </select>
          </label>
        </div>
        <ActionRowsEditor v-model="sceneForm.actions" :points="points" />
        <div class="form-actions">
          <button type="submit" class="primary" :disabled="saving">保存场景</button>
        </div>
      </form>

      <table class="data-table">
        <thead>
          <tr>
            <th>名称</th>
            <th>动作</th>
            <th>间隔</th>
            <th>失败策略</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="scene in scenes" :key="scene.id">
            <td>{{ scene.name }}</td>
            <td>{{ actionSummary(scene.actions) }}</td>
            <td>{{ scene.intervalS ?? 2 }} 秒</td>
            <td>{{ scene.failureStrategy === 'CONTINUE' ? '继续' : '停止' }}</td>
            <td class="actions">
              <button
                v-if="canExecuteScene"
                type="button"
                class="link-button"
                :disabled="executing"
                @click="executeScene(scene.id)"
              >
                执行
              </button>
              <button
                v-if="canWriteScene"
                type="button"
                class="link-button danger-text"
                @click="removeScene(scene.id)"
              >
                删除
              </button>
            </td>
          </tr>
          <tr v-if="scenes.length === 0">
            <td colspan="5" class="empty">暂无场景</td>
          </tr>
        </tbody>
      </table>

      <section class="panel">
        <h3 class="panel-title">最近执行记录</h3>
        <table class="data-table">
          <thead>
            <tr>
              <th>开始时间</th>
              <th>触发</th>
              <th>状态</th>
              <th>成功 / 失败</th>
              <th>说明</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="execution in executions" :key="execution.id">
              <td>{{ formatTime(execution.startedAt) }}</td>
              <td>{{ triggerLabel(execution.triggerType) }}</td>
              <td>
                <span class="tag" :class="{ muted: execution.status !== 'SUCCEEDED' }">
                  {{ executionStatusLabel(execution.status) }}
                </span>
              </td>
              <td>{{ execution.succeeded }} / {{ execution.failed }}</td>
              <td class="message">{{ execution.message ?? '—' }}</td>
            </tr>
            <tr v-if="executions.length === 0">
              <td colspan="5" class="empty">暂无执行记录</td>
            </tr>
          </tbody>
        </table>
      </section>
    </template>

    <template v-else>
      <div class="toolbar">
        <button v-if="canWriteCalendar" type="button" class="primary" @click="creatingCalendar = !creatingCalendar">
          {{ creatingCalendar ? '收起' : '新建日历' }}
        </button>
        <span class="hint">每行一个节假日，格式：2026-01-01 元旦</span>
      </div>

      <form v-if="creatingCalendar" class="create-panel" @submit.prevent="createCalendar">
        <label class="field">
          <span>名称</span>
          <input v-model.trim="calendarForm.name" type="text" required maxlength="128" />
        </label>
        <label class="field field-block">
          <span>节假日</span>
          <textarea v-model="calendarForm.holidays" rows="5" placeholder="2026-01-01 元旦" />
        </label>
        <div class="form-actions">
          <button type="submit" class="primary" :disabled="saving">保存日历</button>
        </div>
      </form>

      <table class="data-table">
        <thead>
          <tr>
            <th>名称</th>
            <th>节假日数量</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="calendar in calendars" :key="calendar.id">
            <td>{{ calendar.name }}</td>
            <td>{{ calendar.holidays.length }}</td>
            <td class="actions">
              <button
                v-if="canWriteCalendar"
                type="button"
                class="link-button danger-text"
                @click="removeCalendar(calendar.id)"
              >
                删除
              </button>
            </td>
          </tr>
          <tr v-if="calendars.length === 0">
            <td colspan="3" class="empty">暂无日历</td>
          </tr>
        </tbody>
      </table>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'

import { assetApi, type Point } from '@/api/assets'
import { ApiError } from '@/api/http'
import {
  strategyApi,
  type Calendar,
  type CalendarUpsert,
  type Schedule,
  type ScheduleOccurrence,
  type ScheduleUpsert,
  type Scene,
  type SceneUpsert,
  type StrategyExecution,
} from '@/api/strategy'
import { useAuthStore } from '@/stores/auth'

import ActionRowsEditor from '../components/ActionRowsEditor.vue'
import {
  ALL_WEEKDAYS,
  WEEKDAY_LABELS,
  actionSummary,
  executionStatusLabel,
  slotSummary,
  toActionInputs,
  triggerLabel,
  type ActionDraft,
} from '../actions'

type Tab = 'schedules' | 'scenes' | 'calendars'

interface SlotDraft {
  days: number[]
  time: string
  actions: ActionDraft[]
}

interface ExceptionDraft {
  date: string
  skip: boolean
}

const TABS: { value: Tab; label: string }[] = [
  { value: 'schedules', label: '日程' },
  { value: 'scenes', label: '场景' },
  { value: 'calendars', label: '节假日日历' },
]

const auth = useAuthStore()

const tab = ref<Tab>('schedules')

const schedules = ref<Schedule[]>([])

const scenes = ref<Scene[]>([])

const calendars = ref<Calendar[]>([])

const executions = ref<StrategyExecution[]>([])

const points = ref<Point[]>([])

const previewOccurrences = ref<ScheduleOccurrence[]>([])

const loading = ref(false)

const saving = ref(false)

const executing = ref(false)

const creatingSchedule = ref(false)

const creatingScene = ref(false)

const creatingCalendar = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const scheduleForm = reactive({
  name: '',
  calendarId: '',
  enabled: true,
  slots: [] as SlotDraft[],
  exceptions: [] as ExceptionDraft[],
})

const sceneForm = reactive({
  name: '',
  intervalS: 2,
  failureStrategy: 'STOP',
  actions: [] as ActionDraft[],
})

const calendarForm = reactive({ name: '', holidays: '' })

const canWriteSchedule = computed(() => auth.hasPermission('strategy:schedule:write'))

const canWriteScene = computed(() => auth.hasPermission('strategy:scene:write'))

const canExecuteScene = computed(() => auth.hasPermission('strategy:scene:execute'))

const canWriteCalendar = computed(() => auth.hasPermission('strategy:calendar:write'))

onMounted(() => {
  resetDrafts()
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
  await Promise.all([loadSchedules(), loadScenes(), loadCalendars(), loadPoints(), loadExecutions()])
  loading.value = false
}

async function loadSchedules(): Promise<void> {
  try {
    schedules.value = (await strategyApi.listSchedules()).items
    previewOccurrences.value = []
  } catch {
    schedules.value = []
  }
}

async function loadScenes(): Promise<void> {
  try {
    scenes.value = (await strategyApi.listScenes()).items
  } catch {
    scenes.value = []
  }
}

async function loadCalendars(): Promise<void> {
  try {
    calendars.value = await strategyApi.listCalendars()
  } catch {
    calendars.value = []
  }
}

async function loadPoints(): Promise<void> {
  try {
    points.value = (await assetApi.listPoints({ size: 500 })).items
  } catch {
    points.value = []
  }
}

async function loadExecutions(): Promise<void> {
  try {
    executions.value = (await strategyApi.listExecutions({ size: 20 })).items
  } catch {
    executions.value = []
  }
}

function resetDrafts(): void {
  scheduleForm.name = ''
  scheduleForm.calendarId = ''
  scheduleForm.enabled = true
  scheduleForm.exceptions = []
  scheduleForm.slots = [newSlot()]
  sceneForm.name = ''
  sceneForm.intervalS = 2
  sceneForm.failureStrategy = 'STOP'
  sceneForm.actions = [{ pointId: '', value: '1' }]
  calendarForm.name = ''
  calendarForm.holidays = ''
}

function newSlot(): SlotDraft {
  return {
    days: [...ALL_WEEKDAYS],
    time: '09:00',
    actions: [{ pointId: '', value: '1' }],
  }
}

function addSlot(): void {
  scheduleForm.slots.push(newSlot())
}

function addException(): void {
  scheduleForm.exceptions.push({ date: '', skip: true })
}

async function createSchedule(): Promise<void> {
  const slots = scheduleForm.slots
    .filter((slot) => slot.days.length > 0 && slot.time !== '')
    .map((slot) => ({
      daysOfWeek: [...slot.days].sort((left, right) => left - right),
      time: slot.time,
      actions: toActionInputs(slot.actions),
    }))
  if (slots.length === 0) {
    errorMessage.value = '至少需要一个有效时段'
    return
  }
  const exceptions = scheduleForm.exceptions
    .filter((exception) => exception.date !== '')
    .map((exception) => ({ date: exception.date, skip: exception.skip, actions: [] }))
  const input: ScheduleUpsert = {
    name: scheduleForm.name,
    calendarId: scheduleForm.calendarId === '' ? undefined : scheduleForm.calendarId,
    enabled: scheduleForm.enabled,
    slots,
    exceptions,
  }
  saving.value = true
  errorMessage.value = null
  try {
    await strategyApi.createSchedule(input)
    creatingSchedule.value = false
    notice.value = '日程已创建'
    resetDrafts()
    await loadSchedules()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function createScene(): Promise<void> {
  const actions = toActionInputs(sceneForm.actions)
  if (actions.length === 0) {
    errorMessage.value = '场景至少需要一个有效动作'
    return
  }
  const input: SceneUpsert = {
    name: sceneForm.name,
    intervalS: sceneForm.intervalS,
    failureStrategy: sceneForm.failureStrategy as SceneUpsert['failureStrategy'],
    actions,
  }
  saving.value = true
  errorMessage.value = null
  try {
    await strategyApi.createScene(input)
    creatingScene.value = false
    notice.value = '场景已创建'
    resetDrafts()
    await loadScenes()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function createCalendar(): Promise<void> {
  const holidays = calendarForm.holidays
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line !== '')
    .map((line) => {
      const [date, name] = line.split(/\s+/, 2)
      return { date, name }
    })
    .filter((holiday) => /^\d{4}-\d{2}-\d{2}$/.test(holiday.date))
  const input: CalendarUpsert = { name: calendarForm.name, holidays }
  saving.value = true
  errorMessage.value = null
  try {
    await strategyApi.createCalendar(input)
    creatingCalendar.value = false
    notice.value = '节假日日历已创建'
    resetDrafts()
    await loadCalendars()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function previewSchedule(id: string): Promise<void> {
  errorMessage.value = null
  try {
    previewOccurrences.value = await strategyApi.previewSchedule(id)
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function removeSchedule(id: string): Promise<void> {
  if (!window.confirm('确认删除该日程？')) {
    return
  }
  try {
    await strategyApi.deleteSchedule(id)
    await loadSchedules()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function removeScene(id: string): Promise<void> {
  if (!window.confirm('确认删除该场景？')) {
    return
  }
  try {
    await strategyApi.deleteScene(id)
    await loadScenes()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function removeCalendar(id: string): Promise<void> {
  if (!window.confirm('确认删除该节假日日历？')) {
    return
  }
  try {
    await strategyApi.deleteCalendar(id)
    await loadCalendars()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function executeScene(id: string): Promise<void> {
  executing.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const result = await strategyApi.executeScene(id)
    notice.value = `已开始执行（记录 ${result.executionId}）`
    window.setTimeout(() => {
      void loadExecutions()
    }, 800)
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    executing.value = false
  }
}

function scheduleSlotsText(schedule: Schedule): string {
  return schedule.slots.map((slot) => slotSummary(slot)).join('；')
}

function calendarName(calendarId: string | undefined): string {
  if (calendarId == null) {
    return '—'
  }
  return calendars.value.find((calendar) => calendar.id === calendarId)?.name ?? calendarId
}

function formatTime(value: string | undefined): string {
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
.strategy-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.tabs {
  display: inline-flex;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  overflow: hidden;
}

.tab {
  height: 26px;
  padding: 0 12px;
  border: none;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  font-size: 12px;
  cursor: pointer;
}

.tab.active {
  background: #2563eb;
  color: #ffffff;
}

.spacer {
  flex: 1;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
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

.create-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.form-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field-block {
  align-items: flex-start;
}

.field input,
.field select,
.field textarea {
  min-width: 140px;
  padding: 4px 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.field textarea {
  width: 320px;
  resize: vertical;
}

.check {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.sub-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--bms-text);
}

.slot-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  border: 1px dashed var(--bms-border);
  border-radius: 4px;
}

.weekdays {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.form-actions {
  display: flex;
  gap: 8px;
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
}

.data-table th {
  color: var(--bms-text-secondary);
  font-weight: 500;
}

.data-table td.actions {
  display: flex;
  gap: 8px;
}

.data-table td.message {
  max-width: 260px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.link-button {
  padding: 0;
  border: none;
  background: none;
  color: #2563eb;
  font-size: 12px;
  cursor: pointer;
}

.danger-text {
  color: #b91c1c;
}

.danger {
  align-self: flex-start;
  height: 24px;
  padding: 0 8px;
  border: 1px solid #fecaca;
  border-radius: 4px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 12px;
  cursor: pointer;
}

.panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.panel-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.occurrence-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 12px;
}

.occurrence-list li {
  display: flex;
  align-items: center;
  gap: 8px;
}

.occurrence-time {
  min-width: 170px;
  color: var(--bms-text-secondary);
  font-variant-numeric: tabular-nums;
}

.tag {
  padding: 1px 6px;
  border-radius: 3px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 11px;
}

.tag.muted {
  background: #f1f5f9;
  color: var(--bms-text-secondary);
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
</style>
