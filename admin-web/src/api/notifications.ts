import { http } from './http'

export interface TodoItem {
  type: string
  title: string
  description: string
  count: number
  path: string
}

export interface TodoOverview {
  total: number
  items: TodoItem[]
}

export const notificationsApi = {
  /** 管理后台顶栏业务待办汇总（按当前管理员权限过滤） */
  todos() {
    return http.get<TodoOverview>('/admin/v1/notifications/todos')
  }
}
