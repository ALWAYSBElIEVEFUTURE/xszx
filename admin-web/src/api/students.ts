import { http } from './http'
import { getAccessToken } from '@/utils/token'
import type { PageResult } from '@/types/api'

/** 学员状态：1 已启用，0 已禁用 */
export type StudentStatus = 0 | 1

export interface StudentListItem {
  id: number
  nickname: string
  avatar: string | null
  mobile: string
  createdAt: string
  lastLoginAt: string | null
  status: StudentStatus
  studyDays: number
  practiceCount: number
  interviewCount: number
}

export interface StudentQueryParams {
  keyword?: string
  status?: StudentStatus
  page?: number
  pageSize?: number
}

export interface StudentDetail {
  id: number
  nickname: string
  avatar: string | null
  mobile: string
  email: string | null
  gender: number
  createdAt: string
  lastLoginAt: string | null
  status: StudentStatus
  studyDays: number
  courseCount: number
  practiceCount: number
  accuracyRate: number
  interviewCount: number
}

export interface StudentInterviewItem {
  id: number
  completedAt: string
  subjectName: string | null
  difficulty: number
  questionCount: number
  overallScore: number | null
}

function buildQueryParams(params: StudentQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.keyword) query.keyword = params.keyword
  if (params.status !== undefined) query.status = params.status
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

export const studentsApi = {
  /** A-U01 学员列表（分页 + 昵称/手机号 + 状态筛选） */
  list(params: StudentQueryParams = {}) {
    return http.get<PageResult<StudentListItem>>('/admin/v1/students', buildQueryParams(params))
  },
  /** A-U02 启用 / 禁用单个学员 */
  updateStatus(id: number, status: StudentStatus) {
    return http.put<void>(`/admin/v1/students/${id}/status`, { status })
  },
  /** A-U03 批量启用 / 禁用 */
  batchStatus(ids: number[], status: StudentStatus) {
    return http.put<void>('/admin/v1/students/batch-status', { ids, status })
  },
  /** A-U04 删除学员（逻辑删除） */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/students/${id}`)
  },
  /** A-U05 批量删除学员 */
  batchRemove(ids: number[]) {
    return http.delete<void>('/admin/v1/students/batch', { data: { ids } })
  },
  /** A-U06 学员详情 + 学习统计 */
  detail(id: number) {
    return http.get<StudentDetail>(`/admin/v1/students/${id}/detail`)
  },
  /** A-U07 学员 AI 面试记录（分页，默认 5 条/页） */
  interviews(id: number, page = 1, pageSize = 5) {
    return http.get<PageResult<StudentInterviewItem>>(`/admin/v1/students/${id}/interviews`, {
      page,
      pageSize
    })
  },
  /** A-U08 按当前筛选导出学员列表 Excel（携带 Authorization 头取回 blob 并触发本地下载） */
  async exportExcel(params: StudentQueryParams): Promise<void> {
    const query = buildQueryParams({
      keyword: params.keyword,
      status: params.status
    })
    const search = new URLSearchParams()
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== null && value !== '') {
        search.set(key, String(value))
      }
    }
    const queryString = search.toString()
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/students/export${queryString ? `?${queryString}` : ''}`
    const response = await fetch(url, {
      method: 'GET',
      headers: { Authorization: `Bearer ${getAccessToken()}` }
    })
    if (!response.ok) {
      let message = '导出失败，请稍后重试'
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
      '学员列表.xlsx'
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
