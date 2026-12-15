<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/store/user'
import { MOCK_ENABLED } from '@/config/mock'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const navItems = [
  { name: '首页', to: '/' },
  { name: '学习路线', to: '/routes' },
  { name: '题库', to: '/questions' },
  { name: 'AI面试', to: '/interview/config' }
]

const userName = computed(() => String(userStore.profile?.username || '黑马学员'))
const isMockAdmin = computed(() => MOCK_ENABLED && userStore.profile?.role === 'admin')

function isActive(to: string): boolean {
  if (to === '/') return route.path === '/'
  if (to === '/interview/config') return route.path.startsWith('/interview') && route.path !== '/interview/session'
  return route.path === to
}

function go(path: string) {
  router.push(path)
}

function handleLogout() {
  userStore.clearSession()
  router.push({ name: 'login' })
}
</script>

<template>
  <div class="portal-shell">
    <nav class="navbar">
      <div class="nav-container container">
        <router-link to="/" class="nav-logo">
          <span class="logo-icon brand-mark" aria-hidden="true"></span>
          <span class="logo-text">云枢智学</span>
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
              <div class="user-avatar">M</div>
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
</style>
