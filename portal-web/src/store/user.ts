import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { clearTokens, getAccessToken, getRefreshToken, saveTokens } from '@/utils/token'
import { portalApi, type PortalProfile } from '@/api/portal'

function mapProfile(profile: PortalProfile): Record<string, any> {
  return {
    id: profile.id,
    username: profile.nickname,
    nickname: profile.nickname,
    phone: profile.mobile,
    mobile: profile.mobile,
    email: profile.email || '',
    gender: profile.gender,
    preferredSubjectId: profile.preferredSubjectId,
    avatar: profile.avatar || '',
    guideFinished: profile.guideFinished,
    stats: profile.stats,
    study: profile.study
  }
}

/** 学员端登录态与用户信息（全部来自后端接口） */
export const useUserStore = defineStore('user', () => {
  const accessToken = ref(getAccessToken())
  const refreshToken = ref(getRefreshToken())
  const profile = ref<Record<string, any> | null>(null)

  const isLoggedIn = computed(() => Boolean(accessToken.value))

  function setTokens(access: string, refresh: string) {
    accessToken.value = access
    refreshToken.value = refresh
    saveTokens(access, refresh)
  }

  function applyProfile(profileData: PortalProfile) {
    profile.value = mapProfile(profileData)
    return profile.value
  }

  async function loadProfile(force = false) {
    if (!accessToken.value) {
      profile.value = null
      return null
    }
    if (profile.value && !force) return profile.value
    const data = await portalApi.getProfile()
    return applyProfile(data)
  }

  async function loginWithPassword(account: string, password: string) {
    const tokens = await portalApi.loginByPassword(account, password)
    setTokens(tokens.accessToken, tokens.refreshToken)
    await loadProfile(true)
  }

  async function loginWithSms(mobile: string, code: string) {
    const tokens = await portalApi.loginBySms(mobile, code)
    setTokens(tokens.accessToken, tokens.refreshToken)
    await loadProfile(true)
  }

  async function register(mobile: string, code: string, password: string) {
    const tokens = await portalApi.register(mobile, code, password)
    setTokens(tokens.accessToken, tokens.refreshToken)
    await loadProfile(true)
  }

  function clearSession() {
    accessToken.value = ''
    refreshToken.value = ''
    profile.value = null
    clearTokens()
  }

  async function logout() {
    try {
      await portalApi.logout()
    } catch {
      // 登出接口幂等，失败时本地仍清理登录态
    }
    clearSession()
  }

  return {
    accessToken,
    refreshToken,
    profile,
    isLoggedIn,
    setTokens,
    applyProfile,
    loadProfile,
    loginWithPassword,
    loginWithSms,
    register,
    clearSession,
    logout
  }
})
