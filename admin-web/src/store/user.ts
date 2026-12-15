import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { clearTokens, getAccessToken, getRefreshToken, saveTokens } from '@/utils/token'
import type { AdminProfile } from '@/api/auth'

/** 管理端登录态与管理员信息 */
export const useUserStore = defineStore('user', () => {
  const accessToken = ref(getAccessToken())
  const refreshToken = ref(getRefreshToken())
  const profile = ref<AdminProfile | null>(null)

  const isLoggedIn = computed(() => Boolean(accessToken.value))

  function setTokens(access: string, refresh: string) {
    accessToken.value = access
    refreshToken.value = refresh
    saveTokens(access, refresh)
  }

  function setProfile(value: AdminProfile | null) {
    profile.value = value
  }

  function clearSession() {
    accessToken.value = ''
    refreshToken.value = ''
    profile.value = null
    clearTokens()
  }

  return { accessToken, refreshToken, profile, isLoggedIn, setTokens, setProfile, clearSession }
})
