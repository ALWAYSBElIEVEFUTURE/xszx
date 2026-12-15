import { http } from './http'
import { getRefreshToken } from '@/utils/token'

export interface AdminLoginPayload {
  account: string
  password: string
}

export interface TokenPair {
  accessToken: string
  refreshToken: string
}

export interface AdminProfile {
  id: number
  account: string
  roleId: number
  roleName: string
  roleCode: string
  avatar?: string | null
  permissions: string[]
}

export const authApi = {
  /** A-A01 后台登录（account 为用户名或手机号） */
  login(payload: AdminLoginPayload) {
    return http.post<TokenPair>('/admin/v1/auth/login', payload)
  },
  /** A-A02 刷新令牌（X-Refresh-Token 请求头） */
  refresh() {
    return http.post<TokenPair>('/admin/v1/auth/refresh', undefined, {
      headers: { 'X-Refresh-Token': getRefreshToken() }
    })
  },
  /** A-A03 登出（幂等） */
  logout() {
    return http.post<void>('/admin/v1/auth/logout', undefined, {
      headers: { 'X-Refresh-Token': getRefreshToken() }
    })
  },
  /** A-A04 当前管理员信息与权限码 */
  profile() {
    return http.get<AdminProfile>('/admin/v1/auth/profile')
  },
  /** A-F01 管理端图片上传（JPG/PNG，≤10MB），返回站内直链 */
  uploadImage(file: File) {
    const form = new FormData()
    form.append('file', file)
    return http.post<{ url: string }>('/admin/v1/files/image', form)
  },
  /** 更新当前管理员头像（null 表示恢复默认头像） */
  updateAvatar(avatar: string | null) {
    return http.put<AdminProfile>('/admin/v1/auth/avatar', { avatar })
  }
}
