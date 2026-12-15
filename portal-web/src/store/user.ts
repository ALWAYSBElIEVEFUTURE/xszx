import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { clearTokens, getAccessToken, getRefreshToken, saveTokens } from '@/utils/token'
import { MOCK_ENABLED } from '@/config/mock'
import { MockData } from '@/mock/data'

const MOCK_LOGGED_KEY = 'yszx_portal_mock_logged_in'

/** 学员端登录态与用户信息 */
export const useUserStore = defineStore('user', () => {
  const accessToken = ref(getAccessToken())
  const refreshToken = ref(getRefreshToken())
  const mockLoggedIn = ref(MOCK_ENABLED && sessionStorage.getItem(MOCK_LOGGED_KEY) !== '0')
  const profile = ref<Record<string, any> | null>(MOCK_ENABLED ? MockData.userInfo : null)

  const isLoggedIn = computed(() =>
    MOCK_ENABLED ? mockLoggedIn.value : Boolean(accessToken.value)
  )

  function setTokens(access: string, refresh: string) {
    accessToken.value = access
    refreshToken.value = refresh
    saveTokens(access, refresh)
  }

  /** Mock 模式下的模拟登录（真实认证接入后由 auth API 替换） */
  function mockLogin(account?: string) {
    setTokens('mock-access-token', 'mock-refresh-token')
    mockLoggedIn.value = true
    sessionStorage.setItem(MOCK_LOGGED_KEY, '1')
    profile.value = { ...MockData.userInfo, username: account || MockData.userInfo.username }
  }

  function clearSession() {
    accessToken.value = ''
    refreshToken.value = ''
    profile.value = null
    clearTokens()
    if (MOCK_ENABLED) {
      mockLoggedIn.value = false
      sessionStorage.setItem(MOCK_LOGGED_KEY, '0')
    }
  }

  return { accessToken, refreshToken, profile, isLoggedIn, setTokens, mockLogin, clearSession }
})
