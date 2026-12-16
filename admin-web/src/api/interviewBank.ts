import { http } from './http'
import { getAccessToken } from '@/utils/token'
import type { PageResult } from '@/types/api'

/** 难度：1 简单 / 2 中等 / 3 困难 */
export type InterviewDifficulty = 1 | 2 | 3
/** 来源：1 知识库文档解析（历史值）/ 2 手工录入 / 3 手动导入（Excel） */
export type InterviewSourceType = 1 | 2 | 3

export interface InterviewQuestionListItem {
  id: number
  subjectId: number
  subjectName: string | null
  content: string
  topic: string | null
  difficulty: InterviewDifficulty
  tags: string | null
  sourceType: InterviewSourceType
  sourceDocName: string | null
  sourceSeq: number | null
  status: number
  createdAt: string
}

export interface InterviewQuestionDetail {
  id: number
  subjectId: number
  subjectName: string | null
  content: string
  referenceAnswer: string | null
  topic: string | null
  difficulty: InterviewDifficulty
  tags: string | null
  sourceType: InterviewSourceType
  sourceDocName: string | null
  sourceSeq: number | null
  status: number
  createdAt: string
  updatedAt: string
}

export interface InterviewQuestionQueryParams {
  keyword?: string
  subjectId?: number
  topic?: string
  difficulty?: InterviewDifficulty
  unclassified?: boolean
  page?: number
  pageSize?: number
}

export interface SaveInterviewQuestionPayload {
  subjectId: number
  content: string
  referenceAnswer?: string | null
  topic?: string | null
  difficulty: InterviewDifficulty
  tags?: string | null
}

export interface InterviewImportSubjectSummary {
  subjectId: number
  subjectName: string
  count: number
}

export interface InterviewImportWarning {
  row: number
  reason: string
}

export interface InterviewImportPreviewRow {
  row: number
  subjectName: string
  content: string
  topic: string | null
  difficulty: InterviewDifficulty
  tags: string | null
}

export interface InterviewImportPreview {
  previewToken: string
  fileName: string
  fileSize: number
  totalCount: number
  subjectSummary: InterviewImportSubjectSummary[]
  warningCount: number
  warnings: InterviewImportWarning[]
  rows: InterviewImportPreviewRow[]
}

export interface InterviewImportConfirmResult {
  totalCount: number
}

function buildQueryParams(params: InterviewQuestionQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.keyword) query.keyword = params.keyword
  if (params.subjectId !== undefined) query.subjectId = params.subjectId
  if (params.topic) query.topic = params.topic
  if (params.difficulty !== undefined) query.difficulty = params.difficulty
  if (params.unclassified) query.unclassified = true
  if (params.page !== undefined) query.page = params.page
  if (params.pageSize !== undefined) query.pageSize = params.pageSize
  return query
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

export const interviewBankApi = {
  /** A-I01 面试题列表 */
  list(params: InterviewQuestionQueryParams = {}) {
    return http.get<PageResult<InterviewQuestionListItem>>(
      '/admin/v1/interview-questions',
      buildQueryParams(params)
    )
  },
  /** A-I02 面试题详情 */
  detail(id: number) {
    return http.get<InterviewQuestionDetail>(`/admin/v1/interview-questions/${id}`)
  },
  /** A-I03 手工录入题目 */
  create(payload: SaveInterviewQuestionPayload) {
    return http.post<void>('/admin/v1/interview-questions', payload)
  },
  /** A-I04 编辑题目（全字段覆盖） */
  update(id: number, payload: SaveInterviewQuestionPayload) {
    return http.put<void>(`/admin/v1/interview-questions/${id}`, payload)
  },
  /** A-I05 删除题目 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/interview-questions/${id}`)
  },
  /** A-I07 导入预览 */
  importPreview(file: File) {
    const form = new FormData()
    form.append('file', file)
    return http.post<InterviewImportPreview>('/admin/v1/interview-questions/import/preview', form)
  },
  /** A-I08 确认导入 */
  importConfirm(previewToken: string) {
    return http.post<InterviewImportConfirmResult>('/admin/v1/interview-questions/import/confirm', {
      previewToken
    })
  },
  /** A-I15 下载导入模板 */
  downloadTemplate() {
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/interview-questions/import/template`
    return fetchBlobAndDownload(url, 'interview_question_import_template.xlsx', '模板下载失败，请稍后重试')
  }
}
