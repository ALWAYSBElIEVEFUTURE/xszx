import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { authApi } from '@/api/auth'
import { useUserStore } from '@/store/user'
import { usePermissionStore } from '@/store/permission'

declare module 'vue-router' {
  interface RouteMeta {
    title: string
    requiresAuth?: boolean
    guestOnly?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { title: '后台登录', guestOnly: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: '/dashboard',
    meta: { title: '管理后台', requiresAuth: true },
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/DashboardView.vue'),
        meta: { title: '数据看板' }
      },
      {
        path: 'subjects',
        name: 'subjects',
        component: () => import('@/views/content/SubjectsView.vue'),
        meta: { title: '学科管理' }
      },
      {
        path: 'courses',
        name: 'courses',
        component: () => import('@/views/content/CoursesView.vue'),
        meta: { title: 'B站课程库' }
      },
      {
        path: 'questions',
        name: 'questions',
        component: () => import('@/views/content/QuestionsView.vue'),
        meta: { title: '题库管理' }
      },
      {
        path: 'interview-bank',
        name: 'interview-bank',
        component: () => import('@/views/content/InterviewBankView.vue'),
        meta: { title: '面试题库管理' }
      },
      {
        path: 'routes',
        name: 'routes',
        component: () => import('@/views/content/RoutesView.vue'),
        meta: { title: '学习路线' }
      },
      {
        path: 'students',
        name: 'students',
        component: () => import('@/views/student/StudentsView.vue'),
        meta: { title: '学员管理' }
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/views/system/UsersView.vue'),
        meta: { title: '用户管理' }
      },
      {
        path: 'roles',
        name: 'roles',
        component: () => import('@/views/system/RolesView.vue'),
        meta: { title: '角色管理' }
      },
      {
        path: 'logs',
        name: 'logs',
        component: () => import('@/views/system/LogsView.vue'),
        meta: { title: '操作日志' }
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/views/system/SettingsView.vue'),
        meta: { title: '系统设置' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

// 路由守卫只负责前端导航控制，真正的身份认证与接口权限校验由后端执行
router.beforeEach(async (to) => {
  const appTitle = import.meta.env.VITE_APP_TITLE || '云枢智学管理后台'
  document.title = to.meta.title ? `${to.meta.title} - ${appTitle}` : appTitle

  const userStore = useUserStore()
  const permissionStore = usePermissionStore()
  const loggedIn = Boolean(userStore.accessToken)

  if (to.meta.requiresAuth) {
    if (!loggedIn) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    // 页面刷新后按令牌回填管理员信息与权限码
    if (!userStore.profile) {
      try {
        const profile = await authApi.profile()
        userStore.setProfile(profile)
        permissionStore.setPermissions(profile.permissions)
      } catch {
        userStore.clearSession()
        permissionStore.clearPermissions()
        return { name: 'login', query: { redirect: to.fullPath } }
      }
    }
  }

  if (to.meta.guestOnly && loggedIn) {
    return { name: 'dashboard' }
  }
  return true
})

export default router
