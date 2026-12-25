import type { components } from './generated/report'
import { apiRequest } from './http'
import { getAccessToken, getProjectId } from './session'

export type ReportTemplate = components['schemas']['ReportTemplate']

export type ReportTemplateUpsert = components['schemas']['ReportTemplateUpsert']

export type ReportSummary = components['schemas']['ReportSummary']

export type Report = components['schemas']['Report']

export type ReportPage = components['schemas']['ReportPage']

export type ReportGenerateResponse = components['schemas']['ReportGenerateResponse']

export const REPORT_KIND_LABELS: Record<string, string> = {
  ENERGY_DAILY: '能耗日报',
  ENERGY_MONTHLY: '能耗月报',
  ENERGY_YEARLY: '能耗年报',
  ALARM_STAT: '告警统计',
  RUNTIME_DURATION: '运行时长',
}

export const REPORT_STATUS_LABELS: Record<string, string> = {
  PENDING: '排队中',
  RUNNING: '生成中',
  SUCCEEDED: '已完成',
  FAILED: '失败',
}

export const reportApi = {
  listTemplates(): Promise<ReportTemplate[]> {
    return apiRequest<ReportTemplate[]>('/api/v1/report-templates')
  },

  initBuiltinTemplates(): Promise<ReportTemplate[]> {
    return apiRequest<ReportTemplate[]>('/api/v1/report-templates/builtin', { method: 'POST' })
  },

  createTemplate(input: ReportTemplateUpsert): Promise<ReportTemplate> {
    return apiRequest<ReportTemplate>('/api/v1/report-templates', { method: 'POST', body: input })
  },

  deleteTemplate(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/report-templates/${id}`, { method: 'DELETE' })
  },

  generate(input: {
    templateId: string
    periodStart?: string
    periodEnd?: string
  }): Promise<ReportGenerateResponse> {
    return apiRequest<ReportGenerateResponse>('/api/v1/reports:generate', {
      method: 'POST',
      body: input,
    })
  },

  list(params: { kind?: string; page?: number; size?: number }): Promise<ReportPage> {
    return apiRequest<ReportPage>('/api/v1/reports', { query: params })
  },

  get(id: string): Promise<Report> {
    return apiRequest<Report>(`/api/v1/reports/${id}`)
  },

  /** 下载导出文件：需要 Bearer Token，因此先 fetch 成 Blob 再触发下载。 */
  async download(id: string, format: 'XLSX' | 'PDF'): Promise<void> {
    const token = getAccessToken()
    const headers: Record<string, string> = {}
    if (token != null) {
      headers.Authorization = `Bearer ${token}`
    }
    const projectId = getProjectId()
    if (projectId != null) {
      headers['X-Project-Id'] = projectId
    }
    const response = await fetch(`/api/v1/reports/${id}/export?format=${format}`, { headers })
    if (!response.ok) {
      throw new Error(`导出失败（HTTP ${response.status}）`)
    }
    const blob = await response.blob()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `report-${id}.${format.toLowerCase()}`
    link.click()
    URL.revokeObjectURL(url)
  },
}
