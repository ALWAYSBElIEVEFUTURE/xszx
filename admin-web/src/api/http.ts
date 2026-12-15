import axios, { AxiosError, type AxiosRequestConfig, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResponse, FieldErrorItem, FileErrorItem } from '@/types/api'
import { clearTokens, getAccessToken, getRefreshToken, saveTokens } from '@/utils/token'

export class ApiError extends Error {
  code: number
  status?: number
  fieldErrors?: FieldErrorItem[] | null
  fileErrors?: FileErrorItem[] | null

  constructor(
    code: number,
    message: string,
    status?: number,
    fieldErrors?: FieldErrorItem[] | null,
    fileErrors?: FileErrorItem[] | null
  ) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
    this.fieldErrors = fieldErrors
    this.fileErrors = fileErrors
  }
}

interface RetryableConfig extends InternalAxiosRequestConfig {
  _retry?: boolean
}

const instance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  timeout: 15000
})

// 独立的刷新请求实例，避免与拦截器互相递归
const rawInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  timeout: 15000
})

instance.interceptors.request.use((config) => {
  const token = getAccessToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

let refreshPromise: Promise<boolean> | null = null

/** 使用 refreshToken 轮换双令牌，并发请求共用同一刷新过程 */
function tryRefreshTokens(): Promise<boolean> {
  if (refreshPromise) return refreshPromise
  const refreshToken = getRefreshToken()
  if (!refreshToken) return Promise.resolve(false)
  refreshPromise = rawInstance
    .post<ApiResponse<{ accessToken: string; refreshToken: string }>>(
      '/admin/v1/auth/refresh',
      undefined,
      { headers: { 'X-Refresh-Token': refreshToken } }
    )
    .then((res) => {
      if (res.data?.code === 0 && res.data.data) {
        saveTokens(res.data.data.accessToken, res.data.data.refreshToken)
        return true
      }
      return false
    })
    .catch(() => false)
    .finally(() => {
      refreshPromise = null
    })
  return refreshPromise
}

instance.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse<unknown>
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) {
        return body.data as never
      }
      const err = new ApiError(body.code, body.message || '请求失败', response.status, body.fieldErrors, body.fileErrors)
      ElMessage.error(err.message)
      throw err
    }
    return response.data
  },
  async (error: AxiosError<ApiResponse<unknown>>) => {
    const status = error.response?.status
    const body = error.response?.data
    const config = error.config as RetryableConfig | undefined
    const requestUrl = config?.url || ''
    const isAuthEndpoint = requestUrl.includes('/auth/login') || requestUrl.includes('/auth/refresh')

    // accessToken 过期时尝试用 refreshToken 续期并重放原请求
    if (status === 401 && config && !config._retry && !isAuthEndpoint) {
      config._retry = true
      const refreshed = await tryRefreshTokens()
      if (refreshed) {
        const newToken = getAccessToken()
        if (newToken) {
          config.headers = config.headers || {}
          config.headers.Authorization = `Bearer ${newToken}`
          return instance.request(config)
        }
      }
    }

    const message =
      body?.message ||
      (error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络异常，请稍后重试')

    if (status === 401) {
      clearTokens()
      const currentPath = window.location.pathname
      if (!currentPath.includes('/login')) {
        const base = import.meta.env.BASE_URL || '/admin/'
        const redirect = encodeURIComponent(currentPath + window.location.search)
        window.location.href = `${base}login?redirect=${redirect}`
      }
    } else {
      ElMessage.error(message)
    }
    return Promise.reject(
      new ApiError(body?.code ?? -1, message, status, body?.fieldErrors, body?.fileErrors)
    )
  }
)

function request<T>(config: AxiosRequestConfig): Promise<T> {
  return instance.request(config) as unknown as Promise<T>
}

export const http = {
  get<T>(url: string, params?: Record<string, unknown>, config?: AxiosRequestConfig): Promise<T> {
    return request<T>({ ...config, method: 'GET', url, params })
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return request<T>({ ...config, method: 'POST', url, data })
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return request<T>({ ...config, method: 'PUT', url, data })
  },
  patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return request<T>({ ...config, method: 'PATCH', url, data })
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return request<T>({ ...config, method: 'DELETE', url })
  }
}
