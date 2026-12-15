import { ref } from 'vue'
import { defineStore } from 'pinia'

export interface SiteSettings {
  siteName: string
  siteDescription: string | null
  logoUrl: string | null
  defaultAvatar: string | null
}

/** 学员端站点配置（来自后台系统设置 P-S01），失败时保持默认品牌 */
export const useSiteStore = defineStore('site', () => {
  const siteName = ref('云枢智学')
  const siteDescription = ref<string | null>(null)
  const logoUrl = ref<string | null>(null)
  const defaultAvatar = ref<string | null>(null)
  const loaded = ref(false)

  function apply(data: Partial<SiteSettings>) {
    siteName.value = data.siteName || '云枢智学'
    siteDescription.value = data.siteDescription ?? null
    logoUrl.value = data.logoUrl || null
    defaultAvatar.value = data.defaultAvatar ?? null
    loaded.value = true
  }

  async function load(force = false) {
    if (loaded.value && !force) return
    try {
      const base = import.meta.env.VITE_API_BASE_URL || '/api'
      const response = await fetch(`${base}/portal/v1/settings`)
      if (!response.ok) return
      const body = await response.json()
      if (body && body.code === 0 && body.data) {
        apply(body.data)
      }
    } catch {
      // 站点配置加载失败时使用内置默认品牌，不阻塞页面
    }
  }

  return { siteName, siteDescription, logoUrl, defaultAvatar, loaded, apply, load }
})
