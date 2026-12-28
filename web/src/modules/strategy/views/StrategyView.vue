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
        <p class="stat-note">其中启用 {{ enabledScheduleCount }} 条</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">场景</div>
        <div class="stat-value">{{ scenes.length }}<span class="stat-unit">个</span></div>
        <p class="stat-note">动作按顺序执行，失败默认停止</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">节假日日历</div>
        <div class="stat-value">{{ calendars.length }}<span class="stat-unit">个</span></div>
        <p class="stat-note">日历中的日期不执行日程</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">近期执行失败</div>
        <div class="stat-value">{{ recentFailedCount }}<span class="stat-unit">次</span></div>
        <p class="stat-note">按最近 {{ executions.length }} 条执行记录统计</p>
      </li>
    </ul>

    <section class="panel tabs-panel">
      <el-tabs v-model="tab">
        <el-tab-pane label="日程" name="schedules">
          <div class="toolbar tab-toolbar">
            <el-button v-if="canWriteSchedule" type="primary" @click="openScheduleEditor()">
              新建日程
            </el-button>
            <el-input
              v-model="scheduleKeyword"
              clearable
              placeholder="按名称筛选日程"
              style="width: 220px"
            />
            <span class="hint">周计划 + 例外日；节假日日历中的日期不执行。</span>
          </div>

          <section v-if="scheduleEditorVisible" class="panel create-panel">
            <header class="panel-head">
              <h3 class="panel-title">
                {{ editingScheduleId == null ? '新建日程' : `编辑日程 · ${scheduleForm.name}` }}
              </h3>
              <el-button link @click="closeScheduleEditor">收起</el-button>
            </header>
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
                <span class="field-label cal-hint">命中日历中的日期时，该日时段全部跳过</span>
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
                    <div class="slot-head">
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
                      <span class="spacer" />
                      <el-input v-model="slot.time" type="time" style="width: 120px" />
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
                <el-button type="primary" :loading="saving" @click="submitSchedule">
                  {{ editingScheduleId == null ? '保存日程' : '保存修改' }}
                </el-button>
                <el-button @click="closeScheduleEditor">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="filteredSchedules"
            size="small"
            border
            empty-text="暂无日程，可新建周计划"
          >
            <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
            <el-table-column label="时段" min-width="240">
              <template #default="{ row }">{{ scheduleSlotsText(row) }}</template>
            </el-table-column>
            <el-table-column label="节假日日历" width="160">
              <template #default="{ row }">{{ calendarName(row.calendarId) }}</template>
            </el-table-column>
            <el-table-column label="启用" width="90" align="center">
              <template #default="{ row }">
                <el-switch
                  v-if="canWriteSchedule"
                  :model-value="row.enabled"
                  size="small"
                  @change="onScheduleSwitch(row, $event)"
                />
                <el-tag v-else size="small" :type="row.enabled ? 'success' : 'info'">
                  {{ row.enabled ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="previewSchedule(row)">预览</el-button>
                <el-button v-if="canWriteSchedule" link type="primary" @click="openScheduleEditor(row)">
                  编辑
                </el-button>
                <el-button v-if="canWriteSchedule" link type="danger" @click="removeSchedule(row)">
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <section v-if="previewScheduleId != null" class="panel preview-panel">
            <header class="panel-head">
              <h3 class="panel-title">执行计划 · {{ previewScheduleName }}</h3>
              <div class="panel-toolbar">
                <span class="field-label">起始日期</span>
                <el-input
                  v-model="previewFrom"
                  type="date"
                  style="width: 160px"
                  @change="loadPreview"
                />
                <el-button :loading="previewLoading" @click="loadPreview">重新预览</el-button>
                <el-button link @click="closePreview">关闭</el-button>
              </div>
            </header>
            <p class="preview-hint">
              {{ previewOccurrences.length }} 个时段；标记“跳过”表示命中例外日或节假日日历。
            </p>
            <ul v-if="previewOccurrences.length > 0" class="occurrence-list">
              <li v-for="(item, index) in previewOccurrences" :key="`occ-${index}`">
                <span class="occurrence-time">{{ formatTime(item.at) }}</span>
                <el-tag v-if="item.skipped" size="small" type="info">跳过</el-tag>
                <el-tag v-else size="small">{{ actionSummary(item.actions) }}</el-tag>
              </li>
            </ul>
            <p v-else class="empty">未来 7 天没有可执行时段</p>
          </section>
        </el-tab-pane>

        <el-tab-pane label="场景" name="scenes">
          <div class="toolbar tab-toolbar">
            <el-button v-if="canWriteScene" type="primary" @click="openSceneEditor()">
              新建场景
            </el-button>
            <el-input v-model="sceneKeyword" clearable placeholder="按名称筛选场景" style="width: 220px" />
            <span class="hint">动作按顺序执行；每个动作以创建人身份通过 M06 控制服务校验。</span>
          </div>

          <section v-if="sceneEditorVisible" class="panel create-panel">
            <header class="panel-head">
              <h3 class="panel-title">
                {{ editingSceneId == null ? '新建场景' : `编辑场景 · ${sceneForm.name}` }}
              </h3>
              <el-button link @click="closeSceneEditor">收起</el-button>
            </header>
            <el-form label-width="88px">
              <el-form-item label="名称" required>
                <el-input v-model.trim="sceneForm.name" maxlength="128" placeholder="如 下班全关" />
              </el-form-item>
              <el-form-item label="间隔（秒）">
                <el-input-number v-model="sceneForm.intervalS" :min="0" :max="60" />
                <span class="field-label">动作之间的等待时间，默认 2 秒，避免冲击电网</span>
              </el-form-item>
              <el-form-item label="失败策略">
                <el-select v-model="sceneForm.failureStrategy" style="width: 220px">
                  <el-option label="停止后续动作（推荐）" value="STOP" />
                  <el-option label="继续执行剩余动作" value="CONTINUE" />
                </el-select>
              </el-form-item>
              <el-form-item label="动作">
                <ActionRowsEditor v-model="sceneForm.actions" :points="points" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="saving" @click="submitScene">
                  {{ editingSceneId == null ? '保存场景' : '保存修改' }}
                </el-button>
                <el-button @click="closeSceneEditor">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="filteredScenes"
            size="small"
            border
            empty-text="暂无场景，可新建一键执行动作"
          >
            <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
            <el-table-column label="动作" width="110">
              <template #default="{ row }">{{ actionSummary(row.actions) }}</template>
            </el-table-column>
            <el-table-column label="间隔" width="90">
              <template #default="{ row }">{{ row.intervalS ?? 2 }} 秒</template>
            </el-table-column>
            <el-table-column label="失败策略" width="110">
              <template #default="{ row }">
                {{ row.failureStrategy === 'CONTINUE' ? '继续执行' : '立即停止' }}
              </template>
            </el-table-column>
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-if="canExecuteScene"
                  link
                  type="primary"
                  :loading="executingSceneId === row.id"
                  :disabled="executingSceneId != null"
                  @click="executeScene(row)"
                >
                  执行
                </el-button>
                <el-button v-if="canWriteScene" link type="primary" @click="openSceneEditor(row)">
                  编辑
                </el-button>
                <el-button v-if="canWriteScene" link type="danger" @click="removeScene(row)">
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <section class="panel preview-panel">
            <header class="panel-head">
              <h3 class="panel-title">执行记录</h3>
              <div class="panel-toolbar">
                <el-select
                  v-model="execTrigger"
                  clearable
                  placeholder="触发来源"
                  style="width: 130px"
                >
                  <el-option label="场景" value="SCENE" />
                  <el-option label="日程" value="SCHEDULE" />
                </el-select>
                <el-select v-model="execStatus" clearable placeholder="执行状态" style="width: 140px">
                  <el-option label="执行中" value="RUNNING" />
                  <el-option label="成功" value="SUCCEEDED" />
                  <el-option label="部分成功" value="PARTIAL" />
                  <el-option label="失败" value="FAILED" />
                </el-select>
                <el-button :loading="executionLoading" @click="loadExecutions">刷新</el-button>
              </div>
            </header>
            <el-table
              v-loading="executionLoading"
              :data="filteredExecutions"
              size="small"
              border
              empty-text="暂无执行记录"
            >
              <el-table-column label="开始时间" width="180">
                <template #default="{ row }">{{ formatTime(row.startedAt) }}</template>
              </el-table-column>
              <el-table-column label="触发" width="90">
                <template #default="{ row }">{{ triggerLabel(row.triggerType) }}</template>
              </el-table-column>
              <el-table-column label="触发对象" min-width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ executionTarget(row) }}</template>
              </el-table-column>
              <el-table-column label="状态" width="110">
                <template #default="{ row }">
                  <el-tag size="small" :type="executionTone(row.status)">
                    {{ executionStatusLabel(row.status) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="成功 / 失败" width="120">
                <template #default="{ row }">{{ row.succeeded }} / {{ row.failed }}</template>
              </el-table-column>
              <el-table-column prop="message" label="说明" min-width="220" show-overflow-tooltip />
            </el-table>
            <p class="pager-hint">仅展示最近 {{ executions.length }} 条执行记录</p>
          </section>
        </el-tab-pane>

        <el-tab-pane label="节假日日历" name="calendars">
          <div class="toolbar tab-toolbar">
            <el-button v-if="canWriteCalendar" type="primary" @click="creatingCalendar = true">
              新建日历
            </el-button>
            <span class="hint">每行一个节假日，格式：2026-01-01 元旦</span>
          </div>

          <section v-if="creatingCalendar" class="panel create-panel">
            <header class="panel-head">
              <h3 class="panel-title">新建节假日日历</h3>
              <el-button link @click="creatingCalendar = false">收起</el-button>
            </header>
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
            empty-text="暂无节假日日历"
          >
            <el-table-column type="expand">
              <template #default="{ row }">
                <div class="holiday-list">
                  <el-tag
                    v-for="holiday in row.holidays"
                    :key="`${row.id}-${holiday.date}`"
                    size="small"
                    effect="plain"
                  >
                    {{ holiday.date }} {{ holiday.name }}
                  </el-tag>
                  <span v-if="row.holidays.length === 0" class="hint">未配置节假日</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="名称" min-width="220" />
            <el-table-column label="节假日数量" width="120">
              <template #default="{ row }">{{ row.holidays.length }}</template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canWriteCalendar" link type="danger" @click="removeCalendar(row)">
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
import { ElMessage, ElMessageBox } from 'element-plus'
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

const previewScheduleId = ref<string | null>(null)

const previewScheduleName = ref('')

const previewFrom = ref(todayString())

const previewLoading = ref(false)

const loading = ref(false)

const saving = ref(false)

const executionLoading = ref(false)

const executingSceneId = ref<string | null>(null)

const scheduleKeyword = ref('')

const sceneKeyword = ref('')

const execTrigger = ref<'' | 'SCENE' | 'SCHEDULE'>('')

const execStatus = ref<'' | StrategyExecution['status']>('')

const scheduleEditorVisible = ref(false)

const editingScheduleId = ref<string | null>(null)

const sceneEditorVisible = ref(false)

const editingSceneId = ref<string | null>(null)

const creatingCalendar = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const scheduleForm = reactive({
  name: '',
  calendarId: '',
  enabled: true,
  version: null as number | null,
  slots: [] as SlotDraft[],
  exceptions: [] as ExceptionDraft[],
})

const sceneForm = reactive({
  name: '',
  intervalS: 2,
  failureStrategy: 'STOP',
  version: null as number | null,
  actions: [] as ActionDraft[],
})

const calendarForm = reactive({ name: '', holidays: '' })

const canWriteSchedule = computed(() => auth.hasPermission('strategy:schedule:write'))

const canWriteScene = computed(() => auth.hasPermission('strategy:scene:write'))

const canExecuteScene = computed(() => auth.hasPermission('strategy:scene:execute'))

const canWriteCalendar = computed(() => auth.hasPermission('strategy:calendar:write'))

const enabledScheduleCount = computed(() => schedules.value.filter((item) => item.enabled).length)

const recentFailedCount = computed(
  () => executions.value.filter((item) => item.status === 'FAILED').length,
)

const filteredSchedules = computed(() => {
  const keyword = scheduleKeyword.value.trim()
  if (keyword === '') {
    return schedules.value
  }
  return schedules.value.filter((item) => item.name.includes(keyword))
})

const filteredScenes = computed(() => {
  const keyword = sceneKeyword.value.trim()
  if (keyword === '') {
    return scenes.value
  }
  return scenes.value.filter((item) => item.name.includes(keyword))
})

const filteredExecutions = computed(() =>
  executions.value.filter((item) => {
    if (execTrigger.value !== '' && item.triggerType !== execTrigger.value) {
      return false
    }
    if (execStatus.value !== '' && item.status !== execStatus.value) {
      return false
    }
    return true
  }),
)

onMounted(() => {
  resetScheduleForm()
  resetSceneForm()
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
  executionLoading.value = true
  try {
    executions.value = (await strategyApi.listExecutions({ size: 50 })).items
  } catch {
    executions.value = []
  } finally {
    executionLoading.value = false
  }
}

function resetScheduleForm(): void {
  scheduleForm.name = ''
  scheduleForm.calendarId = ''
  scheduleForm.enabled = true
  scheduleForm.version = null
  scheduleForm.exceptions = []
  scheduleForm.slots = [newSlot()]
}

function resetSceneForm(): void {
  sceneForm.name = ''
  sceneForm.intervalS = 2
  sceneForm.failureStrategy = 'STOP'
  sceneForm.version = null
  sceneForm.actions = [{ pointId: '', value: '1' }]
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

function openScheduleEditor(schedule?: Schedule): void {
  resetScheduleForm()
  editingScheduleId.value = schedule?.id ?? null
  if (schedule != null) {
    scheduleForm.name = schedule.name
    scheduleForm.calendarId = schedule.calendarId ?? ''
    scheduleForm.enabled = schedule.enabled
    scheduleForm.version = schedule.version ?? null
    scheduleForm.slots =
      schedule.slots.length > 0
        ? schedule.slots.map((slot) => ({
            days: [...slot.daysOfWeek],
            time: slot.time,
            actions: (slot.actions ?? []).map(actionDraft),
          }))
        : [newSlot()]
    scheduleForm.exceptions = (schedule.exceptions ?? []).map((exception) => ({
      date: exception.date,
      skip: exception.skip !== false,
    }))
  }
  scheduleEditorVisible.value = true
}

function closeScheduleEditor(): void {
  scheduleEditorVisible.value = false
  editingScheduleId.value = null
  resetScheduleForm()
}

function openSceneEditor(scene?: Scene): void {
  resetSceneForm()
  editingSceneId.value = scene?.id ?? null
  if (scene != null) {
    sceneForm.name = scene.name
    sceneForm.intervalS = scene.intervalS ?? 2
    sceneForm.failureStrategy = scene.failureStrategy ?? 'STOP'
    sceneForm.version = scene.version ?? null
    sceneForm.actions =
      scene.actions.length > 0 ? scene.actions.map(actionDraft) : [{ pointId: '', value: '1' }]
  }
  sceneEditorVisible.value = true
}

function closeSceneEditor(): void {
  sceneEditorVisible.value = false
  editingSceneId.value = null
  resetSceneForm()
}

function actionDraft(action: { pointId: string; value: number | boolean | null }): ActionDraft {
  return {
    pointId: action.pointId,
    value: action.value == null ? '' : String(action.value),
  }
}

async function submitSchedule(): Promise<void> {
  if (scheduleForm.name.trim() === '') {
    errorMessage.value = '请填写日程名称'
    return
  }
  const slots = scheduleForm.slots
    .filter((slot) => slot.days.length > 0 && slot.time !== '')
    .map((slot) => ({
      daysOfWeek: [...slot.days].sort((left, right) => left - right),
      time: slot.time,
      actions: toActionInputs(slot.actions),
    }))
  if (slots.length === 0) {
    errorMessage.value = '至少需要一个有效时段（选择星期并填写时间）'
    return
  }
  const exceptions = scheduleForm.exceptions
    .filter((exception) => exception.date !== '')
    .map((exception) => ({ date: exception.date, skip: exception.skip, actions: [] }))
  const input: ScheduleUpsert = {
    name: scheduleForm.name.trim(),
    calendarId: scheduleForm.calendarId === '' ? undefined : scheduleForm.calendarId,
    enabled: scheduleForm.enabled,
    slots,
    exceptions,
  }
  saving.value = true
  errorMessage.value = null
  notice.value = null
  try {
    if (editingScheduleId.value == null) {
      await strategyApi.createSchedule(input)
      notice.value = '日程已创建'
    } else {
      if (scheduleForm.version != null) {
        input.version = scheduleForm.version
      }
      await strategyApi.updateSchedule(editingScheduleId.value, input)
      notice.value = '日程已更新'
    }
    closeScheduleEditor()
    await loadSchedules()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function submitScene(): Promise<void> {
  if (sceneForm.name.trim() === '') {
    errorMessage.value = '请填写场景名称'
    return
  }
  const actions = toActionInputs(sceneForm.actions)
  if (actions.length === 0) {
    errorMessage.value = '场景至少需要一个有效动作'
    return
  }
  const input: SceneUpsert = {
    name: sceneForm.name.trim(),
    intervalS: sceneForm.intervalS,
    failureStrategy: sceneForm.failureStrategy as SceneUpsert['failureStrategy'],
    actions,
  }
  saving.value = true
  errorMessage.value = null
  notice.value = null
  try {
    if (editingSceneId.value == null) {
      await strategyApi.createScene(input)
      notice.value = '场景已创建'
    } else {
      if (sceneForm.version != null) {
        input.version = sceneForm.version
      }
      await strategyApi.updateScene(editingSceneId.value, input)
      notice.value = '场景已更新'
    }
    closeSceneEditor()
    await loadScenes()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function createCalendar(): Promise<void> {
  if (calendarForm.name.trim() === '') {
    errorMessage.value = '请填写日历名称'
    return
  }
  const holidays = calendarForm.holidays
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line !== '')
    .map((line) => {
      const [date, name] = line.split(/\s+/, 2)
      return { date, name }
    })
    .filter((holiday) => /^\d{4}-\d{2}-\d{2}$/.test(holiday.date))
  if (holidays.length === 0) {
    errorMessage.value = '至少填写一个合法日期，格式：2026-01-01 元旦'
    return
  }
  const input: CalendarUpsert = { name: calendarForm.name.trim(), holidays }
  saving.value = true
  errorMessage.value = null
  notice.value = null
  try {
    await strategyApi.createCalendar(input)
    creatingCalendar.value = false
    notice.value = '节假日日历已创建'
    calendarForm.name = ''
    calendarForm.holidays = ''
    await loadCalendars()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

function schedulePayload(schedule: Schedule, patch: Partial<ScheduleUpsert>): ScheduleUpsert {
  return {
    name: schedule.name,
    calendarId: schedule.calendarId,
    enabled: schedule.enabled,
    slots: schedule.slots.map((slot) => ({
      daysOfWeek: [...slot.daysOfWeek],
      time: slot.time,
      actions: slot.actions ?? [],
    })),
    exceptions: (schedule.exceptions ?? []).map((exception) => ({
      date: exception.date,
      skip: exception.skip !== false,
      actions: exception.actions ?? [],
    })),
    version: schedule.version,
    ...patch,
  }
}

async function onScheduleSwitch(
  schedule: Schedule,
  value: string | number | boolean,
): Promise<void> {
  const enabled = Boolean(value)
  errorMessage.value = null
  notice.value = null
  try {
    await strategyApi.updateSchedule(schedule.id, schedulePayload(schedule, { enabled }))
    schedule.enabled = enabled
    notice.value = `日程「${schedule.name}」已${enabled ? '启用' : '停用'}`
  } catch (error) {
    errorMessage.value = toMessage(error)
    await loadSchedules()
  }
}

async function previewSchedule(schedule: Schedule): Promise<void> {
  previewScheduleId.value = schedule.id
  previewScheduleName.value = schedule.name
  await loadPreview()
}

async function loadPreview(): Promise<void> {
  if (previewScheduleId.value == null) {
    return
  }
  previewLoading.value = true
  errorMessage.value = null
  try {
    previewOccurrences.value = await strategyApi.previewSchedule(
      previewScheduleId.value,
      previewFrom.value === '' ? undefined : previewFrom.value,
    )
  } catch (error) {
    previewOccurrences.value = []
    errorMessage.value = toMessage(error)
  } finally {
    previewLoading.value = false
  }
}

function closePreview(): void {
  previewScheduleId.value = null
  previewScheduleName.value = ''
  previewOccurrences.value = []
}

async function removeSchedule(schedule: Schedule): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除日程「${schedule.name}」？删除后按该日程下发的指令不再执行。`,
      '删除日程',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await strategyApi.deleteSchedule(schedule.id)
    if (previewScheduleId.value === schedule.id) {
      closePreview()
    }
    notice.value = '日程已删除'
    await loadSchedules()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function removeScene(scene: Scene): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除场景「${scene.name}」？`, '删除场景', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await strategyApi.deleteScene(scene.id)
    notice.value = '场景已删除'
    await loadScenes()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function removeCalendar(calendar: Calendar): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除节假日日历「${calendar.name}」？引用该日历的日程将不再跳过节假日。`,
      '删除节假日日历',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await strategyApi.deleteCalendar(calendar.id)
    notice.value = '节假日日历已删除'
    await Promise.all([loadCalendars(), loadSchedules()])
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

async function executeScene(scene: Scene): Promise<void> {
  const strategy = scene.failureStrategy === 'CONTINUE' ? '继续执行剩余动作' : '立即停止后续动作'
  try {
    await ElMessageBox.confirm(
      `将依次执行 ${scene.actions.length} 个动作，间隔 ${scene.intervalS ?? 2} 秒，失败时${strategy}。确认执行？`,
      '执行场景',
      { type: 'warning', confirmButtonText: '立即执行', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  executingSceneId.value = scene.id
  errorMessage.value = null
  notice.value = null
  try {
    const result = await strategyApi.executeScene(scene.id)
    notice.value = `场景「${scene.name}」已开始执行（记录 ${result.executionId}）`
    window.setTimeout(() => {
      void loadExecutions()
    }, 1200)
    await loadExecutions()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    executingSceneId.value = null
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

function executionTarget(execution: StrategyExecution): string {
  if (execution.triggerType === 'SCENE') {
    const scene = scenes.value.find((item) => item.id === execution.sceneId)
    return scene?.name ?? execution.sceneId ?? '—'
  }
  const schedule = schedules.value.find((item) => item.id === execution.scheduleId)
  return schedule?.name ?? execution.scheduleId ?? '—'
}

function executionTone(
  status: StrategyExecution['status'],
): 'success' | 'warning' | 'danger' | 'info' {
  if (status === 'SUCCEEDED') {
    return 'success'
  }
  if (status === 'FAILED') {
    return 'danger'
  }
  if (status === 'PARTIAL') {
    return 'warning'
  }
  return 'info'
}

function todayString(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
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
  padding: 0 16px 16px;
  background: var(--bms-bg-muted);
}

.create-panel .panel-head {
  padding-left: 0;
  padding-right: 0;
  border-bottom: 1px dashed var(--bms-border);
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

.slot-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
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
  margin-left: 8px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.cal-hint {
  margin-left: 12px;
}

.preview-panel {
  margin-top: 12px;
  overflow: hidden;
}

.preview-hint {
  margin: 0;
  padding: 10px 16px 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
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

.holiday-list {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  padding: 8px 16px;
}

.pager-hint {
  margin: 0;
  padding: 8px 16px;
  font-size: 12px;
  color: var(--bms-text-muted);
}

.empty {
  padding: 16px;
}
</style>
