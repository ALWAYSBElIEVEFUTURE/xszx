<script setup lang="ts">
import { onBeforeUnmount, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/store/user'
import { portalApi } from '@/api/portal'
import {
  EMAIL_PATTERN,
  MOBILE_PATTERN,
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
  useSmsCountdown
} from '@/mock/auth'

type LoginTab = 'password' | 'phone'

const REMEMBER_ACCOUNT_KEY = 'yszx_portal_remember_account'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const activeTab = ref<LoginTab>('password')
const submitting = ref(false)

const passwordForm = reactive({
  account: '',
  password: '',
  remember: true
})

const phoneForm = reactive({
  mobile: '',
  code: ''
})

const codeSent = ref(false)
const { countdown, isCounting, start: startCountdown } = useSmsCountdown()

const brandFeatures = [
  { icon: '📚', text: '海量题库' },
  { icon: '🤖', text: 'AI面试官' },
  { icon: '📊', text: '智能分析' },
  { icon: '🎯', text: '精准推荐' }
]

const socialEntries = [
  { icon: '💬', title: '微信登录' },
  { icon: '🐧', title: 'QQ登录' },
  { icon: '🐱', title: 'GitHub登录' }
]

let redirectTimer: ReturnType<typeof setTimeout> | null = null

onBeforeUnmount(() => {
  if (redirectTimer) {
    clearTimeout(redirectTimer)
    redirectTimer = null
  }
})

// 回填上次勾选「记住我」的账号
try {
  const rememberedAccount = localStorage.getItem(REMEMBER_ACCOUNT_KEY)
  if (rememberedAccount) {
    passwordForm.account = rememberedAccount
  }
} catch {
  // 存储不可用时忽略回填
}

function switchTab(tab: LoginTab) {
  activeTab.value = tab
}

function resolveRedirect(): string {
  const raw = route.query.redirect
  const target = Array.isArray(raw) ? raw[0] : raw
  if (typeof target === 'string' && target.startsWith('/') && !target.startsWith('//')) {
    return target
  }
  return '/'
}

function finishLogin() {
  submitting.value = false
  ElMessage.success({ message: '登录成功，正在跳转...', duration: 1500 })
  const redirect = resolveRedirect()
  redirectTimer = setTimeout(() => {
    router.push(redirect)
  }, 600)
}

async function handlePasswordLogin() {
  if (submitting.value) return

  const account = passwordForm.account.trim()
  if (!account) {
    ElMessage.warning('请输入手机号或邮箱')
    return
  }
  if (!MOBILE_PATTERN.test(account) && !EMAIL_PATTERN.test(account)) {
    ElMessage.warning('请输入正确的手机号或邮箱')
    return
  }

  const password = passwordForm.password
  if (!password) {
    ElMessage.warning('请输入密码')
    return
  }
  if (password.length < PASSWORD_MIN_LENGTH || password.length > PASSWORD_MAX_LENGTH) {
    ElMessage.warning(`密码长度为${PASSWORD_MIN_LENGTH}-${PASSWORD_MAX_LENGTH}位`)
    return
  }

  try {
    if (passwordForm.remember) {
      localStorage.setItem(REMEMBER_ACCOUNT_KEY, account)
    } else {
      localStorage.removeItem(REMEMBER_ACCOUNT_KEY)
    }
  } catch {
    // 存储不可用时不影响登录
  }

  submitting.value = true
  try {
    await userStore.loginWithPassword(account, password)
    finishLogin()
  } catch {
    submitting.value = false
  }
}

async function handleSendCode() {
  const mobile = phoneForm.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  try {
    const result = await portalApi.sendSmsCode(mobile, 'login')
    codeSent.value = true
    startCountdown()
    ElMessage.success(result.devCode
      ? `验证码已发送（开发环境验证码：${result.devCode}）`
      : '验证码已发送')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handlePhoneLogin() {
  if (submitting.value) return

  const mobile = phoneForm.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  const code = phoneForm.code.trim()
  if (!code) {
    ElMessage.warning('请输入验证码')
    return
  }
  if (!/^\d{6}$/.test(code)) {
    ElMessage.warning('请输入6位验证码')
    return
  }
  if (!codeSent.value) {
    ElMessage.warning('请先获取验证码')
    return
  }

  submitting.value = true
  try {
    await userStore.loginWithSms(mobile, code)
    finishLogin()
  } catch {
    submitting.value = false
  }
}

function handleSocialLogin() {
  ElMessage.info('暂未开放')
}
</script>

<template>
  <div class="login-page">
    <div class="login-container">
      <!-- 左侧品牌 -->
      <div class="brand-section">
        <div class="brand-logo">
          <span class="brand-mark" aria-hidden="true"></span>
        </div>
        <h1 class="brand-title">云枢智学</h1>
        <p class="brand-subtitle">AI赋能的智能面试训练平台</p>

        <div class="brand-features">
          <div v-for="feature in brandFeatures" :key="feature.text" class="feature-item">
            <div class="feature-icon">{{ feature.icon }}</div>
            <p class="feature-text">{{ feature.text }}</p>
          </div>
        </div>
      </div>

      <!-- 右侧登录 -->
      <div class="login-section">
        <div class="login-box">
          <div class="login-header">
            <h2 class="login-title">欢迎回来</h2>
            <p class="login-subtitle">登录你的账户继续学习</p>
          </div>

          <!-- Tab切换 -->
          <div class="login-tabs">
            <div
              class="login-tab"
              :class="{ active: activeTab === 'password' }"
              @click="switchTab('password')"
            >
              账号密码登录
            </div>
            <div
              class="login-tab"
              :class="{ active: activeTab === 'phone' }"
              @click="switchTab('phone')"
            >
              手机验证码登录
            </div>
          </div>

          <!-- 密码登录表单 -->
          <form v-show="activeTab === 'password'" class="login-form" @submit.prevent="handlePasswordLogin">
            <div class="form-group">
              <label for="login-account">手机号/邮箱</label>
              <div class="input-wrapper">
                <span class="input-icon">👤</span>
                <input
                  id="login-account"
                  v-model="passwordForm.account"
                  type="text"
                  class="form-input"
                  placeholder="请输入手机号或邮箱"
                  autocomplete="username"
                />
              </div>
            </div>

            <div class="form-group">
              <label for="login-password">密码</label>
              <div class="input-wrapper">
                <span class="input-icon">🔒</span>
                <input
                  id="login-password"
                  v-model="passwordForm.password"
                  type="password"
                  class="form-input"
                  placeholder="请输入密码"
                  autocomplete="current-password"
                />
              </div>
            </div>

            <div class="form-options">
              <label class="remember-me">
                <input v-model="passwordForm.remember" type="checkbox" /> 记住我
              </label>
              <router-link class="forgot-password" to="/forgot-password">忘记密码？</router-link>
            </div>

            <button type="submit" class="btn btn-primary login-btn">登 录</button>
          </form>

          <!-- 验证码登录表单 -->
          <form v-show="activeTab === 'phone'" class="login-form" @submit.prevent="handlePhoneLogin">
            <div class="form-group">
              <label for="login-mobile">手机号</label>
              <div class="input-wrapper">
                <span class="input-icon">📱</span>
                <input
                  id="login-mobile"
                  v-model="phoneForm.mobile"
                  type="tel"
                  class="form-input"
                  placeholder="请输入手机号"
                  autocomplete="tel"
                  maxlength="11"
                />
              </div>
            </div>

            <div class="form-group">
              <label for="login-code">验证码</label>
              <div class="phone-input">
                <div class="input-wrapper" style="flex: 1">
                  <span class="input-icon">🔐</span>
                  <input
                    id="login-code"
                    v-model="phoneForm.code"
                    type="text"
                    class="form-input"
                    placeholder="请输入验证码"
                    maxlength="6"
                    inputmode="numeric"
                  />
                </div>
                <button
                  type="button"
                  class="sms-btn"
                  :disabled="isCounting"
                  @click="handleSendCode"
                >
                  {{ isCounting ? `${countdown}s后重试` : '获取验证码' }}
                </button>
              </div>
            </div>

            <button type="submit" class="btn btn-primary login-btn">登 录</button>
          </form>

          <div class="divider"><span>其他登录方式</span></div>

          <div class="social-login">
            <div
              v-for="entry in socialEntries"
              :key="entry.title"
              class="social-btn"
              :title="entry.title"
              @click="handleSocialLogin"
            >
              {{ entry.icon }}
            </div>
          </div>

          <p class="register-link">
            还没有账号？<router-link to="/register">立即注册</router-link>
          </p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.login-container {
  display: flex;
  width: 100%;
  min-height: 100vh;
}

/* 左侧品牌区域 */
.brand-section {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px;
  color: white;
}

.brand-logo {
  width: 120px;
  height: 120px;
  background: white;
  border-radius: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48px;
  margin-bottom: 24px;
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.2);
}

.brand-title {
  font-size: 36px;
  font-weight: 700;
  margin-bottom: 12px;
}

.brand-subtitle {
  font-size: 18px;
  opacity: 0.9;
  margin-bottom: 40px;
}

.brand-features {
  display: flex;
  gap: 32px;
}

.feature-item {
  text-align: center;
}

.feature-icon {
  width: 60px;
  height: 60px;
  background: rgba(255, 255, 255, 0.2);
  border-radius: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
  margin-bottom: 12px;
}

.feature-text {
  font-size: 14px;
  opacity: 0.9;
}

/* 右侧登录表单 */
.login-section {
  width: 480px;
  background: white;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
}

.login-box {
  width: 100%;
  max-width: 360px;
}

.login-header {
  margin-bottom: 40px;
}

.login-title {
  font-size: 28px;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.login-subtitle {
  color: var(--text-secondary);
}

/* Tab切换 */
.login-tabs {
  display: flex;
  margin-bottom: 32px;
  border-bottom: 2px solid var(--border-light);
}

.login-tab {
  flex: 1;
  padding: 12px 0;
  text-align: center;
  font-size: 16px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: var(--transition);
  position: relative;
}

.login-tab.active {
  color: var(--primary-color);
  font-weight: 600;
}

.login-tab.active::after {
  content: '';
  position: absolute;
  bottom: -2px;
  left: 0;
  right: 0;
  height: 2px;
  background: var(--primary-color);
}

/* 表单样式 */
.form-group {
  margin-bottom: 20px;
}

.form-group label {
  display: block;
  margin-bottom: 8px;
  font-size: 14px;
  color: var(--text-regular);
  font-weight: 500;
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
  color: var(--text-placeholder);
  line-height: 1;
}

.form-input {
  padding-left: 44px;
}

.phone-input {
  display: flex;
  gap: 10px;
}

.phone-input .form-input {
  flex: 1;
}

.sms-btn {
  white-space: nowrap;
  background: var(--bg-color);
  border: 1px solid var(--border-color);
  border-radius: var(--radius-md);
  padding: 12px 16px;
  font-size: 14px;
  color: var(--primary-color);
  cursor: pointer;
  transition: var(--transition);
}

.sms-btn:hover {
  background: var(--primary-color);
  color: white;
  border-color: var(--primary-color);
}

.sms-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.form-options {
  display: flex;
  justify-content: space-between;
  margin-bottom: 24px;
  font-size: 14px;
}

.remember-me {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-regular);
  cursor: pointer;
}

.remember-me input[type='checkbox'] {
  width: 16px;
  height: 16px;
  cursor: pointer;
}

.forgot-password {
  color: var(--primary-color);
  cursor: pointer;
}

.forgot-password:hover {
  text-decoration: underline;
}

.login-btn {
  width: 100%;
  padding: 14px;
  font-size: 16px;
  margin-bottom: 20px;
}

.divider {
  display: flex;
  align-items: center;
  margin: 24px 0;
  color: var(--text-secondary);
  font-size: 13px;
}

.divider::before,
.divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--border-light);
}

.divider span {
  padding: 0 16px;
}

.social-login {
  display: flex;
  justify-content: center;
  gap: 20px;
}

.social-btn {
  width: 48px;
  height: 48px;
  border: 1px solid var(--border-color);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  cursor: pointer;
  transition: var(--transition);
}

.social-btn:hover {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.05);
}

.register-link {
  text-align: center;
  margin-top: 24px;
  color: var(--text-secondary);
}

.register-link a {
  color: var(--primary-color);
  font-weight: 500;
}

/* 响应式 */
@media (max-width: 900px) {
  .brand-section {
    display: none;
  }

  .login-section {
    width: 100%;
  }
}
</style>
