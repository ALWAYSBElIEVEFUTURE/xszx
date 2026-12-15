import { onBeforeUnmount, ref, type Ref } from 'vue'

/** 认证页 Mock 公共规则与交互辅助（对齐 docs/design/04.API接口设计.md §4.1） */
export const MOBILE_PATTERN = /^1[3-9]\d{9}$/
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
export const PASSWORD_MIN_LENGTH = 6
export const PASSWORD_MAX_LENGTH = 20

/** 开发态模拟通道：固定验证码，发送后通过提示回显 */
export const MOCK_SMS_CODE = '123456'
export const SMS_COOLDOWN_SECONDS = 60
export const SMS_DAILY_LIMIT = 10

export type SmsCodeType = 'register' | 'login' | 'reset'

export interface SmsSendResult {
  ok: boolean
  message: string
  devCode?: string
}

function formatDay(date: Date): string {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function dailyCountKey(type: SmsCodeType, mobile: string): string {
  return `yszx_portal_mock_sms_${type}_${mobile}_${formatDay(new Date())}`
}

/**
 * Mock 发送验证码：校验手机号、每日上限（≤10 次/手机号），返回固定测试验证码。
 * 真实接口 P-A01 还会校验 60s 冷却，页面层通过倒计时按钮禁用配合。
 */
export function mockSendSms(mobile: string, type: SmsCodeType): SmsSendResult {
  const trimmedMobile = mobile.trim()
  if (!MOBILE_PATTERN.test(trimmedMobile)) {
    return { ok: false, message: '请输入正确的手机号' }
  }

  const key = dailyCountKey(type, trimmedMobile)
  let count = 0
  try {
    count = Number(localStorage.getItem(key) || '0') || 0
  } catch {
    count = 0
  }

  if (count >= SMS_DAILY_LIMIT) {
    return { ok: false, message: '今日获取次数已达上限' }
  }

  try {
    localStorage.setItem(key, String(count + 1))
  } catch {
    // 存储不可用时不影响 Mock 演示
  }

  return {
    ok: true,
    message: `验证码已发送（测试验证码：${MOCK_SMS_CODE}）`,
    devCode: MOCK_SMS_CODE
  }
}

export interface MockCodeVerifier {
  /** 校验验证码：连续失败 5 次后当前验证码失效，需重新获取 */
  verify: (code: string) => { ok: boolean; message: string }
  reset: () => void
}

export function createMockCodeVerifier(): MockCodeVerifier {
  let failures = 0
  let invalid = false

  return {
    verify(code: string) {
      if (invalid) {
        return { ok: false, message: '验证码已失效，请重新获取' }
      }
      if (code.trim() === MOCK_SMS_CODE) {
        failures = 0
        return { ok: true, message: '' }
      }
      failures += 1
      if (failures >= 5) {
        invalid = true
        return { ok: false, message: '验证码错误次数过多，请重新获取' }
      }
      return { ok: false, message: '验证码错误或已失效' }
    },
    reset() {
      failures = 0
      invalid = false
    }
  }
}

export interface SmsCountdown {
  countdown: Ref<number>
  isCounting: Ref<boolean>
  start: () => void
  stop: () => void
}

/** 60s 获取验证码倒计时（原型交互口径） */
export function useSmsCountdown(totalSeconds = SMS_COOLDOWN_SECONDS): SmsCountdown {
  const countdown = ref(0)
  const isCounting = ref(false)
  let timer: ReturnType<typeof setInterval> | null = null

  function stop() {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
    isCounting.value = false
    countdown.value = 0
  }

  function start() {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
    countdown.value = totalSeconds
    isCounting.value = true
    timer = setInterval(() => {
      countdown.value -= 1
      if (countdown.value <= 0) {
        stop()
      }
    }, 1000)
  }

  onBeforeUnmount(stop)

  return { countdown, isCounting, start, stop }
}
