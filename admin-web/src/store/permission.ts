import { ref } from 'vue'
import { defineStore } from 'pinia'

/** 管理端菜单与操作权限码集合（由 /auth/profile 装载） */
export const usePermissionStore = defineStore('permission', () => {
  const permissionCodes = ref<string[]>([])
  const loaded = ref(false)

  function setPermissions(codes: string[]) {
    permissionCodes.value = codes
    loaded.value = true
  }

  function clearPermissions() {
    permissionCodes.value = []
    loaded.value = false
  }

  function hasPermission(code: string): boolean {
    return permissionCodes.value.includes(code)
  }

  return { permissionCodes, loaded, setPermissions, clearPermissions, hasPermission }
})
