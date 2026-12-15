import { http } from './http'
import { getAccessToken } from '@/utils/token'
import type { PageResult } from '@/types/api'

export interface OperationLogItem {
  id: number
  userId: number
  username: string
  action: string
  targetType: string
  targetName: string
  ip: string
  createdAt: string
}

export interface LogQueryParams {
  keyword?: string
  operationType?: string
  startDate?: string
  endDate?: string
  page?: number
  pageSize?: number
}

function buildQueryParams(params: LogQueryParams): URLSearchParams {
  const search = new URLSearchParams()
  if (params.keyword) search.set('keyword', params.keyword)
  if (params.operationType) search.set('operationType', params.operationType)
  if (params.startDate) search.set('startDate', params.startDate)
  if (params.endDate) search.set('endDate', params.endDate)
  return search
}

function parseDownloadFileName(disposition: string | null): string {
  if (!disposition) return '操作日志.csv'
  // 优先解析 RFC 5987 的 filename*（UTF-8 编码的中文文件名）
  const starMatch = disposition.match(/filename\*\s*=\s*UTF-8''([^;]+)/i)
  if (starMatch?.[1]) {
    try {
      return decodeURIComponent(starMatch[1].trim().replace(/^"|"$/g, ''))
    } catch {
      // 解析失败时继续尝试普通 filename
    }
  }
  const match = disposition.match(/filename\s*=\s*"?([^";]+)"?/i)
  return match?.[1]?.trim() || '操作日志.csv'
}

export const logsApi = {
  /** A-G01 日志列表（分页 + 筛选） */
  list(params: LogQueryParams) {
    return http.get<PageResult<OperationLogItem>>('/admin/v1/logs', { ...params })
  },
  /** A-G02 日志详情 */
  detail(id: number) {
    return http.get<OperationLogItem>(`/admin/v1/logs/${id}`)
  },
  /** A-G04 清空日志（物理删除并留痕） */
  clear() {
    return http.delete<void>('/admin/v1/logs')
  },
  /** A-G03 导出 CSV（带 Authorization 头取回 blob 并触发本地下载） */
  async exportCsv(params: LogQueryParams): Promise<void> {
    const query = buildQueryParams(params).toString()
    const url = `${import.meta.env.VITE_API_BASE_URL}/admin/v1/logs/export${query ? `?${query}` : ''}`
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
    const fileName = parseDownloadFileName(response.headers.get('Content-Disposition'))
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
