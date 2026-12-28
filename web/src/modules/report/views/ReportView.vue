<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">报表</h2>
        <p class="page-subtitle">按模板生成能耗与告警报表，支持 Excel 与 PDF 导出</p>
      </div>
      <div class="toolbar">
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

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">报表模板</div>
        <div class="stat-value">{{ templates.length }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">报表记录</div>
        <div class="stat-value">{{ reports.length }}<span class="stat-unit">份</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已完成</div>
        <div class="stat-value">
          {{ reports.filter((report) => report.status === 'SUCCEEDED').length }}
          <span class="stat-unit">份</span>
        </div>
      </li>
    </ul>

    <div class="layout">
      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">报表模板</h3>
          <div class="toolbar">
            <el-button
              v-if="canWriteTemplate"
              :disabled="saving"
              @click="creatingTemplate = !creatingTemplate"
            >
              {{ creatingTemplate ? '收起' : '新建模板' }}
            </el-button>
            <el-button v-if="canWriteTemplate" :loading="saving" @click="initBuiltin">
              初始化内置模板
            </el-button>
          </div>
        </header>

        <div class="panel-body">
          <section v-if="creatingTemplate" class="panel create-panel">
            <el-form label-width="88px">
              <el-form-item label="名称" required>
                <el-input
                  v-model.trim="templateForm.name"
                  maxlength="128"
                  placeholder="如 楼宇能耗月报"
                />
              </el-form-item>
              <el-form-item label="类型" required>
                <el-select v-model="templateForm.kind" style="width: 200px">
                  <el-option
                    v-for="(label, kind) in REPORT_KIND_LABELS"
                    :key="kind"
                    :label="label"
                    :value="kind"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="cron">
                <el-input
                  v-model.trim="templateForm.cronExpr"
                  placeholder="可选，如 0 10 8 * * *"
                />
              </el-form-item>
              <el-form-item v-if="isEnergyKind(templateForm.kind)" label="能源类型">
                <el-select v-model="templateForm.energyType" style="width: 200px">
                  <el-option label="电" value="ELECTRICITY" />
                  <el-option label="水" value="WATER" />
                  <el-option label="燃气" value="GAS" />
                  <el-option label="蒸汽" value="STEAM" />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="saving" @click="createTemplate">
                  保存模板
                </el-button>
                <el-button @click="creatingTemplate = false">取消</el-button>
              </el-form-item>
            </el-form>
          </section>

          <el-table
            v-loading="loading"
            :data="templates"
            size="small"
            border
            empty-text="暂无模板，可点击「初始化内置模板」"
          >
            <el-table-column prop="name" label="名称" min-width="160" />
            <el-table-column label="类型" width="120">
              <template #default="{ row }">
                {{ REPORT_KIND_LABELS[row.kind] ?? row.kind }}
              </template>
            </el-table-column>
            <el-table-column label="定时" width="150">
              <template #default="{ row }">
                <span class="mono">{{ row.cronExpr ?? '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canGenerate" link type="primary" @click="selectTemplate(row)">
                  生成
                </el-button>
                <el-button
                  v-if="canWriteTemplate"
                  link
                  type="danger"
                  @click="removeTemplate(row.id)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <section class="panel">
        <header class="panel-head">
          <h3 class="panel-title">生成报表</h3>
          <div class="filter-bar">
            <el-select v-model="kindFilter" size="small" style="width: 140px">
              <el-option label="全部类型" value="" />
              <el-option
                v-for="(label, kind) in REPORT_KIND_LABELS"
                :key="kind"
                :label="label"
                :value="kind"
              />
            </el-select>
            <el-select v-model="statusFilter" size="small" style="width: 120px">
              <el-option label="全部状态" value="" />
              <el-option
                v-for="(label, status) in REPORT_STATUS_LABELS"
                :key="status"
                :label="label"
                :value="status"
              />
            </el-select>
            <span class="hint">共 {{ filteredReports.length }} 份</span>
          </div>
        </header>

        <div class="panel-body">
          <el-form label-width="88px" class="generate-form">
            <el-form-item label="模板" class="form-span">
              <el-select v-model="generateForm.templateId" placeholder="选择模板">
                <el-option
                  v-for="template in templates"
                  :key="template.id"
                  :label="template.name"
                  :value="template.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="起始">
              <el-input v-model="generateForm.periodStart" type="date" />
            </el-form-item>
            <el-form-item label="结束">
              <el-input v-model="generateForm.periodEnd" type="date" />
            </el-form-item>
            <el-form-item class="form-span generate-action">
              <el-button type="primary" :loading="generating" @click="generate">
                {{ generating ? '生成中…' : '生成' }}
              </el-button>
            </el-form-item>
          </el-form>
          <p class="hint">
            不填周期时按模板类型生成上一个完整周期（日报=昨天，月报=上月，年报=去年）。
          </p>

          <el-table
            v-loading="loading"
            :data="filteredReports"
            size="small"
            border
            :empty-text="reports.length === 0 ? '暂无报表，可先在左侧选择模板生成' : '没有符合筛选条件的报表'"
          >
            <el-table-column prop="name" label="报表" min-width="180" />
            <el-table-column label="类型" width="120">
              <template #default="{ row }">
                {{ REPORT_KIND_LABELS[row.kind] ?? row.kind }}
              </template>
            </el-table-column>
            <el-table-column label="周期" width="200">
              <template #default="{ row }">
                <span class="mono">{{ row.periodStart }} ~ {{ row.periodEnd }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="
                    row.status === 'SUCCEEDED'
                      ? 'success'
                      : row.status === 'FAILED'
                        ? 'danger'
                        : 'info'
                  "
                >
                  {{ REPORT_STATUS_LABELS[row.status] ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="说明" min-width="160">
              <template #default="{ row }">
                <span v-if="row.error != null" class="error-text">{{ row.error }}</span>
                <span v-else class="empty-inline">—</span>
              </template>
            </el-table-column>
            <el-table-column label="生成时间" width="170">
              <template #default="{ row }">
                <span class="mono">{{ formatTime(row.generatedAt) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150" fixed="right">
              <template #default="{ row }">
                <template v-if="row.status === 'SUCCEEDED'">
                  <el-button
                    link
                    type="primary"
                    :loading="downloadingKey === `${row.id}-XLSX`"
                    @click="download(row.id, 'XLSX')"
                  >
                    Excel
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    :loading="downloadingKey === `${row.id}-PDF`"
                    @click="download(row.id, 'PDF')"
                  >
                    PDF
                  </el-button>
                </template>
                <span v-else class="empty-inline">—</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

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

const kindFilter = ref('')

const statusFilter = ref('')

const downloadingKey = ref<string | null>(null)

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

const filteredReports = computed(() =>
  reports.value.filter((report) => {
    if (kindFilter.value !== '' && report.kind !== kindFilter.value) {
      return false
    }
    return statusFilter.value === '' || report.status === statusFilter.value
  }),
)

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
  try {
    const [templateList, reportPage] = await Promise.all([
      reportApi.listTemplates(),
      reportApi.list({ size: 50 }),
    ])
    templates.value = templateList
    reports.value = reportPage.items
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadTemplates(): Promise<void> {
  templates.value = await reportApi.listTemplates()
}

async function loadReports(): Promise<void> {
  reports.value = (await reportApi.list({ size: 50 })).items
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
  if (templateForm.name === '') {
    ElMessage.warning('请填写模板名称')
    return
  }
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
  try {
    await ElMessageBox.confirm('确认删除该报表模板？已生成的报表记录不受影响。', '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await reportApi.deleteTemplate(id)
    if (generateForm.templateId === id) {
      generateForm.templateId = ''
    }
    await loadTemplates()
    ElMessage.success('模板已删除')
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
  if (
    generateForm.periodStart !== '' &&
    generateForm.periodEnd !== '' &&
    generateForm.periodStart > generateForm.periodEnd
  ) {
    errorMessage.value = '结束日期不能早于开始日期'
    return
  }
  generating.value = true
  errorMessage.value = null
  notice.value = '报表生成中，请稍候…'
  try {
    const result = await reportApi.generate({
      templateId: generateForm.templateId,
      periodStart: generateForm.periodStart === '' ? undefined : generateForm.periodStart,
      periodEnd: generateForm.periodEnd === '' ? undefined : generateForm.periodEnd,
    })
    await pollReport(result.reportId)
    await loadReports()
  } catch (error) {
    notice.value = null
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
      notice.value = null
      errorMessage.value = report.error ?? '报表生成失败'
      return
    }
    await new Promise((resolve) => window.setTimeout(resolve, 500))
  }
  notice.value = null
  errorMessage.value = '报表生成超时，请稍后在列表中查看'
}

async function download(id: string, format: 'XLSX' | 'PDF'): Promise<void> {
  downloadingKey.value = `${id}-${format}`
  errorMessage.value = null
  try {
    await reportApi.download(id, format)
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    downloadingKey.value = null
  }
}

function formatTime(value: string | null | undefined): string {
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
.layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr);
  gap: 16px;
  align-items: start;
}

.create-panel {
  margin-bottom: 12px;
  padding: 16px 16px 0;
  background: var(--bms-bg-muted);
}

.generate-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
  align-items: start;
}

.form-span {
  grid-column: 1 / -1;
}

.generate-action {
  margin-bottom: 18px;
}

.error-text {
  color: var(--bms-danger);
}

@media (max-width: 1280px) {
  .layout {
    grid-template-columns: 1fr;
  }
}
</style>
