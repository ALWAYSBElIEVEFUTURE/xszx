<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/store/user'
import { usePermissionStore } from '@/store/permission'
import { authApi } from '@/api/auth'
import { notificationsApi, type TodoItem } from '@/api/notifications'
import AvatarDialog from '@/components/AvatarDialog.vue'
import { useSettingsStore } from '@/store/settings'

interface NavItem {
  path: string
  title: string
  icon: string
  /** 访问该菜单所需的权限码（与 permission.code 对应） */
  permission?: string
  /** 仅超级管理员可见（角色管理） */
  superAdminOnly?: boolean
}

interface NavGroup {
  title: string
  items: NavItem[]
}

const navGroups: NavGroup[] = [
  {
    title: '概览',
    items: [{ path: '/dashboard', title: '数据看板', icon: '📊', permission: 'dashboard:view' }]
  },
  {
    title: '内容管理',
    items: [
      { path: '/subjects', title: '学科管理', icon: '🎓', permission: 'subject:view' },
      { path: '/courses', title: 'B站课程库', icon: '🎬', permission: 'course:view' },
      { path: '/questions', title: '题库管理', icon: '📚', permission: 'question:view' },
      { path: '/interview-bank', title: '面试题库管理', icon: '🗂️', permission: 'interviewbank:view' },
      { path: '/routes', title: '学习路线', icon: '🗺️', permission: 'route:view' }
    ]
  },
  {
    title: '学员管理',
    items: [{ path: '/students', title: '学员管理', icon: '🎓', permission: 'student:view' }]
  },
  {
    title: '系统管理',
    items: [
      { path: '/users', title: '用户管理', icon: '👥', permission: 'user:view' },
      { path: '/roles', title: '角色管理', icon: '🔐', superAdminOnly: true },
      { path: '/logs', title: '操作日志', icon: '📝', permission: 'system:log_view' },
      { path: '/settings', title: '系统设置', icon: '⚙️', permission: 'system:setting' }
    ]
  }
]

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const permissionStore = usePermissionStore()
const settingsStore = useSettingsStore()

const collapsed = ref(false)
const dropdownOpen = ref(false)
const portalUrl = import.meta.env.VITE_PORTAL_BASE_URL || '/'

// 分组折叠状态：默认全部展开
const expandedGroups = ref<Record<string, boolean>>(
  Object.fromEntries(navGroups.map((group) => [group.title, true]))
)

const currentTitle = computed(() => route.meta.title || '')

// 按当前管理员的角色与权限码过滤菜单（超管拥有全部权限；角色管理仅超管可见）
const visibleNavGroups = computed<NavGroup[]>(() => {
  const profile = userStore.profile
  return navGroups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => {
        if (!profile) return false
        if (item.superAdminOnly) return profile.roleCode === 'super_admin'
        if (item.permission) {
          return profile.roleCode === 'super_admin' || permissionStore.hasPermission(item.permission)
        }
        return true
      })
    }))
    .filter((group) => group.items.length > 0)
})

function isGroupExpanded(title: string): boolean {
  // 侧边栏整体收起为图标模式时，分组内容始终显示
  return collapsed.value || expandedGroups.value[title] !== false
}

function toggleGroup(title: string) {
  if (collapsed.value) return
  expandedGroups.value = {
    ...expandedGroups.value,
    [title]: expandedGroups.value[title] === false
  }
}

function toggleSidebar() {
  collapsed.value = !collapsed.value
}

function toggleDropdown(event: MouseEvent) {
  event.stopPropagation()
  dropdownOpen.value = !dropdownOpen.value
  notificationOpen.value = false
}

// ============================
// 顶栏业务待办提醒（通知铃铛）
// ============================
const avatarDialogOpen = ref(false)
const avatarUrl = computed(() => userStore.profile?.avatar || settingsStore.defaultAvatar || '')
const avatarInitial = computed(() => ((userStore.profile?.account || 'A').charAt(0) || 'A').toUpperCase())

function openAvatarDialog() {
  dropdownOpen.value = false
  notificationOpen.value = false
  avatarDialogOpen.value = true
}

const notificationOpen = ref(false)
const todoTotal = ref(0)
const todoItems = ref<TodoItem[]>([])

async function loadTodos() {
  try {
    const result = await notificationsApi.todos()
    todoTotal.value = result.total || 0
    todoItems.value = result.items || []
  } catch {
    // 待办加载失败时保持为空，不打断后台主流程
  }
}

function toggleNotifications(event: MouseEvent) {
  event.stopPropagation()
  notificationOpen.value = !notificationOpen.value
  dropdownOpen.value = false
  if (notificationOpen.value) {
    loadTodos()
  }
}

function openTodo(item: TodoItem) {
  notificationOpen.value = false
  router.push(item.path)
}

function closeDropdown(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  if (!target?.closest('.admin-user-wrap')) {
    dropdownOpen.value = false
  }
  if (!target?.closest('.notification-wrap')) {
    notificationOpen.value = false
  }
}

async function handleLogout() {
  dropdownOpen.value = false
  try {
    await ElMessageBox.confirm('确定要退出管理后台吗？', '确认操作', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning',
      confirmButtonClass: 'logout-confirm-btn'
    })
  } catch {
    return
  }
  try {
    await authApi.logout()
  } catch {
    // 登出接口幂等，失败也继续清理本地登录态
  }
  userStore.clearSession()
  permissionStore.clearPermissions()
  settingsStore.reset()
  ElMessage.success('已退出登录')
  router.push({ name: 'login' })
}

let todoTimer: ReturnType<typeof setInterval> | null = null

watch(
  () => route.path,
  () => {
    loadTodos()
  }
)

onMounted(() => {
  document.addEventListener('click', closeDropdown)
  loadTodos()
  settingsStore.load()
  todoTimer = setInterval(loadTodos, 60_000)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', closeDropdown)
  if (todoTimer) clearInterval(todoTimer)
})
</script>

<template>
  <div class="admin-container">
    <!-- 侧边栏 -->
    <aside class="admin-sidebar" :class="{ collapsed }">
      <div class="sidebar-header">
        <div class="logo">
          <img
            v-if="settingsStore.logoUrl"
            :src="settingsStore.logoUrl"
            class="logo-image"
            alt="平台 Logo"
          />
          <span v-else class="logo-icon brand-mark" aria-hidden="true"></span>
          <span class="logo-text">{{ settingsStore.siteName }}后台</span>
        </div>
      </div>

      <nav class="sidebar-nav">
        <div v-for="group in visibleNavGroups" :key="group.title" class="nav-group">
          <div
            class="nav-group-title"
            :class="{ expanded: expandedGroups[group.title] !== false }"
            role="button"
            tabindex="0"
            :aria-expanded="expandedGroups[group.title] !== false"
            @click="toggleGroup(group.title)"
            @keydown.enter.prevent="toggleGroup(group.title)"
            @keydown.space.prevent="toggleGroup(group.title)"
          >
            <span>{{ group.title }}</span>
            <span class="group-arrow">▾</span>
          </div>
          <el-collapse-transition>
            <div v-show="isGroupExpanded(group.title)" class="nav-group-items">
              <router-link
                v-for="item in group.items"
                :key="item.path"
                :to="item.path"
                class="nav-item"
                :class="{ active: route.path === item.path }"
                :title="item.title"
              >
                <span class="icon">{{ item.icon }}</span>
                <span>{{ item.title }}</span>
              </router-link>
            </div>
          </el-collapse-transition>
        </div>
      </nav>
    </aside>

    <!-- 主内容 -->
    <main class="admin-main" :class="{ collapsed }">
      <!-- 顶栏 -->
      <header class="admin-header">
        <div class="header-left">
          <button class="menu-toggle" type="button" @click="toggleSidebar">☰</button>
          <h1 class="page-title">{{ currentTitle }}</h1>
        </div>
        <div class="header-right">
          <div class="notification-wrap">
            <button
              type="button"
              class="notification-btn"
              :class="{ active: notificationOpen }"
              title="待办提醒"
              @click="toggleNotifications"
            >
              <span class="notification-icon">🔔</span>
              <span v-if="todoTotal > 0" class="notification-badge">
                {{ todoTotal > 99 ? '99+' : todoTotal }}
              </span>
            </button>
            <div class="notification-dropdown" :class="{ show: notificationOpen }">
              <div class="notification-header">
                <span>待办提醒</span>
                <span v-if="todoTotal > 0" class="notification-total">{{ todoTotal }} 项待处理</span>
              </div>
              <div v-if="todoItems.length === 0" class="notification-empty">暂无待办事项</div>
              <button
                v-for="item in todoItems"
                :key="item.type"
                type="button"
                class="notification-item"
                @click="openTodo(item)"
              >
                <div class="notification-item-main">
                  <div class="notification-item-title">📝 {{ item.title }}</div>
                  <div class="notification-item-desc">{{ item.description }}</div>
                </div>
                <span class="notification-item-count">{{ item.count }}</span>
              </button>
            </div>
          </div>
          <div class="admin-user-wrap" :class="{ open: dropdownOpen }">
            <div class="admin-user" @click="toggleDropdown">
              <div
                class="user-avatar"
                :class="{ 'has-image': Boolean(avatarUrl) }"
                title="点击更换头像"
                @click.stop="openAvatarDialog"
              >
                <img v-if="avatarUrl" :src="avatarUrl" alt="管理员头像" />
                <span v-else>{{ avatarInitial }}</span>
              </div>
              <span>管理员</span>
              <span class="dropdown-arrow">▾</span>
            </div>
            <div class="admin-dropdown" :class="{ show: dropdownOpen }">
              <a href="javascript:void(0)" class="admin-dropdown-item" @click.prevent="openAvatarDialog">
                🖼️ 更换头像
              </a>
              <div class="admin-dropdown-divider"></div>
              <a :href="portalUrl" class="admin-dropdown-item">🏠 返回前台</a>
              <div class="admin-dropdown-divider"></div>
              <a
                href="javascript:void(0)"
                class="admin-dropdown-item logout-item"
                @click.prevent="handleLogout"
              >
                🚪 退出登录
              </a>
            </div>
          </div>
        </div>
      </header>

      <!-- 页面内容 -->
      <div class="admin-content">
        <router-view />
      </div>
    </main>

    <AvatarDialog v-model="avatarDialogOpen" />
  </div>
</template>

<style scoped>
.admin-container {
  display: flex;
  min-height: 100vh;
  background: #f5f7fa;
}

/* 侧边栏 */
.admin-sidebar {
  width: 240px;
  background: #1d1e2c;
  color: white;
  display: flex;
  flex-direction: column;
  position: fixed;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: 100;
  transition: width 0.3s ease;
}

.admin-sidebar.collapsed {
  width: 64px;
}

.admin-sidebar.collapsed .logo-text,
.admin-sidebar.collapsed .nav-group-title,
.admin-sidebar.collapsed .nav-item span:not(.icon) {
  display: none;
}

.nav-group-items {
  overflow: hidden;
}

.sidebar-header {
  padding: 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.admin-sidebar.collapsed .sidebar-header {
  padding: 20px 12px;
  justify-content: center;
}

.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  color: white;
  text-decoration: none;
}

.logo-icon {
  font-size: 24px;
}

.logo-image {
  width: 28px;
  height: 28px;
  object-fit: contain;
  border-radius: 6px;
  flex: none;
  display: block;
}

.logo-text {
  font-size: 18px;
  font-weight: 700;
  white-space: nowrap;
}

.sidebar-nav {
  flex: 1;
  padding: 16px 12px;
  overflow-y: auto;
}

.nav-group {
  margin-bottom: 24px;
}

.nav-group-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  font-weight: 600;
  color: rgba(255, 255, 255, 0.55);
  padding: 4px 12px;
  margin-bottom: 8px;
  letter-spacing: 0.5px;
  cursor: pointer;
  user-select: none;
  border-radius: 6px;
  transition: color 0.2s ease, background 0.2s ease;
}

.nav-group-title:hover {
  color: rgba(255, 255, 255, 0.85);
  background: rgba(255, 255, 255, 0.06);
}


.nav-group-title:focus-visible {
  outline: 1px solid rgba(255, 255, 255, 0.4);
  outline-offset: 1px;
}


.group-arrow {
  font-size: 12px;
  opacity: 0.7;
  transition: transform 0.25s ease;
  transform: rotate(-90deg);
}

.nav-group-title.expanded .group-arrow {
  transform: rotate(0deg);
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  color: rgba(255, 255, 255, 0.7);
  text-decoration: none;
  border-radius: 8px;
  transition: all 0.2s ease;
  margin-bottom: 4px;
  white-space: nowrap;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.1);
  color: white;
}

.nav-item.active {
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  color: white;
}

.nav-item .icon {
  font-size: 18px;
  width: 24px;
  text-align: center;
  flex: none;
}

/* 主内容 */
.admin-main {
  flex: 1;
  margin-left: 240px;
  min-height: 100vh;
  transition: margin-left 0.3s ease;
  min-width: 0;
}

.admin-main.collapsed {
  margin-left: 64px;
}

.admin-header {
  height: 64px;
  background: white;
  border-bottom: 1px solid #e4e7ed;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  position: sticky;
  top: 0;
  z-index: 50;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.menu-toggle {
  width: 36px;
  height: 36px;
  border: none;
  background: transparent;
  font-size: 20px;
  cursor: pointer;
  border-radius: 8px;
  transition: background 0.2s;
  color: #606266;
}

.menu-toggle:hover {
  background: #f5f7fa;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 20px;
}

.notification-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.notification-btn {
  position: relative;
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  border: none;
  background: transparent;
  border-radius: 8px;
  transition: background 0.2s;
}

.notification-btn:hover,
.notification-btn.active {
  background: #f5f7fa;
}

.notification-icon {
  font-size: 17px;
  line-height: 1;
}

.notification-dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  width: 300px;
  background: white;
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  border: 1px solid #e4e7ed;
  opacity: 0;
  visibility: hidden;
  transform: translateY(-4px);
  transition: all 0.2s ease;
  z-index: 200;
  overflow: hidden;
}

.notification-dropdown.show {
  opacity: 1;
  visibility: visible;
  transform: translateY(0);
}

.notification-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.notification-total {
  font-size: 12px;
  font-weight: 400;
  color: #f56c6c;
}

.notification-empty {
  padding: 28px 16px;
  text-align: center;
  font-size: 13px;
  color: #909399;
}

.notification-item {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border: none;
  background: white;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s;
}

.notification-item:hover {
  background: #f5f7fa;
}

.notification-item + .notification-item {
  border-top: 1px solid #f2f2f2;
}

.notification-item-main {
  min-width: 0;
}

.notification-item-title {
  font-size: 14px;
  color: #303133;
  font-weight: 500;
}

.notification-item-desc {
  margin-top: 2px;
  font-size: 12px;
  color: #909399;
}

.notification-item-count {
  flex: none;
  min-width: 24px;
  height: 24px;
  padding: 0 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 12px;
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
  font-size: 12px;
  font-weight: 600;
}

.notification-badge {
  position: absolute;
  top: 2px;
  right: 0;
  min-width: 18px;
  height: 18px;
  padding: 0 4px;
  background: #f56c6c;
  color: white;
  font-size: 11px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.admin-user-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.admin-user {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  font-size: 14px;
  color: #303133;
}

.admin-user .user-avatar {
  width: 36px;
  height: 36px;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-weight: 600;
  font-size: 14px;
  overflow: hidden;
  cursor: pointer;
  flex: none;
  transition: box-shadow 0.2s;
}

.admin-user .user-avatar:hover {
  box-shadow: 0 0 0 3px rgba(102, 126, 234, 0.25);
}

.admin-user .user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.dropdown-arrow {
  font-size: 10px;
  color: #909399;
  margin-left: 2px;
  transition: transform 0.2s;
}

.admin-user-wrap.open .dropdown-arrow {
  transform: rotate(180deg);
}

.admin-dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  width: 180px;
  background: white;
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  border: 1px solid #e4e7ed;
  opacity: 0;
  visibility: hidden;
  transform: translateY(-4px);
  transition: all 0.2s ease;
  z-index: 200;
}

.admin-dropdown.show {
  opacity: 1;
  visibility: visible;
  transform: translateY(0);
}

.admin-dropdown-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  font-size: 14px;
  color: #606266;
  text-decoration: none;
  transition: background 0.15s;
}

.admin-dropdown-item:hover {
  background: #f5f7fa;
}

.admin-dropdown-item:first-child {
  border-radius: 10px 10px 0 0;
}

.admin-dropdown-item:last-child {
  border-radius: 0 0 10px 10px;
}

.admin-dropdown-item.logout-item {
  color: #f56c6c;
}

.admin-dropdown-divider {
  height: 1px;
  background: #e4e7ed;
  margin: 0;
}

.admin-content {
  padding: 24px;
}

@media (max-width: 768px) {
  .admin-sidebar {
    transform: translateX(-100%);
  }

  .admin-sidebar.collapsed {
    width: 240px;
    transform: translateX(0);
  }

  .admin-sidebar.collapsed .logo-text,
  .admin-sidebar.collapsed .nav-group-title,
  .admin-sidebar.collapsed .nav-item span:not(.icon) {
    display: inline;
  }

  .admin-main,
  .admin-main.collapsed {
    margin-left: 0;
  }

  .admin-content {
    padding: 16px;
  }
}
</style>
