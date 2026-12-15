import { ref } from 'vue'
import { defineStore } from 'pinia'
import { settingsApi, type SystemSetting } from '@/api/settings'

/** 平台基本信息（系统设置）：登录后加载，供侧边栏 Logo/名称等全局展示实时同步 */
export const useSettingsStore = defineStore('settings', () => {
  const siteName = ref('云枢智学')
  const siteDescription = ref<string | null>(null)
  const logoUrl = ref<string | null>(null)
  const defaultAvatar = ref<string | null>(null)
  const loaded = ref(false)

  function apply(setting: SystemSetting) {
    siteName.value = setting.siteName || '云枢智学'
    siteDescription.value = setting.siteDescription ?? null
    logoUrl.value = setting.logoUrl || null
    defaultAvatar.value = setting.defaultAvatar || null
    loaded.value = true
  }

  async function load(force = false) {
    if (loaded.value && !force) return
    try {
      apply(await settingsApi.get())
    } catch {
      // 加载失败时保持默认品牌，不阻塞后台主流程
    }
  }

  function reset() {
    siteName.value = '云枢智学'
    siteDescription.value = null
    logoUrl.value = null
    defaultAvatar.value = null
    loaded.value = false
  }

  return { siteName, siteDescription, logoUrl, defaultAvatar, loaded, apply, load, reset }
})
