<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { portalApi } from '@/api/portal'
import {
  MOBILE_PATTERN,
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
  useSmsCountdown
} from '@/mock/auth'

type ResetStep = 1 | 2 | 3

const RESET_TOKEN_TTL_MS = 10 * 60 * 1000

const router = useRouter()

const currentStep = ref<ResetStep>(1)

const step1Form = reactive({
  mobile: '',
  code: ''
})

const step2Form = reactive({
  newPassword: '',
  confirmPassword: ''
})

const codeSent = ref(false)
const resetToken = ref('')
const resetTokenExpiresAt = ref(0)

const { countdown, isCounting, start: startCountdown } = useSmsCountdown()

const steps = [
  { step: 1, label: '验证手机' },
  { step: 2, label: '重置密码' },
  { step: 3, label: '完成' }
]

function stepClass(step: number): string {
  if (step === currentStep.value) return 'active'
  if (step < currentStep.value) return 'completed'
  return ''
}

async function handleSendCode() {
  const mobile = step1Form.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  try {
    const result = await portalApi.sendSmsCode(mobile, 'reset')
    codeSent.value = true
    startCountdown()
    ElMessage.success(result.devCode
      ? `验证码已发送（开发环境验证码：${result.devCode}）`
      : '验证码已发送')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleVerifyMobile() {
  const mobile = step1Form.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  const code = step1Form.code.trim()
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

  try {
    const result = await portalApi.verifyResetCode(mobile, code)
    resetToken.value = result.resetToken
    resetTokenExpiresAt.value = Date.now() + RESET_TOKEN_TTL_MS
    currentStep.value = 2
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleResetPassword() {
  const tokenValid =
    Boolean(resetToken.value) &&
    resetTokenExpiresAt.value > Date.now()
  if (!tokenValid) {
    resetToken.value = ''
    resetTokenExpiresAt.value = 0
    codeSent.value = false
    step1Form.code = ''
    currentStep.value = 1
    ElMessage.warning('重置令牌已失效，请重新验证手机号')
    return
  }

  const password = step2Form.newPassword
  if (!password) {
    ElMessage.warning('请输入新密码')
    return
  }
  if (password.length < PASSWORD_MIN_LENGTH) {
    ElMessage.warning('密码长度不能少于6位')
    return
  }
  if (password.length > PASSWORD_MAX_LENGTH) {
    ElMessage.warning(`密码长度为${PASSWORD_MIN_LENGTH}-${PASSWORD_MAX_LENGTH}位`)
    return
  }

  if (!step2Form.confirmPassword) {
    ElMessage.warning('请再次输入新密码')
    return
  }
  if (password !== step2Form.confirmPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }

  try {
    await portalApi.resetPassword(resetToken.value, password)
    resetToken.value = ''
    resetTokenExpiresAt.value = 0
    currentStep.value = 3
    ElMessage.success('密码重置成功')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function goLogin() {
  router.push('/login')
}
</script>

<template>
  <div class="reset-page">
    <div class="reset-container">
      <div class="brand-section">
        <div class="brand-logo">
          <span class="brand-mark" aria-hidden="true"></span>
        </div>
        <h1 class="brand-title">云枢智学</h1>
        <p class="brand-subtitle">AI赋能的智能面试训练平台</p>
      </div>

      <div class="reset-section">
        <div class="reset-box">
          <div class="reset-header">
            <h2 class="reset-title">找回密码</h2>
            <p class="reset-subtitle">通过手机号验证重置密码</p>
          </div>

          <!-- 步骤指示器 -->
          <div class="steps">
            <div
              v-for="item in steps"
              :key="item.step"
              class="step"
              :class="stepClass(item.step)"
            >
              <div class="step-number">{{ item.step }}</div>
              <span class="step-label">{{ item.label }}</span>
            </div>
          </div>

          <!-- 步骤1：验证手机号 -->
          <form
            v-if="currentStep === 1"
            class="form-step active"
            @submit.prevent="handleVerifyMobile"
          >
            <div class="form-group">
              <label for="reset-phone">手机号</label>
              <div class="input-wrapper">
                <span class="input-icon">📱</span>
                <input
                  id="reset-phone"
                  v-model="step1Form.mobile"
                  type="tel"
                  class="form-input"
                  placeholder="请输入注册时的手机号"
                  autocomplete="tel"
                  maxlength="11"
                />
              </div>
            </div>

            <div class="form-group">
              <label for="reset-code">验证码</label>
              <div class="phone-input">
                <div class="input-wrapper" style="flex: 1">
                  <span class="input-icon">🔐</span>
                  <input
                    id="reset-code"
                    v-model="step1Form.code"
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

            <button type="submit" class="btn btn-primary submit-btn">下一步</button>

            <p class="back-link">
              <router-link to="/login">← 返回登录</router-link>
            </p>
          </form>

          <!-- 步骤2：重置密码 -->
          <form
            v-else-if="currentStep === 2"
            class="form-step active"
            @submit.prevent="handleResetPassword"
          >
            <div class="form-group">
              <label for="new-password">新密码</label>
              <div class="input-wrapper">
                <span class="input-icon">🔒</span>
                <input
                  id="new-password"
                  v-model="step2Form.newPassword"
                  type="password"
                  class="form-input"
                  placeholder="请设置新密码（6-20位）"
                  autocomplete="new-password"
                  maxlength="20"
                />
              </div>
            </div>

            <div class="form-group">
              <label for="confirm-password">确认密码</label>
              <div class="input-wrapper">
                <span class="input-icon">🔒</span>
                <input
                  id="confirm-password"
                  v-model="step2Form.confirmPassword"
                  type="password"
                  class="form-input"
                  placeholder="请再次输入新密码"
                  autocomplete="new-password"
                  maxlength="20"
                />
              </div>
            </div>

            <button type="submit" class="btn btn-primary submit-btn">重置密码</button>
          </form>

          <!-- 步骤3：完成 -->
          <div v-else class="form-step active">
            <div class="success-icon">✓</div>
            <div class="success-text">
              <h3>密码重置成功</h3>
              <p>请使用新密码登录</p>
            </div>
            <button type="button" class="btn btn-primary submit-btn" @click="goLogin">
              立即登录
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.reset-page {
  min-height: 100vh;
  display: flex;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.reset-container {
  display: flex;
  width: 100%;
  min-height: 100vh;
}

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
}

.reset-section {
  width: 480px;
  background: white;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
}

.reset-box {
  width: 100%;
  max-width: 360px;
}

.reset-header {
  margin-bottom: 40px;
}

.reset-title {
  font-size: 28px;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.reset-subtitle {
  color: var(--text-secondary);
}

/* 步骤指示器 */
.steps {
  display: flex;
  justify-content: space-between;
  margin-bottom: 40px;
  position: relative;
}

.steps::before {
  content: '';
  position: absolute;
  top: 16px;
  left: 40px;
  right: 40px;
  height: 2px;
  background: var(--border-light);
}

.step {
  display: flex;
  flex-direction: column;
  align-items: center;
  position: relative;
  z-index: 1;
}

.step-number {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--bg-color);
  border: 2px solid var(--border-color);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
  transition: var(--transition);
}

.step.active .step-number {
  background: var(--primary-color);
  border-color: var(--primary-color);
  color: white;
}

.step.completed .step-number {
  background: var(--success-color);
  border-color: var(--success-color);
  color: white;
}

.step-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.step.active .step-label {
  color: var(--primary-color);
  font-weight: 500;
}

/* 表单步骤 */
.form-step {
  display: none;
}

.form-step.active {
  display: block;
  animation: fadeIn 0.3s ease;
}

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
  width: 100%;
  padding: 14px 16px 14px 44px;
  font-size: 14px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-md);
  transition: var(--transition);
  outline: none;
}

.form-input:focus {
  border-color: var(--primary-color);
  box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.1);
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
  padding: 14px 16px;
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

.submit-btn {
  width: 100%;
  padding: 14px;
  font-size: 16px;
  margin-bottom: 20px;
}

.back-link {
  text-align: center;
  color: var(--text-secondary);
}

.back-link a {
  color: var(--primary-color);
}

.success-icon {
  width: 80px;
  height: 80px;
  background: rgba(103, 194, 58, 0.1);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 40px;
  margin: 0 auto 24px;
  color: var(--success-color);
}

.success-text {
  text-align: center;
  margin-bottom: 32px;
}

.success-text h3 {
  font-size: 20px;
  margin-bottom: 8px;
}

.success-text p {
  color: var(--text-secondary);
}

@media (max-width: 900px) {
  .brand-section {
    display: none;
  }

  .reset-section {
    width: 100%;
  }
}
</style>
