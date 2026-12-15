import { http } from './http'

/** 角色卡片列表项（A-L01） */
export interface RoleListItem {
  id: number
  name: string
  code: string
  description: string | null
  userCount: number
  isSuperAdmin: boolean
  /** 叶子权限码列表；超级管理员返回全部叶子权限码 */
  permissions: string[]
}

export interface CreateRolePayload {
  name: string
  code: string
  description?: string
}

/** 权限树叶子权限项（A-L04） */
export interface PermissionTreeItem {
  id: number
  name: string
  code: string
  checked: boolean
}

/** 权限树分组节点（A-L04），组节点不下发 checked */
export interface PermissionTreeGroup {
  id: number
  name: string
  code: string
  permissions: PermissionTreeItem[]
}

export const rolesApi = {
  /** A-L01 角色卡片列表 */
  list() {
    return http.get<RoleListItem[]>('/admin/v1/roles')
  },
  /** A-L02 新增角色 */
  create(payload: CreateRolePayload) {
    return http.post<void>('/admin/v1/roles', payload)
  },
  /** A-L03 删除角色 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/roles/${id}`)
  },
  /** A-L04 权限树（roleId 缺省时全部未勾选） */
  permissionTree(roleId?: number) {
    return http.get<PermissionTreeGroup[]>(
      '/admin/v1/permissions/tree',
      roleId === undefined ? undefined : { roleId }
    )
  },
  /** A-L05 保存角色权限（全量覆盖，仅提交叶子权限 id） */
  savePermissions(id: number, permissionIds: number[]) {
    return http.put<void>(`/admin/v1/roles/${id}/permissions`, { permissionIds })
  }
}
