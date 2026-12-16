import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { getAccessToken } from '@/utils/token'
import { loadPortalData } from '@/store/portalData'

declare module 'vue-router' {
  interface RouteMeta {
    title: string
    requiresAuth?: boolean
    guestOnly?: boolean
  }
}

// 视图按文件自动收集：页面文件尚未创建时回退到占位页，避免开发服务器因缺失模块白屏
const viewModules = import.meta.glob('../views/**/*.vue')
const placeholderView = () => import('@/views/PlaceholderView.vue')

function view(path: string) {
  const key = `../views/${path}`
  return viewModules[key] ?? placeholderView
}

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: view('home/HomeView.vue'),
    meta: { title: '首页' }
  },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    children: [
      {
        path: 'questions',
        name: 'questions',
        component: view('questions/QuestionsView.vue'),
        meta: { title: '题库中心' }
      },
      {
        path: 'wrong-book',
        name: 'wrong-book',
        component: view('wrong-book/WrongBookView.vue'),
        meta: { title: '错题本', requiresAuth: true }
      },
      {
        path: 'routes',
        name: 'routes',
        component: view('routes/RoutesView.vue'),
        meta: { title: '学习路线', requiresAuth: true }
      },
      {
        path: 'interview/config',
        name: 'interview-config',
        component: view('interview/AiConfigView.vue'),
        meta: { title: 'AI 面试配置', requiresAuth: true }
      },
      {
        path: 'interview/report/:recordId?',
        name: 'interview-report',
        component: view('interview/InterviewReportView.vue'),
        meta: { title: '面试报告', requiresAuth: true }
      },
      {
        path: 'interview/history',
        name: 'interview-history',
        component: view('interview/InterviewHistoryView.vue'),
        meta: { title: '面试历史', requiresAuth: true }
      },
      {
        path: 'profile',
        name: 'profile',
        component: view('profile/ProfileView.vue'),
        meta: { title: '个人中心', requiresAuth: true }
      }
    ]
  },
  {
    path: '/practice',
    name: 'practice',
    component: view('practice/PracticeView.vue'),
    meta: { title: '刷题练习', requiresAuth: true }
  },
  {
    path: '/interview/session',
    name: 'interview-session',
    component: view('interview/AiInterviewView.vue'),
    meta: { title: 'AI 模拟面试', requiresAuth: true }
  },
  {
    path: '/login',
    name: 'login',
    component: view('auth/LoginView.vue'),
    meta: { title: '登录', guestOnly: true }
  },
  {
    path: '/register',
    name: 'register',
    component: view('auth/RegisterView.vue'),
    meta: { title: '注册', guestOnly: true }
  },
  {
    path: '/forgot-password',
    name: 'forgot-password',
    component: view('auth/ForgotPasswordView.vue'),
    meta: { title: '找回密码' }
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: view('NotFoundView.vue'),
    meta: { title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

// 路由守卫只负责前端导航控制，身份认证与接口权限由后端校验
router.beforeEach(async (to) => {
  const appTitle = import.meta.env.VITE_APP_TITLE || '云枢智学'
  document.title = to.meta.title && to.path !== '/' ? `${to.meta.title} - ${appTitle}` : appTitle

  const loggedIn = Boolean(getAccessToken())
  if (to.meta.requiresAuth && !loggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guestOnly && loggedIn) {
    return { name: 'home' }
  }
  if (loggedIn) {
    const { useUserStore } = await import('@/store/user')
    const userStore = useUserStore()
    if (!userStore.profile) {
      try {
        await userStore.loadProfile()
      } catch {
        userStore.clearSession()
        if (to.meta.requiresAuth) {
          return { name: 'login', query: { redirect: to.fullPath } }
        }
      }
    }
  }
  try {
    await loadPortalData()
  } catch {
    // 数据加载失败时页面按空态展示
  }
  return true
})

export default router
