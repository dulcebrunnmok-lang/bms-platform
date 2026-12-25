<template>
  <section class="report-page">
    <header class="page-head">
      <h2 class="page-title">报表</h2>
      <span class="spacer" />
      <button type="button" class="tool-button" :disabled="loading" @click="reload()">刷新</button>
    </header>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <div class="layout">
      <section class="panel">
        <div class="panel-head">
          <h3 class="panel-title">报表模板</h3>
          <button
            v-if="canWriteTemplate"
            type="button"
            class="tool-button"
            @click="creatingTemplate = !creatingTemplate"
          >
            {{ creatingTemplate ? '收起' : '新建模板' }}
          </button>
          <button v-if="canWriteTemplate" type="button" class="tool-button" @click="initBuiltin">
            初始化内置模板
          </button>
        </div>

        <form v-if="creatingTemplate" class="create-panel" @submit.prevent="createTemplate">
          <label class="field">
            <span>名称</span>
            <input v-model.trim="templateForm.name" type="text" required maxlength="128" />
          </label>
          <label class="field">
            <span>类型</span>
            <select v-model="templateForm.kind">
              <option v-for="(label, kind) in REPORT_KIND_LABELS" :key="kind" :value="kind">
                {{ label }}
              </option>
            </select>
          </label>
          <label class="field">
            <span>cron（可选）</span>
            <input v-model.trim="templateForm.cronExpr" type="text" placeholder="0 10 8 * * *" />
          </label>
          <label v-if="isEnergyKind(templateForm.kind)" class="field">
            <span>能源类型</span>
            <select v-model="templateForm.energyType">
              <option value="ELECTRICITY">电</option>
              <option value="WATER">水</option>
              <option value="GAS">燃气</option>
              <option value="STEAM">蒸汽</option>
            </select>
          </label>
          <button type="submit" class="primary" :disabled="saving">保存模板</button>
        </form>

        <table class="data-table">
          <thead>
            <tr>
              <th>名称</th>
              <th>类型</th>
              <th>定时</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="template in templates" :key="template.id">
              <td>{{ template.name }}</td>
              <td>{{ REPORT_KIND_LABELS[template.kind] ?? template.kind }}</td>
              <td class="mono">{{ template.cronExpr ?? '—' }}</td>
              <td class="actions">
                <button
                  v-if="canGenerate"
                  type="button"
                  class="link-button"
                  @click="selectTemplate(template)"
                >
                  生成
                </button>
                <button
                  v-if="canWriteTemplate"
                  type="button"
                  class="link-button danger-text"
                  @click="removeTemplate(template.id)"
                >
                  删除
                </button>
              </td>
            </tr>
            <tr v-if="templates.length === 0">
              <td colspan="4" class="empty">暂无模板，可点击「初始化内置模板」</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section class="panel">
        <div class="panel-head">
          <h3 class="panel-title">生成报表</h3>
        </div>
        <div class="generate-row">
          <label class="field">
            <span>模板</span>
            <select v-model="generateForm.templateId">
              <option value="">选择模板</option>
              <option v-for="template in templates" :key="template.id" :value="template.id">
                {{ template.name }}
              </option>
            </select>
          </label>
          <label class="field">
            <span>起始</span>
            <input v-model="generateForm.periodStart" type="date" />
          </label>
          <label class="field">
            <span>结束</span>
            <input v-model="generateForm.periodEnd" type="date" />
          </label>
          <button type="button" class="primary" :disabled="generating" @click="generate">
            {{ generating ? '生成中…' : '生成' }}
          </button>
        </div>
        <p class="hint">不填周期时按模板类型生成上一个完整周期（日报=昨天，月报=上月，年报=去年）。</p>

        <table class="data-table">
          <thead>
            <tr>
              <th>报表</th>
              <th>类型</th>
              <th>周期</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="report in reports" :key="report.id">
              <td>{{ report.name }}</td>
              <td>{{ REPORT_KIND_LABELS[report.kind] ?? report.kind }}</td>
              <td class="mono">{{ report.periodStart }} ~ {{ report.periodEnd }}</td>
              <td>
                <span class="tag" :class="{ muted: report.status !== 'SUCCEEDED' }">
                  {{ REPORT_STATUS_LABELS[report.status] ?? report.status }}
                </span>
              </td>
              <td class="actions">
                <button
                  v-if="report.status === 'SUCCEEDED'"
                  type="button"
                  class="link-button"
                  @click="download(report.id, 'XLSX')"
                >
                  Excel
                </button>
                <button
                  v-if="report.status === 'SUCCEEDED'"
                  type="button"
                  class="link-button"
                  @click="download(report.id, 'PDF')"
                >
                  PDF
                </button>
                <span v-if="report.error != null" class="error-text">{{ report.error }}</span>
              </td>
            </tr>
            <tr v-if="reports.length === 0">
              <td colspan="5" class="empty">暂无报表</td>
            </tr>
          </tbody>
        </table>
      </section>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'

import { ApiError } from '@/api/http'
import {
  REPORT_KIND_LABELS,
  REPORT_STATUS_LABELS,
  reportApi,
  type ReportSummary,
  type ReportTemplate,
  type ReportTemplateUpsert,
} from '@/api/report'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const templates = ref<ReportTemplate[]>([])

const reports = ref<ReportSummary[]>([])

const loading = ref(false)

const saving = ref(false)

const generating = ref(false)

const creatingTemplate = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const templateForm = reactive({
  name: '',
  kind: 'ENERGY_MONTHLY',
  cronExpr: '',
  energyType: 'ELECTRICITY',
})

const generateForm = reactive({ templateId: '', periodStart: '', periodEnd: '' })

const canWriteTemplate = computed(() => auth.hasPermission('rpt:template:write'))

const canGenerate = computed(() => auth.hasPermission('rpt:report:generate'))

onMounted(() => {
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
  await Promise.all([loadTemplates(), loadReports()])
  loading.value = false
}

async function loadTemplates(): Promise<void> {
  try {
    templates.value = await reportApi.listTemplates()
  } catch {
    templates.value = []
  }
}

async function loadReports(): Promise<void> {
  try {
    reports.value = (await reportApi.list({ size: 50 })).items
  } catch {
    reports.value = []
  }
}

function isEnergyKind(kind: string): boolean {
  return kind.startsWith('ENERGY_')
}

async function initBuiltin(): Promise<void> {
  saving.value = true
  errorMessage.value = null
  try {
    templates.value = await reportApi.initBuiltinTemplates()
    notice.value = '内置模板已就绪'
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function createTemplate(): Promise<void> {
  saving.value = true
  errorMessage.value = null
  try {
    await reportApi.createTemplate({
      name: templateForm.name,
      kind: templateForm.kind as ReportTemplateUpsert['kind'],
      cronExpr: templateForm.cronExpr === '' ? undefined : templateForm.cronExpr,
      enabled: true,
      params: isEnergyKind(templateForm.kind)
        ? { energyType: templateForm.energyType }
        : {},
    })
    creatingTemplate.value = false
    templateForm.name = ''
    notice.value = '模板已创建'
    await loadTemplates()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function removeTemplate(id: string): Promise<void> {
  if (!window.confirm('确认删除该报表模板？')) {
    return
  }
  try {
    await reportApi.deleteTemplate(id)
    await loadTemplates()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function selectTemplate(template: ReportTemplate): void {
  generateForm.templateId = template.id
  generateForm.periodStart = ''
  generateForm.periodEnd = ''
}

async function generate(): Promise<void> {
  if (generateForm.templateId === '') {
    errorMessage.value = '请选择报表模板'
    return
  }
  generating.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const result = await reportApi.generate({
      templateId: generateForm.templateId,
      periodStart: generateForm.periodStart === '' ? undefined : generateForm.periodStart,
      periodEnd: generateForm.periodEnd === '' ? undefined : generateForm.periodEnd,
    })
    notice.value = `已提交生成任务（${result.taskId}）`
    await pollReport(result.reportId)
    await loadReports()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    generating.value = false
  }
}

async function pollReport(id: string): Promise<void> {
  for (let attempt = 0; attempt < 40; attempt += 1) {
    const report = await reportApi.get(id)
    if (report.status === 'SUCCEEDED') {
      notice.value = '报表已生成'
      return
    }
    if (report.status === 'FAILED') {
      errorMessage.value = report.error ?? '报表生成失败'
      return
    }
    await new Promise((resolve) => window.setTimeout(resolve, 500))
  }
  errorMessage.value = '报表生成超时，请稍后在列表中查看'
}

async function download(id: string, format: 'XLSX' | 'PDF'): Promise<void> {
  errorMessage.value = null
  try {
    await reportApi.download(id, format)
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.report-page {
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

.layout {
  display: grid;
  grid-template-columns: minmax(360px, 1fr) minmax(420px, 1.4fr);
  gap: 12px;
}

.panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.create-panel,
.generate-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px;
  border: 1px dashed var(--bms-border);
  border-radius: 4px;
}

.field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field input,
.field select {
  min-width: 120px;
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

.mono {
  font-variant-numeric: tabular-nums;
}

.actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.link-button {
  padding: 0;
  border: none;
  background: none;
  color: #2563eb;
  font-size: 12px;
  cursor: pointer;
}

.danger-text,
.error-text {
  color: #b91c1c;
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

@media (max-width: 1100px) {
  .layout {
    grid-template-columns: 1fr;
  }
}
</style>
