<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useUserStore } from '@/store/user'
import { usePermissionStore } from '@/store/permission'

const REMEMBER_ACCOUNT_KEY = 'yszx_admin_remember_account'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const permissionStore = usePermissionStore()

const form = reactive({
  username: localStorage.getItem(REMEMBER_ACCOUNT_KEY) || 'admin',
  password: '',
  remember: true
})

const errorMessage = ref('')
const submitting = ref(false)
const portalUrl = import.meta.env.VITE_PORTAL_BASE_URL || '/'

function resolveRedirect(): string {
  const raw = route.query.redirect
  const target = Array.isArray(raw) ? raw[0] : raw
  if (typeof target === 'string' && target.startsWith('/') && !target.startsWith('//')) {
    return target
  }
  return '/dashboard'
}

async function handleSubmit() {
  if (submitting.value) return
  const account = form.username.trim()
  const password = form.password
  if (!account) {
    errorMessage.value = '请输入管理员账号'
    return
  }
  if (!password) {
    errorMessage.value = '请输入登录密码'
    return
  }
  errorMessage.value = ''
  submitting.value = true
  try {
    const tokens = await authApi.login({ account, password })
    userStore.setTokens(tokens.accessToken, tokens.refreshToken)
    const profile = await authApi.profile()
    userStore.setProfile(profile)
    permissionStore.setPermissions(profile.permissions)

    if (form.remember) {
      localStorage.setItem(REMEMBER_ACCOUNT_KEY, account)
    } else {
      localStorage.removeItem(REMEMBER_ACCOUNT_KEY)
    }

    ElMessage.success('登录成功，正在跳转...')
    await router.push(resolveRedirect())
  } catch (error) {
    if (error instanceof ApiError) {
      errorMessage.value = error.message
    } else {
      errorMessage.value = '登录失败，请稍后重试'
    }
    userStore.clearSession()
    permissionStore.clearPermissions()
  } finally {
    submitting.value = false
  }
}

function handleForgotPassword() {
  ElMessage.info('请联系超级管理员重置密码')
}
</script>

<template>
  <div class="login-wrapper">
    <!-- 左侧品牌 -->
    <div class="brand-section">
      <div class="brand-content">
        <div class="brand-logo">
          <span class="brand-mark" aria-hidden="true"></span>
        </div>
        <div class="brand-title">云枢智学</div>
        <div class="brand-subtitle">AI版 · 管理后台</div>
        <div class="brand-features">
          <div class="brand-feature">
            <span class="icon">📚</span>
            <span>题库管理 · 面试题库 · 学科管理</span>
          </div>
          <div class="brand-feature">
            <span class="icon">👥</span>
            <span>用户管理 · 角色权限 · 操作日志</span>
          </div>
          <div class="brand-feature">
            <span class="icon">📊</span>
            <span>数据看板 · 系统配置 · AI模型管理</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 右侧登录表单 -->
    <div class="form-section">
      <form class="form-container" @submit.prevent="handleSubmit">
        <div class="form-header">
          <h2>管理员登录</h2>
          <p>请输入管理员账号和密码登录后台</p>
        </div>

        <div class="login-error" :class="{ show: Boolean(errorMessage) }">
          <span>⚠️</span>
          <span>{{ errorMessage }}</span>
        </div>

        <div class="form-group">
          <label for="admin-username">管理员账号</label>
          <div class="input-wrapper">
            <span class="input-icon">👤</span>
            <input
              id="admin-username"
              v-model="form.username"
              type="text"
              placeholder="请输入管理员账号"
              autocomplete="username"
              :disabled="submitting"
            />
          </div>
        </div>

        <div class="form-group">
          <label for="admin-password">登录密码</label>
          <div class="input-wrapper">
            <span class="input-icon">🔒</span>
            <input
              id="admin-password"
              v-model="form.password"
              type="password"
              placeholder="请输入密码"
              autocomplete="current-password"
              :disabled="submitting"
            />
          </div>
        </div>

        <div class="form-options">
          <label>
            <input v-model="form.remember" type="checkbox" /> 记住登录状态
          </label>
          <a href="#" @click.prevent="handleForgotPassword">忘记密码？</a>
        </div>

        <button class="login-btn" type="submit" :disabled="submitting">
          {{ submitting ? '⏳ 登录中...' : '🔐 登 录' }}
        </button>

        <div class="back-link">
          <a :href="portalUrl">← 返回学员前台</a>
        </div>
      </form>
    </div>
  </div>
</template>

<style scoped>
.login-wrapper {
  display: flex;
  width: 100%;
  min-height: 100vh;
  background: #1d1e2c;
}

/* 左侧品牌区 */
.brand-section {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 60px;
  background: linear-gradient(135deg, #1d1e2c 0%, #2d2e4c 100%);
  position: relative;
  overflow: hidden;
}

.brand-section::before {
  content: '';
  position: absolute;
  top: -50%;
  left: -50%;
  width: 200%;
  height: 200%;
  background: radial-gradient(circle, rgba(102, 126, 234, 0.08) 0%, transparent 60%);
  animation: pulse 10s ease-in-out infinite;
}

@keyframes pulse {
  0%,
  100% {
    transform: scale(1);
  }
  50% {
    transform: scale(1.15);
  }
}

.brand-content {
  position: relative;
  z-index: 1;
  text-align: center;
  color: white;
}

.brand-logo {
  width: 100px;
  height: 100px;
  background: linear-gradient(135deg, #667eea, #764ba2);
  border-radius: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 24px;
  box-shadow: 0 8px 32px rgba(102, 126, 234, 0.3);
}

.brand-logo .brand-mark {
  font-size: 48px;
}

.brand-title {
  font-size: 28px;
  font-weight: 700;
  margin-bottom: 8px;
}

.brand-subtitle {
  font-size: 14px;
  opacity: 0.7;
  margin-bottom: 40px;
}

.brand-features {
  display: flex;
  flex-direction: column;
  gap: 16px;
  text-align: left;
  max-width: 280px;
  margin: 0 auto;
}

.brand-feature {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 14px;
  opacity: 0.8;
}

.brand-feature .icon {
  width: 32px;
  height: 32px;
  background: rgba(255, 255, 255, 0.1);
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  flex-shrink: 0;
}

/* 右侧登录表单 */
.form-section {
  width: 460px;
  min-width: 460px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
  background: white;
}

.form-container {
  width: 100%;
  max-width: 360px;
}

.form-header {
  margin-bottom: 32px;
}

.form-header h2 {
  font-size: 24px;
  font-weight: 700;
  color: #303133;
  margin-bottom: 8px;
}

.form-header p {
  font-size: 14px;
  color: #909399;
}

.form-group {
  margin-bottom: 20px;
}

.form-group label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #303133;
  margin-bottom: 8px;
}

.input-wrapper {
  position: relative;
}

.input-icon {
  position: absolute;
  left: 14px;
  top: 50%;
  transform: translateY(-50%);
  font-size: 18px;
  color: #c0c4cc;
  pointer-events: none;
}

.form-group input {
  width: 100%;
  height: 44px;
  padding: 0 16px 0 44px;
  border: 1px solid #dcdfe6;
  border-radius: 10px;
  font-size: 14px;
  outline: none;
  transition: all 0.25s;
  background: #f5f7fa;
}

.form-group input:focus {
  border-color: #667eea;
  background: white;
  box-shadow: 0 0 0 3px rgba(102, 126, 234, 0.1);
}

.form-group input::placeholder {
  color: #c0c4cc;
}

.form-group input:disabled {
  cursor: not-allowed;
  opacity: 0.7;
}

.form-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
}

.form-options label {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #606266;
  cursor: pointer;
}

.form-options label input[type='checkbox'] {
  width: 16px;
  height: 16px;
  accent-color: #667eea;
  cursor: pointer;
}

.form-options a {
  font-size: 13px;
  color: #667eea;
  text-decoration: none;
}

.form-options a:hover {
  text-decoration: underline;
}

.login-error {
  display: none;
  padding: 12px 16px;
  background: rgba(245, 108, 108, 0.1);
  border: 1px solid rgba(245, 108, 108, 0.3);
  border-radius: 8px;
  color: #f56c6c;
  font-size: 13px;
  margin-bottom: 16px;
  align-items: center;
  gap: 8px;
}

.login-error.show {
  display: flex;
}

.login-btn {
  width: 100%;
  height: 44px;
  border: none;
  border-radius: 10px;
  background: linear-gradient(135deg, #667eea, #764ba2);
  color: white;
  font-size: 16px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.3s;
}

.login-btn:hover:not(:disabled) {
  transform: translateY(-2px);
  box-shadow: 0 6px 20px rgba(102, 126, 234, 0.4);
}

.login-btn:active:not(:disabled) {
  transform: translateY(0);
}

.login-btn:disabled {
  cursor: not-allowed;
  opacity: 0.75;
}

.back-link {
  text-align: center;
  margin-top: 20px;
}

.back-link a {
  font-size: 13px;
  color: #909399;
  text-decoration: none;
}

.back-link a:hover {
  color: #667eea;
}

@media (max-width: 900px) {
  .brand-section {
    display: none;
  }

  .form-section {
    width: 100%;
    min-width: auto;
  }
}
</style>
