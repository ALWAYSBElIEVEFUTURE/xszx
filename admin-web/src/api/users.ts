import { http } from './http'
import type { PageResult } from '@/types/api'

/** 后台用户状态：1 已启用，0 已禁用 */
export type UserStatus = 0 | 1

export interface UserListItem {
  id: number
  username: string
  mobile: string | null
  email: string | null
  avatarUrl: string | null
  roleId: number
  roleName: string | null
  roleCode: string | null
  status: UserStatus
  isBuiltin: number
  lastLoginAt: string | null
  createdAt: string
}

export interface UserQueryParams {
  keyword?: string
  roleId?: number
  status?: UserStatus
  page?: number
  pageSize?: number
}

export interface RoleOption {
  id: number
  name: string
  code: string
}

export interface CreateUserPayload {
  username: string
  mobile: string
  email?: string | null
  roleId: number
  password: string
  status: UserStatus
}

export interface UpdateUserPayload {
  username: string
  mobile: string
  email?: string | null
  roleId: number
  newPassword?: string
  status: UserStatus
}

export interface UserRecentOperation {
  id: number
  action: string
  targetType: string | null
  targetName: string | null
  createdAt: string
}

export interface UserDetail {
  id: number
  username: string
  mobile: string | null
  email: string | null
  avatarUrl: string | null
  roleId: number
  roleName: string | null
  roleCode: string | null
  status: UserStatus
  isBuiltin: number
  lastLoginAt: string | null
  createdAt: string
  recentOperations: UserRecentOperation[]
}

export interface ResetPasswordResult {
  defaultPassword: string
}

function buildListParams(params: UserQueryParams): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  if (params.keyword) query.keyword = params.keyword
  if (params.roleId !== undefined) query.roleId = params.roleId
  if (params.status !== undefined) query.status = params.status
  if (params.page !== undefined) query.page = params.page
  if (params.pageSize !== undefined) query.pageSize = params.pageSize
  return query
}

export const usersApi = {
  /** A-M01 用户列表（服务端分页 + 关键词/角色/状态筛选） */
  list(params: UserQueryParams = {}) {
    return http.get<PageResult<UserListItem>>('/admin/v1/users', buildListParams(params))
  },
  /** A-M09 角色下拉选项（后端已排除超级管理员） */
  roleOptions() {
    return http.get<RoleOption[]>('/admin/v1/users/role-options')
  },
  /** A-M02 新增用户 */
  create(payload: CreateUserPayload) {
    return http.post<void>('/admin/v1/users', payload)
  },
  /** A-M03 编辑用户 */
  update(id: number, payload: UpdateUserPayload) {
    return http.put<void>(`/admin/v1/users/${id}`, payload)
  },
  /** A-M04 批量启用/禁用 */
  batchStatus(ids: number[], status: UserStatus) {
    return http.put<void>('/admin/v1/users/batch-status', { ids, status })
  },
  /** A-M05 删除用户 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/users/${id}`)
  },
  /** A-M06 批量删除用户 */
  batchRemove(ids: number[]) {
    return http.delete<void>('/admin/v1/users/batch', { data: { ids } })
  },
  /** A-M07 重置为默认密码（明文仅返回一次） */
  resetPassword(id: number) {
    return http.post<ResetPasswordResult>(`/admin/v1/users/${id}/reset-password`)
  },
  /** A-M08 用户详情 + 最近操作 */
  detail(id: number) {
    return http.get<UserDetail>(`/admin/v1/users/${id}/detail`)
  }
}
