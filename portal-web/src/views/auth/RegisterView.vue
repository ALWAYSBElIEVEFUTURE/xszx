<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/store/user'
import { portalApi } from '@/api/portal'
import {
  MOBILE_PATTERN,
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
  useSmsCountdown
} from '@/mock/auth'

const router = useRouter()
const userStore = useUserStore()

const form = reactive({
  mobile: '',
  code: '',
  password: '',
  confirmPassword: '',
  agree: false
})

const codeSent = ref(false)
const submitting = ref(false)
const { countdown, isCounting, start: startCountdown } = useSmsCountdown()

// 注册为单页表单，左侧步骤条仅作文案引导（仅第 1 步激活）
const registerSteps = [
  { title: '创建账号', desc: '填写手机号，设置密码' },
  { title: '完善信息', desc: '选择技术方向，定制学习计划' },
  { title: '开始训练', desc: '刷题练习，AI模拟面试' }
]

let redirectTimer: ReturnType<typeof setTimeout> | null = null

onBeforeUnmount(() => {
  if (redirectTimer) {
    clearTimeout(redirectTimer)
    redirectTimer = null
  }
})

// 密码强度：长度 ≥6、含大小写字母、含数字与特殊字符，逐项加分
const passwordStrength = computed(() => {
  const password = form.password
  if (!password) return 0
  let strength = 0
  if (password.length >= 6) strength++
  if (/[a-z]/.test(password) && /[A-Z]/.test(password)) strength++
  if (/[0-9]/.test(password) && /[^a-zA-Z0-9]/.test(password)) strength++
  return strength
})

function strengthBarClass(index: number): string {
  const strength = passwordStrength.value
  if (strength <= 0 || index >= strength) return ''
  if (strength === 1) return 'active'
  if (strength === 2) return 'medium'
  return 'strong'
}

async function handleSendCode() {
  const mobile = form.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  try {
    const result = await portalApi.sendSmsCode(mobile, 'register')
    codeSent.value = true
    startCountdown()
    ElMessage.success(result.devCode
      ? `验证码已发送（开发环境验证码：${result.devCode}）`
      : '验证码已发送')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleSubmit() {
  if (submitting.value) return

  const mobile = form.mobile.trim()
  if (!MOBILE_PATTERN.test(mobile)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }

  const code = form.code.trim()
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
  const password = form.password
  if (!password) {
    ElMessage.warning('请设置密码')
    return
  }
  if (password.length < PASSWORD_MIN_LENGTH || password.length > PASSWORD_MAX_LENGTH) {
    ElMessage.warning(`密码长度为${PASSWORD_MIN_LENGTH}-${PASSWORD_MAX_LENGTH}位`)
    return
  }

  if (!form.confirmPassword) {
    ElMessage.warning('请再次输入密码')
    return
  }
  if (password !== form.confirmPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }

  if (!form.agree) {
    ElMessage.warning('请先同意用户协议')
    return
  }

  submitting.value = true
  try {
    await userStore.register(mobile, code, password)
    ElMessage.success({ message: '注册成功，正在进入首页...', duration: 1500 })
    redirectTimer = setTimeout(() => {
      router.push('/')
    }, 600)
  } catch {
    submitting.value = false
  }
}

function handleAgreementClick() {
  ElMessage.info('暂未开放')
}
</script>

<template>
  <div class="register-page">
    <div class="register-container">
      <!-- 左侧品牌 -->
      <div class="brand-section">
        <div class="brand-logo">
          <span class="brand-mark" aria-hidden="true"></span>
        </div>
        <h1 class="brand-title">云枢智学</h1>
        <p class="brand-subtitle">加入我们，开启面试训练之旅</p>

        <div class="register-steps">
          <div
            v-for="(step, index) in registerSteps"
            :key="step.title"
            class="step-item"
            :class="{ active: index === 0 }"
          >
            <div class="step-number">{{ index + 1 }}</div>
            <div class="step-text">
              <h4>{{ step.title }}</h4>
              <p>{{ step.desc }}</p>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧注册 -->
      <div class="register-section">
        <div class="register-box">
          <div class="register-header">
            <h2 class="register-title">创建新账号</h2>
            <p class="register-subtitle">注册即可获得AI面试训练资格</p>
          </div>

          <form @submit.prevent="handleSubmit">
            <div class="form-group">
              <label for="register-mobile">手机号</label>
              <div class="input-wrapper">
                <span class="input-icon">📱</span>
                <input
                  id="register-mobile"
                  v-model="form.mobile"
                  type="tel"
                  class="form-input"
                  placeholder="请输入手机号"
                  autocomplete="tel"
                  maxlength="11"
                />
              </div>
            </div>

            <div class="form-group">
              <label for="register-code">验证码</label>
              <div class="phone-input">
                <div class="input-wrapper" style="flex: 1">
                  <span class="input-icon">🔐</span>
                  <input
                    id="register-code"
                    v-model="form.code"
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

            <div class="form-group">
              <label for="register-password">设置密码</label>
              <div class="input-wrapper">
                <span class="input-icon">🔒</span>
                <input
                  id="register-password"
                  v-model="form.password"
                  type="password"
                  class="form-input"
                  placeholder="请设置密码（6-20位）"
                  autocomplete="new-password"
                  maxlength="20"
                />
              </div>
              <div class="password-strength">
                <div
                  v-for="index in 3"
                  :key="index"
                  class="strength-bar"
                  :class="strengthBarClass(index - 1)"
                ></div>
              </div>
            </div>

            <div class="form-group">
              <label for="register-confirm-password">确认密码</label>
              <div class="input-wrapper">
                <span class="input-icon">🔒</span>
                <input
                  id="register-confirm-password"
                  v-model="form.confirmPassword"
                  type="password"
                  class="form-input"
                  placeholder="请再次输入密码"
                  autocomplete="new-password"
                  maxlength="20"
                />
              </div>
            </div>

            <label class="agreement">
              <input v-model="form.agree" type="checkbox" />
              <span>
                我已阅读并同意
                <a href="#" @click.prevent="handleAgreementClick">《用户协议》</a>
                和
                <a href="#" @click.prevent="handleAgreementClick">《隐私政策》</a>
              </span>
            </label>

            <button type="submit" class="btn btn-primary register-btn">立即注册</button>
          </form>

          <p class="login-link">
            已有账号？<router-link to="/login">立即登录</router-link>
          </p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.register-page {
  min-height: 100vh;
  display: flex;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.register-container {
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

.register-steps {
  display: flex;
  flex-direction: column;
  gap: 24px;
  max-width: 300px;
}

.step-item {
  display: flex;
  align-items: center;
  gap: 16px;
  opacity: 0.7;
}

.step-item.active {
  opacity: 1;
}

.step-number {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  font-weight: 600;
  flex-shrink: 0;
}

.step-item.active .step-number {
  background: white;
  color: #667eea;
}

.step-text h4 {
  font-size: 16px;
  margin-bottom: 4px;
}

.step-text p {
  font-size: 13px;
  opacity: 0.8;
}

/* 右侧注册表单 */
.register-section {
  width: 520px;
  background: white;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
}

.register-box {
  width: 100%;
  max-width: 400px;
}

.register-header {
  margin-bottom: 32px;
}

.register-title {
  font-size: 28px;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.register-subtitle {
  color: var(--text-secondary);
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

.password-strength {
  display: flex;
  gap: 4px;
  margin-top: 8px;
}

.strength-bar {
  flex: 1;
  height: 4px;
  background: var(--border-light);
  border-radius: 2px;
  transition: var(--transition);
}

.strength-bar.active {
  background: var(--danger-color);
}

.strength-bar.medium {
  background: var(--warning-color);
}

.strength-bar.strong {
  background: var(--success-color);
}

.agreement {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 24px;
  font-size: 13px;
  color: var(--text-secondary);
}

.agreement input {
  margin-top: 3px;
}

.agreement a {
  color: var(--primary-color);
}

.register-btn {
  width: 100%;
  padding: 14px;
  font-size: 16px;
  margin-bottom: 20px;
}

.login-link {
  text-align: center;
  color: var(--text-secondary);
}

.login-link a {
  color: var(--primary-color);
  font-weight: 500;
}

/* 响应式 */
@media (max-width: 900px) {
  .brand-section {
    display: none;
  }

  .register-section {
    width: 100%;
  }
}
</style>
