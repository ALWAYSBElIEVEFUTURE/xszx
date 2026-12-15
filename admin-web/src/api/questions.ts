import { http } from './http'
import { getAccessToken } from '@/utils/token'
import type { PageResult } from '@/types/api'

/** 题型：1 单选 / 2 多选 / 3 判断 / 4 简答 */
export type QuestionType = 1 | 2 | 3 | 4
/** 难度：1 简单 / 2 中等 / 3 困难 */
export type QuestionDifficulty = 1 | 2 | 3
/** 状态：1 已上架 / 2 已下架 / 3 待审核 / 5 已驳回（4 草稿为预留值） */
export type QuestionStatus = 1 | 2 | 3 | 5

export interface QuestionStageOption {
  id: number
  name: string
}

export interface QuestionStageGroup {
  subjectId: number
  subjectName: string
  stages: QuestionStageOption[]
}

export interface QuestionStats {
  totalCount: number
  publishedCount: number
  pendingCount: number
  singleCount: number
  multipleCount: number
  judgeCount: number
  shortCount: number
  stages: QuestionStageGroup[]
}

export interface QuestionListItem {
  id: number
  content: string
  stageId: number | null
  stageName: string | null
  subjectId: number | null
  subjectName: string | null
  type: QuestionType
  difficulty: QuestionDifficulty
  status: QuestionStatus
  rejectReason: string | null
  tags: string | null
  createdAt: string
}

export interface QuestionQueryParams {
  keyword?: string
  subjectId?: number
  stageId?: number
  type?: QuestionType
  difficulty?: QuestionDifficulty
  status?: QuestionStatus
  page?: number
  pageSize?: number
}

export interface QuestionOptionItem {
  optionKey: string
  content: string
  correct: boolean
  sortOrder: number
}

export interface QuestionDetail {
  id: number
  content: string
  stageId: number
  stageName: string | null
  subjectId: number | null
  subjectName: string | null
  type: QuestionType
  difficulty: QuestionDifficulty
  status: QuestionStatus
  rejectReason: string | null
  answer: string | null
  analysis: string | null
  tags: string | null
  options: QuestionOptionItem[]
  doneCount: number
  correctCount: number
  accuracyRate: number
  createdAt: string
}

export interface QuestionOptionInput {
  content: string
  correct: boolean
}

export interface SaveQuestionPayload {
  stageId: number
  type: QuestionType
  difficulty: QuestionDifficulty
  content: string
  tags?: string | null
  answer?: string | null
  analysis?: string | null
  options: QuestionOptionInput[]
}

export interface QuestionImportWarning {
  row: number
  reason: string
}

export interface QuestionImportPreview {
  previewToken: string
  fileName: string
  fileSize: number
  totalCount: number
  validCount: number
  warningCount: number
  warnings: QuestionImportWarning[]
}

export interface QuestionImportConfirmResult {
  totalCount: number
}

function buildQueryParams(params: QuestionQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.keyword) query.keyword = params.keyword
  if (params.subjectId !== undefined) query.subjectId = params.subjectId
  if (params.stageId !== undefined) query.stageId = params.stageId
  if (params.type !== undefined) query.type = params.type
  if (params.difficulty !== undefined) query.difficulty = params.difficulty
  if (params.status !== undefined) query.status = params.status
  if (params.page !== undefined) query.page = params.page
  if (params.pageSize !== undefined) query.pageSize = params.pageSize
  return query
}

function buildFilterQueryString(params: QuestionQueryParams): string {
  const query = buildQueryParams({
    keyword: params.keyword,
    subjectId: params.subjectId,
    stageId: params.stageId,
    type: params.type,
    difficulty: params.difficulty,
    status: params.status
  })
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value))
    }
  }
  return search.toString()
}

function parseDownloadFileName(disposition: string | null, fallback: string): string {
  if (!disposition) return fallback
  const starMatch = disposition.match(/filename\*\s*=\s*UTF-8''([^;]+)/i)
  if (starMatch?.[1]) {
    try {
      return decodeURIComponent(starMatch[1].trim().replace(/^"|"$/g, ''))
    } catch {
      // 解析失败时回退普通 filename
    }
  }
  const match = disposition.match(/filename\s*=\s*"?([^";]+)"?/i)
  return match?.[1]?.trim() || fallback
}

async function fetchBlobAndDownload(url: string, fallbackName: string, errorMessage: string): Promise<void> {
  const response = await fetch(url, {
    method: 'GET',
    headers: { Authorization: `Bearer ${getAccessToken()}` }
  })
  if (!response.ok) {
    let message = errorMessage
    try {
      const body = await response.json()
      if (body?.message) message = body.message
    } catch {
      // 忽略非 JSON 响应体
    }
    throw new Error(message)
  }
  const blob = await response.blob()
  const fileName = parseDownloadFileName(response.headers.get('Content-Disposition'), fallbackName)
  const downloadUrl = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = downloadUrl
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(downloadUrl)
}

export const questionsApi = {
  /** A-Q01 统计卡 + 阶段字典 */
  stats() {
    return http.get<QuestionStats>('/admin/v1/questions/stats')
  },
  /** A-Q02 题目列表 */
  list(params: QuestionQueryParams = {}) {
    return http.get<PageResult<QuestionListItem>>(
      '/admin/v1/questions',
      buildQueryParams(params)
    )
  },
  /** A-Q03 题目详情 */
  detail(id: number) {
    return http.get<QuestionDetail>(`/admin/v1/questions/${id}`)
  },
  /** A-Q04 新增题目 */
  create(payload: SaveQuestionPayload) {
    return http.post<void>('/admin/v1/questions', payload)
  },
  /** A-Q05 编辑题目 */
  update(id: number, payload: SaveQuestionPayload) {
    return http.put<void>(`/admin/v1/questions/${id}`, payload)
  },
  /** A-Q06 删除题目 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/questions/${id}`)
  },
  /** A-Q07 审核 */
  audit(id: number, pass: boolean, rejectReason?: string) {
    return http.post<void>(`/admin/v1/questions/${id}/audit`, { pass, rejectReason })
  },
  /** A-Q08 上架 / 下架 */
  changeStatus(id: number, action: 'on' | 'off') {
    return http.post<void>(`/admin/v1/questions/${id}/status`, { action })
  },
  /** A-Q09 重新提交审核 */
  resubmit(id: number) {
    return http.post<void>(`/admin/v1/questions/${id}/resubmit`)
  },
  /** A-Q10 批量上架 / 下架 */
  batchStatus(ids: number[], action: 'on' | 'off') {
    return http.post<void>('/admin/v1/questions/batch-status', { ids, action })
  },
  /** A-Q11 批量删除 */
  batchDelete(ids: number[]) {
    return http.post<void>('/admin/v1/questions/batch-delete', { ids })
  },
  /** A-Q12 导入预览 */
  importPreview(file: File) {
    const form = new FormData()
    form.append('file', file)
    return http.post<QuestionImportPreview>('/admin/v1/questions/import/preview', form)
  },
  /** A-Q13 确认导入 */
  importConfirm(previewToken: string) {
    return http.post<QuestionImportConfirmResult>('/admin/v1/questions/import/confirm', {
      previewToken
    })
  },
  /** A-Q14 下载导入模板 */
  downloadTemplate() {
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/questions/import/template`
    return fetchBlobAndDownload(
      url,
      'question_import_template.xlsx',
      '模板下载失败，请稍后重试'
    )
  },
  /** A-Q15 按当前筛选导出 Excel */
  exportExcel(params: QuestionQueryParams) {
    const query = buildFilterQueryString(params)
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/questions/export${query ? `?${query}` : ''}`
    return fetchBlobAndDownload(url, 'questions_export.xlsx', '导出失败，请稍后重试')
  }
}
