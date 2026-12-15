import type { Directive } from 'vue'
import { usePermissionStore } from '@/store/permission'

/**
 * 按钮级权限指令：v-permission="'subject:add'"。
 * 仅控制前端展示，真正的接口权限校验由后端执行。
 */
export const permission: Directive<HTMLElement, string> = {
  mounted(el, binding) {
    const code = binding.value
    if (!code) return
    const permissionStore = usePermissionStore()
    if (!permissionStore.hasPermission(code)) {
      el.parentNode?.removeChild(el)
    }
  }
}
