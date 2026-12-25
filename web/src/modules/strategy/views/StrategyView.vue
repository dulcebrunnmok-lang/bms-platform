<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">策略联动</h2>
        <p class="page-subtitle">周计划与例外日自动下发控制指令，场景可一次执行多组动作</p>
      </div>
      <div class="toolbar">
        <el-button :disabled="loading" @click="reload()">刷新</el-button>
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

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">日程</div>
        <div class="stat-value">{{ schedules.length }}<span class="stat-unit">条</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">场景</div>
        <div class="stat-value">{{ scenes.length }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">节假日日历</div>
        <div class="stat-value">{{ calendars.length }}<span class="stat-unit">个</span></div>
      </li>
    </ul>

    <section class="panel tabs-panel">
      <el-tabs v-model="tab">
        <el-tab-pane label="日程" name="schedules">
          <div class="toolbar tab-toolbar">
            <el-button
              v-if="canWriteSchedule"
              type="primary"
              @click="creatingSchedule = !creatingSchedule"
            >
              {{ creatingSchedule ? '收起' : '新建日程' }}
            </el-button>
            <span class="hint">周计划 + 例外日；节假日日历中的日期不执行。</span>
          </div>

          <section v-if="creatingSchedule" class="panel create-panel">
            <el-form label-width="88px">
              <el-form-item label="名称" required>
                <el-input
                  v-model.trim="scheduleForm.name"
                  maxlength="128"
                  placeholder="如 工作日启停"
                />
              </el-form-item>
              <el-form-item label="节假日日历">
                <el-select
                  v-model="scheduleForm.calendarId"
                  placeholder="不启用"
                  style="width: 240px"
                >
                  <el-option label="不启用" value="" />
                  <el-option
                    v-for="calendar in calendars"
                    :key="calendar.id"
                    :label="calendar.name"
                    :value="calendar.id"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="启用">
                <el-checkbox v-model="scheduleForm.enabled">启用该日程</el-checkbox>
              </el-form-item>
              <el-form-item label="时段">
                <div class="stack">
                  <div
                    v-for="(slot, index) in scheduleForm.slots"
                    :key="`slot-${index}`"
                    class="slot-row"
                  >
                    <div class="weekdays">
                      <el-checkbox
                        v-for="day in ALL_WEEKDAYS"
                        :key="day"
                        v-model="slot.days"
                        :value="day"
                      >
                        {{ WEEKDAY_LABELS[day - 1] }}
                      </el-checkbox>
                    </div>
                    <div class="inline-row">
                      <span class="field-label">时间</span>
                      <el-input v-model="slot.time" type="time" style="width: 130px" />
                      <el-button link type="danger" @click="scheduleForm.slots.splice(index, 1)">
                        删除时段
                      </el-button>
                    </div>
                    <ActionRowsEditor v-model="slot.actions" :points="points" />
                  </div>
                  <el-button @click="addSlot">添加时段</el-button>
                </div>
              </el-form-item>
              <el-form-item label="例外日">
                <div class="stack">
                  <div
                    v-for="(exception, index) in scheduleForm.exceptions"
                    :key="`ex-${index}`"
                    class="inline-row"
                  >
                    <span class="field-label">日期</span>
                    <el-input v-model="exception.date" type="date" style="width: 160px" />
                    <el-checkbox v-model="exception.skip">跳过当天</el-checkbox>
                    <el-button
                      link
                      type="danger"
                      @click="scheduleForm.exceptions.splice(index, 1)"
                    >
                      删除
                    </el-button>
                  </div>
                  <el-button @click="addException">添加例外日</el-button>
                </div>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="saving" @click="createSchedule">
                  保存日程
                </el-button>
                <el-button @click="creatingSchedule = false">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="schedules"
            size="small"
            border
            empty-text="暂无日程"
          >
            <el-table-column prop="name" label="名称" min-width="160" />
            <el-table-column label="时段" min-width="220">
              <template #default="{ row }">{{ scheduleSlotsText(row) }}</template>
            </el-table-column>
            <el-table-column label="节假日日历" width="160">
              <template #default="{ row }">{{ calendarName(row.calendarId) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
                  {{ row.enabled ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="previewSchedule(row.id)">预览</el-button>
                <el-button v-if="canWriteSchedule" link type="danger" @click="removeSchedule(row.id)">
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <section v-if="previewOccurrences.length > 0" class="panel preview-panel">
            <header class="panel-head">
              <h3 class="panel-title">未来 7 天执行计划</h3>
            </header>
            <ul class="occurrence-list">
              <li v-for="(item, index) in previewOccurrences" :key="`occ-${index}`">
                <span class="occurrence-time">{{ formatTime(item.at) }}</span>
                <el-tag v-if="item.skipped" size="small" type="info">跳过</el-tag>
                <el-tag v-else size="small">{{ actionSummary(item.actions) }}</el-tag>
              </li>
            </ul>
          </section>
        </el-tab-pane>

        <el-tab-pane label="场景" name="scenes">
          <div class="toolbar tab-toolbar">
            <el-button v-if="canWriteScene" type="primary" @click="creatingScene = !creatingScene">
              {{ creatingScene ? '收起' : '新建场景' }}
            </el-button>
            <span class="hint">动作按顺序执行；每个动作以创建人身份通过 M06 控制服务校验。</span>
          </div>

          <section v-if="creatingScene" class="panel create-panel">
            <el-form label-width="88px">
              <el-form-item label="名称" required>
                <el-input v-model.trim="sceneForm.name" maxlength="128" placeholder="如 下班全关" />
              </el-form-item>
              <el-form-item label="间隔（秒）">
                <el-input-number v-model="sceneForm.intervalS" :min="0" :max="60" />
              </el-form-item>
              <el-form-item label="失败策略">
                <el-select v-model="sceneForm.failureStrategy" style="width: 200px">
                  <el-option label="停止后续动作" value="STOP" />
                  <el-option label="继续执行" value="CONTINUE" />
                </el-select>
              </el-form-item>
              <el-form-item label="动作">
                <ActionRowsEditor v-model="sceneForm.actions" :points="points" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="saving" @click="createScene">保存场景</el-button>
                <el-button @click="creatingScene = false">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="scenes"
            size="small"
            border
            empty-text="暂无场景"
          >
            <el-table-column prop="name" label="名称" min-width="160" />
            <el-table-column label="动作" min-width="120">
              <template #default="{ row }">{{ actionSummary(row.actions) }}</template>
            </el-table-column>
            <el-table-column label="间隔" width="90">
              <template #default="{ row }">{{ row.intervalS ?? 2 }} 秒</template>
            </el-table-column>
            <el-table-column label="失败策略" width="100">
              <template #default="{ row }">
                {{ row.failureStrategy === 'CONTINUE' ? '继续' : '停止' }}
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-if="canExecuteScene"
                  link
                  type="primary"
                  :disabled="executing"
                  @click="executeScene(row.id)"
                >
                  执行
                </el-button>
                <el-button v-if="canWriteScene" link type="danger" @click="removeScene(row.id)">
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <section class="panel preview-panel">
            <header class="panel-head">
              <h3 class="panel-title">最近执行记录</h3>
            </header>
            <el-table :data="executions" size="small" border empty-text="暂无执行记录">
              <el-table-column label="开始时间" width="180">
                <template #default="{ row }">{{ formatTime(row.startedAt) }}</template>
              </el-table-column>
              <el-table-column label="触发" width="90">
                <template #default="{ row }">{{ triggerLabel(row.triggerType) }}</template>
              </el-table-column>
              <el-table-column label="状态" width="110">
                <template #default="{ row }">
                  <el-tag
                    size="small"
                    :type="
                      row.status === 'SUCCEEDED'
                        ? 'success'
                        : row.status === 'FAILED'
                          ? 'danger'
                          : 'warning'
                    "
                  >
                    {{ executionStatusLabel(row.status) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="成功 / 失败" width="120">
                <template #default="{ row }">{{ row.succeeded }} / {{ row.failed }}</template>
              </el-table-column>
              <el-table-column prop="message" label="说明" min-width="220" show-overflow-tooltip />
            </el-table>
          </section>
        </el-tab-pane>

        <el-tab-pane label="节假日日历" name="calendars">
          <div class="toolbar tab-toolbar">
            <el-button
              v-if="canWriteCalendar"
              type="primary"
              @click="creatingCalendar = !creatingCalendar"
            >
              {{ creatingCalendar ? '收起' : '新建日历' }}
            </el-button>
            <span class="hint">每行一个节假日，格式：2026-01-01 元旦</span>
          </div>

          <section v-if="creatingCalendar" class="panel create-panel">
            <el-form label-width="88px">
              <el-form-item label="名称" required>
                <el-input
                  v-model.trim="calendarForm.name"
                  maxlength="128"
                  placeholder="如 2026 法定节假日"
                />
              </el-form-item>
              <el-form-item label="节假日">
                <el-input
                  v-model="calendarForm.holidays"
                  type="textarea"
                  :rows="5"
                  placeholder="2026-01-01 元旦"
                />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="saving" @click="createCalendar">
                  保存日历
                </el-button>
                <el-button @click="creatingCalendar = false">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="calendars"
            size="small"
            border
            empty-text="暂无日历"
          >
            <el-table-column prop="name" label="名称" min-width="200" />
            <el-table-column label="节假日数量" width="120">
              <template #default="{ row }">{{ row.holidays.length }}</template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canWriteCalendar" link type="danger" @click="removeCalendar(row.id)">
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </section>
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

interface SlotDraft {
  days: number[]
  time: string
  actions: ActionDraft[]
}

interface ExceptionDraft {
  date: string
  skip: boolean
}

const auth = useAuthStore()

const tab = ref('schedules')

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
.tabs-panel {
  padding: 4px 16px 16px;
}

.tab-toolbar {
  margin-bottom: 12px;
}

.create-panel {
  margin-bottom: 12px;
  padding: 16px 16px 0;
  background: var(--bms-bg-muted);
}

.stack {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.slot-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border: 1px dashed var(--bms-border-strong);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg);
}

.weekdays {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.inline-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.field-label {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.preview-panel {
  margin-top: 12px;
  overflow: hidden;
}

.occurrence-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 12px 16px;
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
</style>
