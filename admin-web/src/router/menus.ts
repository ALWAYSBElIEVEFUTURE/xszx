export interface MenuItem {
  path: string
  title: string
  /** 菜单可见所需权限码；未配置表示登录即可见（如角色管理仅超管可访问） */
  permission?: string
  children?: MenuItem[]
}

/** 管理端菜单骨架，权限码与数据库 permission.code 对应 */
export const adminMenus: MenuItem[] = [
  { path: '/dashboard', title: '数据看板', permission: 'dashboard:view' },
  {
    path: '/content',
    title: '内容管理',
    children: [
      { path: '/subjects', title: '学科管理', permission: 'subject:view' },
      { path: '/courses', title: 'B站课程库', permission: 'course:view' },
      { path: '/questions', title: '题库管理', permission: 'question:view' },
      { path: '/interview-bank', title: '面试题库管理', permission: 'interviewbank:view' },
      { path: '/routes', title: '学习路线', permission: 'route:view' }
    ]
  },
  { path: '/students', title: '学员管理', permission: 'student:view' },
  {
    path: '/system',
    title: '系统管理',
    children: [
      { path: '/users', title: '用户管理', permission: 'user:view' },
      { path: '/roles', title: '角色管理' },
      { path: '/logs', title: '操作日志', permission: 'system:log_view' },
      { path: '/settings', title: '系统设置', permission: 'system:setting' }
    ]
  }
]
