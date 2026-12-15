import { http } from './http'
import { getAccessToken } from '@/utils/token'
import type { PageResult } from '@/types/api'

/** 课程来源：1 B站，2 其他 */
export type CourseSource = 1 | 2

export interface CourseSubjectOption {
  id: number
  name: string
}

export interface CourseStats {
  totalCourses: number
  totalDurationHours: number
  subjectCount: number
  subjects: CourseSubjectOption[]
}

export interface CourseListItem {
  id: number
  name: string
  bvid: string | null
  coverUrl: string | null
  durationMinutes: number
  source: CourseSource
  link: string | null
  subjectId: number | null
  subjectIds: number[]
  subjects: CourseSubjectOption[]
  sortOrder: number | null
  createdAt: string
}

export interface CourseQueryParams {
  keyword?: string
  subjectId?: number
  source?: CourseSource
  page?: number
  pageSize?: number
}

export interface SaveCoursePayload {
  name: string
  bvid?: string | null
  coverUrl?: string | null
  durationMinutes: number
  source: CourseSource
  link?: string | null
  subjectId: number | null
  subjectIds: number[]
}

export interface CourseImportRowPreview {
  row: number
  name: string
  subjectText: string
  durationMinutes: number | null
  source: CourseSource | null
  sourceLabel: string
  bvid: string | null
  coverUrl: string | null
  link: string | null
  status: 'create' | 'update' | 'warning'
  reason: string | null
}

export interface CourseImportWarning {
  row: number
  reason: string
}

export interface CourseImportPreview {
  previewToken: string
  fileName: string
  fileSize: number
  totalCount: number
  createCount: number
  updateCount: number
  warningCount: number
  referencedCourseCount: number
  referencedRouteCount: number
  rows: CourseImportRowPreview[]
  warnings: CourseImportWarning[]
}

export interface CourseImportConfirmResult {
  createCount: number
  updateCount: number
  totalCount: number
}

function buildQueryParams(params: CourseQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.keyword) query.keyword = params.keyword
  if (params.subjectId !== undefined) query.subjectId = params.subjectId
  if (params.source !== undefined) query.source = params.source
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

export const coursesApi = {
  /** A-C01 统计卡 + 学科字典 */
  stats() {
    return http.get<CourseStats>('/admin/v1/courses/stats')
  },
  /** A-C02 课程列表（分页 + 筛选） */
  list(params: CourseQueryParams = {}) {
    return http.get<PageResult<CourseListItem>>('/admin/v1/courses', buildQueryParams(params))
  },
  /** A-C03 新增课程 */
  create(payload: SaveCoursePayload) {
    return http.post<void>('/admin/v1/courses', payload)
  },
  /** A-C04 编辑课程 */
  update(id: number, payload: SaveCoursePayload) {
    return http.put<void>(`/admin/v1/courses/${id}`, payload)
  },
  /** A-C05 删除课程 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/courses/${id}`)
  },
  /** A-C06 批量导入预览（multipart 上传 Excel） */
  importPreview(file: File) {
    const form = new FormData()
    form.append('file', file)
    return http.post<CourseImportPreview>('/admin/v1/courses/import/preview', form)
  },
  /** A-C07 批量导入确认 */
  importConfirm(previewToken: string) {
    return http.post<CourseImportConfirmResult>('/admin/v1/courses/import/confirm', {
      previewToken
    })
  },
  /** A-C08 下载导入模板（携带 Authorization 头取回 blob 并触发本地下载） */
  async downloadTemplate(): Promise<void> {
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/courses/import/template`
    const response = await fetch(url, {
      method: 'GET',
      headers: { Authorization: `Bearer ${getAccessToken()}` }
    })
    if (!response.ok) {
      let message = '模板下载失败，请稍后重试'
      try {
        const body = await response.json()
        if (body?.message) message = body.message
      } catch {
        // 忽略非 JSON 响应体
      }
      throw new Error(message)
    }
    const blob = await response.blob()
    const fileName = parseDownloadFileName(
      response.headers.get('Content-Disposition'),
      'course_import_template.xlsx'
    )
    const downloadUrl = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = downloadUrl
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(downloadUrl)
  }
}
