import { http } from './http'

export interface SystemSetting {
  siteName: string
  siteDescription: string | null
  logoUrl: string | null
  defaultAvatar: string | null
}

export interface UpdateSystemSettingPayload {
  siteName: string
  siteDescription?: string | null
  logoUrl?: string | null
  defaultAvatar?: string | null
}

export const settingsApi = {
  /** A-T01 获取系统基本信息设置（登录即可） */
  get() {
    return http.get<SystemSetting>('/admin/v1/settings')
  },
  /** A-T02 保存系统基本信息设置 */
  update(payload: UpdateSystemSettingPayload) {
    return http.put<SystemSetting>('/admin/v1/settings', payload)
  },
  /** A-T03 恢复默认设置：siteName='云枢智学'，其余置空 */
  reset() {
    return http.post<SystemSetting>('/admin/v1/settings/reset')
  }
}
