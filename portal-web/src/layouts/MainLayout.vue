<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/store/user'
import { MOCK_ENABLED } from '@/config/mock'
import { useSiteStore } from '@/store/site'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const siteStore = useSiteStore()

const navItems = [
  { name: '首页', to: '/' },
  { name: '学习路线', to: '/routes' },
  { name: '题库', to: '/questions' },
  { name: 'AI面试', to: '/interview/config' }
]

const userName = computed(() => String(userStore.profile?.username || '学员'))
const userAvatarText = computed(() => {
  const name = userName.value.trim()
  return name ? name.charAt(0).toUpperCase() : 'M'
})
const userAvatarUrl = computed(() => {
  const avatar = userStore.profile?.avatar
  if (typeof avatar === 'string' && avatar) return avatar
  return siteStore.defaultAvatar || ''
})
const avatarLoadFailed = ref(false)
watch(userAvatarUrl, () => {
  avatarLoadFailed.value = false
})
const isMockAdmin = computed(() => MOCK_ENABLED && userStore.profile?.role === 'admin')

function isActive(to: string): boolean {
  if (to === '/') return route.path === '/'
  if (to === '/interview/config') return route.path.startsWith('/interview') && route.path !== '/interview/session'
  return route.path === to
}

function go(path: string) {
  router.push(path)
}

async function handleLogout() {
  await userStore.logout()
  router.push({ name: 'login' })
}

function syncDocumentTitle() {
  const title = route.meta.title
  document.title = title && route.path !== '/' ? `${title} - ${siteStore.siteName}` : siteStore.siteName
}

watch([() => route.fullPath, () => siteStore.siteName], syncDocumentTitle)

onMounted(async () => {
  await siteStore.load()
  if (userStore.isLoggedIn) {
    try {
      await userStore.loadProfile(true)
    } catch {
      userStore.clearSession()
    }
  }
  syncDocumentTitle()
})
</script>

<template>
  <div class="portal-shell">
    <nav class="navbar">
      <div class="nav-container container">
        <router-link to="/" class="nav-logo">
          <img v-if="siteStore.logoUrl" :src="siteStore.logoUrl" class="logo-image" alt="平台 Logo" />
          <span v-else class="logo-icon brand-mark" aria-hidden="true"></span>
          <span class="logo-text">{{ siteStore.siteName }}</span>
        </router-link>

        <div class="nav-menu">
          <router-link
            v-for="item in navItems"
            :key="item.to"
            :to="item.to"
            class="nav-link"
            :class="{ active: isActive(item.to) }"
          >
            {{ item.name }}
          </router-link>
        </div>

        <div class="nav-actions">
          <template v-if="userStore.isLoggedIn">
            <div class="nav-user">
              <div class="user-avatar">
                <img
                  v-if="userAvatarUrl && !avatarLoadFailed"
                  :src="userAvatarUrl"
                  alt="用户头像"
                  @error="avatarLoadFailed = true"
                />
                <span v-else>{{ userAvatarText }}</span>
              </div>
              <span class="user-name">{{ userName }}</span>
              <div class="user-dropdown">
                <a href="javascript:void(0)" @click.prevent="go('/profile')">个人中心</a>
                <a href="javascript:void(0)" @click.prevent="go('/wrong-book')">我的错题</a>
                <a href="javascript:void(0)" @click.prevent="go('/interview/history')">面试记录</a>
                <template v-if="isMockAdmin">
                  <div class="dropdown-divider"></div>
                  <a :href="'/admin/login'" target="_blank">管理后台</a>
                </template>
                <div class="dropdown-divider"></div>
                <a href="javascript:void(0)" class="text-danger" @click.prevent="handleLogout">退出登录</a>
              </div>
            </div>
          </template>
          <template v-else>
            <router-link to="/login" class="btn btn-sm btn-secondary">登录</router-link>
            <router-link to="/register" class="btn btn-sm btn-primary">注册</router-link>
          </template>
        </div>
      </div>
    </nav>

    <main class="main-content">
      <router-view />
    </main>
  </div>
</template>

<style scoped>
.portal-shell {
  min-height: 100vh;
}

.nav-actions .btn + .btn {
  margin-left: 8px;
}

.user-avatar {
  overflow: hidden;
  border-radius: 50%;
  flex: none;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  border-radius: 50%;
}

.logo-image {
  width: 28px;
  height: 28px;
  object-fit: contain;
  border-radius: 6px;
  flex: none;
  display: block;
}
</style>
