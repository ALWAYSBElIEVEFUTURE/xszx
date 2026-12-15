<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch, watchEffect } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  usersApi,
  type CreateUserPayload,
  type RoleOption,
  type UpdateUserPayload,
  type UserDetail,
  type UserListItem,
  type UserRecentOperation,
  type UserStatus
} from '@/api/users'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'
import { useSettingsStore } from '@/store/settings'
import PaginationJump from '@/components/PaginationJump.vue'

const PAGE_SIZE = 10
const MOBILE_PATTERN = /^1[3-9]\d{9}$/
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const userStore = useUserStore()
const permissionStore = usePermissionStore()
const settingsStore = useSettingsStore()

// ============================
// 列表与筛选
// ============================
const loading = ref(false)
const users = ref<UserListItem[]>([])
const rowAvatarErrors = ref<Set<number>>(new Set())

function markRowAvatarError(id: number) {
  const next = new Set(rowAvatarErrors.value)
  next.add(id)
  rowAvatarErrors.value = next
}

// 顶栏更换/恢复当前管理员头像后，列表中对应用户头像实时同步
watch(
  () => [userStore.profile?.avatar, settingsStore.defaultAvatar] as const,
  () => {
    const profile = userStore.profile
    if (!profile) return
    const target = users.value.find((item) => item.id === profile.id)
    if (!target) return
    target.avatarUrl = profile.avatar || settingsStore.defaultAvatar || null
    if (rowAvatarErrors.value.has(target.id)) {
      const next = new Set(rowAvatarErrors.value)
      next.delete(target.id)
      rowAvatarErrors.value = next
    }
  }
)
const total = ref(0)
const currentPage = ref(1)
const roleOptions = ref<RoleOption[]>([])

const filters = reactive<{
  keyword: string
  roleId: number | ''
  status: UserStatus | ''
}>({
  keyword: '',
  roleId: '',
  status: ''
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

let listRequestId = 0

async function loadUsers() {
  const requestId = ++listRequestId
  loading.value = true
  try {
    const result = await usersApi.list({
      keyword: filters.keyword.trim() || undefined,
      roleId: filters.roleId === '' ? undefined : filters.roleId,
      status: filters.status === '' ? undefined : filters.status,
      page: currentPage.value,
      pageSize: PAGE_SIZE
    })
    if (requestId !== listRequestId) return
    users.value = result.list || []
    total.value = result.total || 0
    const maxPage = Math.max(1, Math.ceil(total.value / PAGE_SIZE))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadUsers()
    }
  } catch {
    if (requestId !== listRequestId) return
    users.value = []
    total.value = 0
  } finally {
    if (requestId === listRequestId) {
      loading.value = false
    }
  }
}

async function loadRoleOptions() {
  try {
    roleOptions.value = await usersApi.roleOptions()
  } catch {
    roleOptions.value = []
  }
}

let keywordTimer: ReturnType<typeof setTimeout> | null = null

function handleKeywordInput() {
  if (keywordTimer) clearTimeout(keywordTimer)
  keywordTimer = setTimeout(() => {
    applyFilters()
  }, 300)
}

function handleKeywordEnter() {
  applyFilters()
}

/** 筛选条件变化：重置到第 1 页并清空选择，避免对不可见数据执行批量操作 */
function applyFilters() {
  if (keywordTimer) {
    clearTimeout(keywordTimer)
    keywordTimer = null
  }
  clearSelection()
  currentPage.value = 1
  loadUsers()
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
  loadUsers()
}

const paginationItems = computed<Array<number | '...'>>(() => {
  const pages = totalPages.value
  if (pages <= 1) return [1]
  const items: Array<number | '...'> = []
  const maxVisible = 5
  const half = Math.floor(maxVisible / 2)
  let startPage = Math.max(1, currentPage.value - half)
  let endPage = Math.min(pages, startPage + maxVisible - 1)
  if (endPage - startPage + 1 < maxVisible) {
    startPage = Math.max(1, endPage - maxVisible + 1)
  }
  if (startPage > 1) {
    items.push(1)
    if (startPage > 2) items.push('...')
  }
  for (let i = startPage; i <= endPage; i++) {
    items.push(i)
  }
  if (endPage < pages) {
    if (endPage < pages - 1) items.push('...')
    items.push(pages)
  }
  return items
})

// ============================
// 权限与账号保护
// ============================
function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canAdd = computed(() => hasPermission('user:add'))
const canEdit = computed(() => hasPermission('user:edit'))
const canDisable = computed(() => hasPermission('user:disable'))

function isBuiltinUser(user: { isBuiltin: number }): boolean {
  return user.isBuiltin === 1
}

function isSelf(user: { id: number }): boolean {
  const currentId = userStore.profile?.id
  return currentId !== undefined && currentId !== null && user.id === currentId
}

function isProtectedFromDisable(user: UserListItem): boolean {
  return isBuiltinUser(user) || isSelf(user)
}

function isProtectedFromDelete(user: UserListItem): boolean {
  return isBuiltinUser(user) || isSelf(user)
}

function isRowSelectable(user: UserListItem): boolean {
  return !isBuiltinUser(user) && !isSelf(user)
}

function toggleDisabledReason(user: UserListItem): string {
  if (isSelf(user) && isBuiltinUser(user)) return '内置超级管理员（当前登录账号）不可禁用'
  if (isSelf(user)) return '不能禁用当前登录账号'
  if (isBuiltinUser(user)) return '内置超级管理员不可禁用'
  return ''
}

function deleteDisabledReason(user: UserListItem): string {
  if (isSelf(user) && isBuiltinUser(user)) return '内置超级管理员（当前登录账号）不可删除'
  if (isSelf(user)) return '不能删除当前登录账号'
  if (isBuiltinUser(user)) return '内置超级管理员不可删除'
  return ''
}

function protectedSelectReason(user: UserListItem): string {
  if (isSelf(user) && isBuiltinUser(user)) return '当前登录账号为内置超级管理员，不可批量操作'
  if (isSelf(user)) return '当前登录账号不可批量操作'
  if (isBuiltinUser(user)) return '内置超级管理员不可批量操作'
  return ''
}

// ============================
// 选择状态（跨页保留）
// ============================
const selectedMap = ref(new Map<number, string>())
const selectAllCheckbox = ref<HTMLInputElement | null>(null)

const selectedCount = computed(() => selectedMap.value.size)
const pageSelectableUsers = computed(() => users.value.filter(isRowSelectable))
const allPageSelected = computed(
  () =>
    pageSelectableUsers.value.length > 0 &&
    pageSelectableUsers.value.every((user) => selectedMap.value.has(user.id))
)
const somePageSelected = computed(() =>
  pageSelectableUsers.value.some((user) => selectedMap.value.has(user.id))
)

watchEffect(() => {
  if (selectAllCheckbox.value) {
    selectAllCheckbox.value.indeterminate = somePageSelected.value && !allPageSelected.value
  }
})

function toggleRowSelection(user: UserListItem, event: Event) {
  const input = event.target as HTMLInputElement
  if (!isRowSelectable(user)) {
    input.checked = selectedMap.value.has(user.id)
    return
  }
  if (input.checked) {
    selectedMap.value.set(user.id, user.username)
  } else {
    selectedMap.value.delete(user.id)
  }
}

function toggleSelectAll(event: Event) {
  const checked = (event.target as HTMLInputElement).checked
  for (const user of pageSelectableUsers.value) {
    if (checked) {
      selectedMap.value.set(user.id, user.username)
    } else {
      selectedMap.value.delete(user.id)
    }
  }
}

function clearSelection() {
  selectedMap.value.clear()
}

function selectedNamesSummary(): string {
  const names = Array.from(selectedMap.value.values())
  const shown = names.slice(0, 5).join('、')
  return names.length > 5 ? `${shown} 等 ${names.length} 个用户` : shown
}

// ============================
// 展示辅助
// ============================
const avatarColors = [
  'linear-gradient(135deg, #667eea, #764ba2)',
  'linear-gradient(135deg, #43e97b, #38f9d7)',
  'linear-gradient(135deg, #fa709a, #fee140)',
  'linear-gradient(135deg, #4facfe, #00f2fe)',
  'linear-gradient(135deg, #f093fb, #f5576c)',
  'linear-gradient(135deg, #4bc0c8, #c779d0)'
]

function getAvatarColor(id: number): string {
  const index = Math.abs(id) % avatarColors.length
  return avatarColors[index]
}

function avatarStyle(id: number): Record<string, string> {
  return { background: getAvatarColor(id) }
}

function getFirstChar(name: string | null | undefined): string {
  return name ? name.charAt(0).toUpperCase() : '?'
}

function statusLabel(status: UserStatus): string {
  return status === 1 ? '已启用' : '已禁用'
}

function statusClass(status: UserStatus): string {
  return status === 1 ? 'active' : 'disabled'
}

function roleBadgeClass(roleCode: string | null | undefined): string {
  switch (roleCode) {
    case 'super_admin':
      return 'badge-danger'
    case 'content_reviewer':
      return 'badge-primary'
    case 'operator':
      return 'badge-success'
    default:
      return 'badge-warning'
  }
}

/** 后端时间字段为 UTC LocalDateTime 字符串，按 UTC 解析后转本地时间展示 */
function formatDateTime(utcTime: string | null | undefined): string {
  if (!utcTime) return '-'
  let normalized = utcTime.trim()
  if (!/[zZ]$|[+-]\d{2}:?\d{2}$/.test(normalized)) {
    normalized = `${normalized.replace(' ', 'T')}Z`
  }
  const date = new Date(normalized)
  if (Number.isNaN(date.getTime())) return utcTime
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function recentOperationTarget(operation: UserRecentOperation): string {
  if (operation.targetType && operation.targetName) {
    return `${operation.targetType} · ${operation.targetName}`
  }
  return operation.targetName || operation.targetType || ''
}

// ============================
// 新增 / 编辑弹窗
// ============================
type FormMode = 'create' | 'edit'

interface UserFormState {
  username: string
  mobile: string
  email: string
  roleId: number | ''
  password: string
  status: UserStatus
}

const formVisible = ref(false)
const formMode = ref<FormMode>('create')
const editingUser = ref<UserListItem | null>(null)
const formSubmitting = ref(false)
const formError = ref('')
const formErrors = reactive<Record<string, string>>({})

const userForm = reactive<UserFormState>({
  username: '',
  mobile: '',
  email: '',
  roleId: '',
  password: '',
  status: 1
})

const isEditMode = computed(() => formMode.value === 'edit')
const editingRoleLocked = computed(
  () => isEditMode.value && editingUser.value !== null && isBuiltinUser(editingUser.value)
)
const editingStatusLocked = computed(() => {
  if (!isEditMode.value || !editingUser.value) return false
  return isBuiltinUser(editingUser.value) || isSelf(editingUser.value)
})
const editingStatusLockHint = computed(() => {
  if (!editingUser.value) return ''
  if (isBuiltinUser(editingUser.value)) return '内置超级管理员不可禁用'
  if (isSelf(editingUser.value)) return '当前登录账号不可禁用'
  return ''
})

function clearFormErrors() {
  Object.keys(formErrors).forEach((key) => {
    delete formErrors[key]
  })
}

function clearFieldError(field: string) {
  if (formErrors[field]) {
    delete formErrors[field]
  }
}

function resetUserForm() {
  userForm.username = ''
  userForm.mobile = ''
  userForm.email = ''
  userForm.roleId = ''
  userForm.password = ''
  userForm.status = 1
}

function openCreateModal() {
  if (!canAdd.value) return
  formMode.value = 'create'
  editingUser.value = null
  resetUserForm()
  clearFormErrors()
  formError.value = ''
  formVisible.value = true
}

function openEditModal(user: UserListItem) {
  if (!canEdit.value) return
  formMode.value = 'edit'
  editingUser.value = { ...user }
  userForm.username = user.username
  userForm.mobile = user.mobile || ''
  userForm.email = user.email || ''
  userForm.roleId = user.roleId
  userForm.password = ''
  userForm.status = isBuiltinUser(user) ? 1 : user.status
  clearFormErrors()
  formError.value = ''
  formVisible.value = true
}

function closeFormModal() {
  if (formSubmitting.value) return
  formVisible.value = false
}

function handleStatusToggle(event: Event) {
  const input = event.target as HTMLInputElement
  if (editingStatusLocked.value) {
    input.checked = userForm.status === 1
    return
  }
  userForm.status = input.checked ? 1 : 0
}

function validateUserForm(): boolean {
  clearFormErrors()
  const errors: Record<string, string> = {}
  const username = userForm.username.trim()
  const mobile = userForm.mobile.trim()
  const email = userForm.email.trim()

  if (!username) {
    errors.username = '请输入用户名'
  } else if (username.length > 50) {
    errors.username = '用户名不能超过50个字符'
  }

  if (!mobile) {
    errors.mobile = '请输入手机号'
  } else if (!MOBILE_PATTERN.test(mobile)) {
    errors.mobile = '手机号格式不正确'
  }

  if (email) {
    if (email.length > 100) {
      errors.email = '邮箱不能超过100个字符'
    } else if (!EMAIL_PATTERN.test(email)) {
      errors.email = '邮箱格式不正确'
    }
  }

  if (userForm.roleId === '') {
    errors.roleId = '请选择角色'
  }

  if (!isEditMode.value) {
    if (!userForm.password) {
      errors.password = '请输入密码'
    } else if (userForm.password.length < 6 || userForm.password.length > 20) {
      errors.password = '密码长度为6-20位'
    }
  } else if (
    userForm.password &&
    (userForm.password.length < 6 || userForm.password.length > 20)
  ) {
    errors.password = '新密码长度为6-20位，留空则不修改'
  }

  if (userForm.status !== 0 && userForm.status !== 1) {
    errors.status = '状态取值不合法'
  }

  Object.assign(formErrors, errors)
  return Object.keys(errors).length === 0
}

function applyServerFieldErrors(error: unknown) {
  if (!(error instanceof ApiError) || !error.fieldErrors) return
  for (const item of error.fieldErrors) {
    const key = item.field === 'newPassword' ? 'password' : item.field
    if (
      key === 'username' ||
      key === 'mobile' ||
      key === 'email' ||
      key === 'roleId' ||
      key === 'password' ||
      key === 'status'
    ) {
      if (!formErrors[key]) {
        formErrors[key] = item.reason
      }
    }
  }
}

async function submitUserForm() {
  if (formSubmitting.value) return
  formError.value = ''
  if (!validateUserForm()) return

  formSubmitting.value = true
  const username = userForm.username.trim()
  const mobile = userForm.mobile.trim()
  const email = userForm.email.trim() || null
  const roleId = userForm.roleId as number

  try {
    if (formMode.value === 'create') {
      const payload: CreateUserPayload = {
        username,
        mobile,
        email,
        roleId,
        password: userForm.password,
        status: userForm.status
      }
      await usersApi.create(payload)
      ElMessage.success('用户添加成功')
      currentPage.value = 1
    } else if (editingUser.value) {
      const payload: UpdateUserPayload = {
        username,
        mobile,
        email,
        roleId,
        status: userForm.status
      }
      if (userForm.password) {
        payload.newPassword = userForm.password
      }
      await usersApi.update(editingUser.value.id, payload)
      // 修改当前登录账号自身用户名时同步顶栏展示
      if (isSelf(editingUser.value) && userStore.profile) {
        userStore.setProfile({ ...userStore.profile, account: username })
      }
      ElMessage.success('用户信息已更新')
    }
    formVisible.value = false
    clearSelection()
    await loadUsers()
  } catch (error) {
    applyServerFieldErrors(error)
    formError.value = error instanceof Error ? error.message : '提交失败，请稍后重试'
  } finally {
    formSubmitting.value = false
  }
}

// ============================
// 详情弹窗
// ============================
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<UserDetail | null>(null)
const detailError = ref('')
const detailAvatarError = ref(false)

async function openDetail(user: UserListItem) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  detailError.value = ''
  detailAvatarError.value = false
  try {
    detail.value = await usersApi.detail(user.id)
  } catch (error) {
    detailError.value = error instanceof Error ? error.message : '加载用户详情失败'
  } finally {
    detailLoading.value = false
  }
}

function closeDetail() {
  detailVisible.value = false
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
}

// ============================
// 启用 / 禁用 / 删除 / 重置密码
// ============================
const togglingId = ref<number | null>(null)
const deletingId = ref<number | null>(null)
const resettingId = ref<number | null>(null)
const batchOperating = ref(false)

async function handleToggleStatus(user: UserListItem) {
  if (isProtectedFromDisable(user) || togglingId.value !== null) return
  const newStatus: UserStatus = user.status === 1 ? 0 : 1
  const actionLabel = newStatus === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(
      `确认${actionLabel}用户「${user.username}」吗？`,
      `${actionLabel}用户`,
      {
        confirmButtonText: `确定${actionLabel}`,
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  togglingId.value = user.id
  try {
    await usersApi.update(user.id, {
      username: user.username,
      mobile: user.mobile || '',
      email: user.email || null,
      roleId: user.roleId,
      status: newStatus
    })
    ElMessage.success(`用户已${actionLabel}`)
    await loadUsers()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    togglingId.value = null
  }
}

async function handleDeleteUser(user: UserListItem) {
  if (isProtectedFromDelete(user) || deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除用户「${user.username}」吗？此操作不可恢复！`,
      '删除用户',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  deletingId.value = user.id
  try {
    await usersApi.remove(user.id)
    ElMessage.success('用户已删除')
    selectedMap.value.delete(user.id)
    await loadUsers()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    deletingId.value = null
  }
}

const resetResult = ref<{ username: string; password: string } | null>(null)

async function handleResetPassword(user: UserListItem) {
  if (resettingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认重置用户「${user.username}」的密码吗？重置后将使用系统默认密码。`,
      '重置密码',
      {
        confirmButtonText: '确定重置',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  resettingId.value = user.id
  try {
    const result = await usersApi.resetPassword(user.id)
    resetResult.value = { username: user.username, password: result.defaultPassword }
    ElMessage.success('密码已重置')
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    resettingId.value = null
  }
}

function closeResetResult() {
  resetResult.value = null
}

async function copyResetPassword() {
  const password = resetResult.value?.password
  if (!password) return
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(password)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = password
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      const copied = document.execCommand('copy')
      document.body.removeChild(textarea)
      if (!copied) throw new Error('copy failed')
    }
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('复制失败，请手动复制密码')
  }
}

async function handleBatchStatus(status: UserStatus) {
  if (batchOperating.value) return
  if (selectedMap.value.size === 0) {
    ElMessage.warning('请先选择用户')
    return
  }
  const ids = Array.from(selectedMap.value.keys())
  const actionLabel = status === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(
      `确认${actionLabel}以下 ${ids.length} 个用户吗？名单：${selectedNamesSummary()}`,
      `批量${actionLabel}`,
      {
        confirmButtonText: `确定${actionLabel}`,
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  batchOperating.value = true
  try {
    await usersApi.batchStatus(ids, status)
    ElMessage.success(`已${actionLabel} ${ids.length} 个用户`)
    clearSelection()
    await loadUsers()
  } catch {
    // 错误提示由请求拦截器统一处理，保留选择便于重试
  } finally {
    batchOperating.value = false
  }
}

async function handleBatchDelete() {
  if (batchOperating.value) return
  if (selectedMap.value.size === 0) {
    ElMessage.warning('请先选择用户')
    return
  }
  const ids = Array.from(selectedMap.value.keys())
  try {
    await ElMessageBox.confirm(
      `确认删除以下 ${ids.length} 个用户吗？此操作不可恢复！名单：${selectedNamesSummary()}`,
      '批量删除',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  batchOperating.value = true
  try {
    await usersApi.batchRemove(ids)
    ElMessage.success(`已删除 ${ids.length} 个用户`)
    clearSelection()
    await loadUsers()
  } catch {
    // 错误提示由请求拦截器统一处理，保留选择便于重试
  } finally {
    batchOperating.value = false
  }
}

onMounted(() => {
  loadRoleOptions()
  loadUsers()
})

onBeforeUnmount(() => {
  if (keywordTimer) clearTimeout(keywordTimer)
})
</script>

<template>
  <div class="users-page">
    <div class="card">
      <div class="card-header">
        <div class="search-bar">
          <input
            v-model="filters.keyword"
            type="text"
            class="search-input"
            placeholder="搜索用户名/手机号..."
            @input="handleKeywordInput"
            @keyup.enter="handleKeywordEnter"
          />
          <select v-model="filters.roleId" class="filter-select" @change="applyFilters">
            <option value="">全部角色</option>
            <option v-for="role in roleOptions" :key="role.id" :value="role.id">
              {{ role.name }}
            </option>
          </select>
          <select v-model="filters.status" class="filter-select" @change="applyFilters">
            <option value="">全部状态</option>
            <option :value="1">已启用</option>
            <option :value="0">已禁用</option>
          </select>
        </div>
        <div class="header-actions">
          <button
            v-if="canEdit"
            class="btn btn-secondary btn-sm"
            type="button"
            :disabled="batchOperating"
            @click="handleBatchStatus(1)"
          >
            ✅ 批量启用
          </button>
          <button
            v-if="canEdit"
            class="btn btn-secondary btn-sm"
            type="button"
            :disabled="batchOperating"
            @click="handleBatchStatus(0)"
          >
            🚫 批量禁用
          </button>
          <button
            v-if="canDisable"
            class="btn btn-danger btn-sm"
            type="button"
            :disabled="batchOperating"
            @click="handleBatchDelete"
          >
            🗑️ 批量删除
          </button>
          <button v-if="canAdd" class="btn btn-primary" type="button" @click="openCreateModal">
            ➕ 新增用户
          </button>
        </div>
      </div>

      <div v-if="selectedCount > 0" class="batch-actions">
        <span>
          已选择 <span class="selected-count">{{ selectedCount }}</span> 项
        </span>
        <button class="btn btn-secondary btn-sm" type="button" @click="clearSelection">
          ✕ 取消选择
        </button>
      </div>

      <div class="table-wrapper">
        <table class="table">
          <thead>
            <tr>
              <th class="col-checkbox">
                <input
                  ref="selectAllCheckbox"
                  type="checkbox"
                  class="row-checkbox"
                  aria-label="全选当前页"
                  :checked="allPageSelected"
                  :disabled="loading || pageSelectableUsers.length === 0"
                  @change="toggleSelectAll"
                />
              </th>
              <th>用户</th>
              <th>手机号</th>
              <th>邮箱</th>
              <th>角色</th>
              <th>状态</th>
              <th>最后登录</th>
              <th>创建时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading">
              <td colspan="9">
                <div class="empty-state">
                  <p>加载中...</p>
                </div>
              </td>
            </tr>
            <tr v-else-if="users.length === 0">
              <td colspan="9">
                <div class="empty-state">
                  <div class="empty-icon">🔍</div>
                  <p>没有找到匹配的用户</p>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="user in users" :key="user.id">
                <td class="col-checkbox">
                  <span
                    class="checkbox-wrap"
                    :title="isRowSelectable(user) ? undefined : protectedSelectReason(user)"
                  >
                    <input
                      type="checkbox"
                      class="row-checkbox"
                      :checked="selectedMap.has(user.id)"
                      :disabled="!isRowSelectable(user)"
                      @change="toggleRowSelection(user, $event)"
                    />
                  </span>
                </td>
                <td>
                  <div class="user-cell" @click="openDetail(user)">
                    <div class="user-avatar" :style="avatarStyle(user.id)">
                      <img
                        v-if="user.avatarUrl && !rowAvatarErrors.has(user.id)"
                        :src="user.avatarUrl"
                        alt=""
                        @error="markRowAvatarError(user.id)"
                      />
                      <template v-else>{{ getFirstChar(user.username) }}</template>
                    </div>
                    <div class="user-info">
                      <h4>{{ user.username }}</h4>
                    </div>
                  </div>
                </td>
                <td>{{ user.mobile || '-' }}</td>
                <td>
                  <span class="email-text" :title="user.email || ''">{{ user.email || '-' }}</span>
                </td>
                <td>
                  <span class="badge" :class="roleBadgeClass(user.roleCode)">
                    {{ user.roleName || '-' }}
                  </span>
                </td>
                <td>
                  <span class="status-tag" :class="statusClass(user.status)">
                    {{ statusLabel(user.status) }}
                  </span>
                </td>
                <td class="time-cell">{{ formatDateTime(user.lastLoginAt) }}</td>
                <td class="time-cell">{{ formatDateTime(user.createdAt) }}</td>
                <td>
                  <div class="operation-btns">
                    <button
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openDetail(user)"
                    >
                      👁️ 查看详情
                    </button>
                    <button
                      v-if="canEdit"
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openEditModal(user)"
                    >
                      ✏️ 编辑
                    </button>
                    <span
                      v-if="canEdit"
                      class="action-tip"
                      :title="toggleDisabledReason(user) || undefined"
                    >
                      <button
                        class="btn btn-secondary btn-sm"
                        :class="user.status === 1 ? 'btn-toggle-disable' : 'btn-toggle-enable'"
                        type="button"
                        :disabled="isProtectedFromDisable(user) || togglingId === user.id"
                        @click="handleToggleStatus(user)"
                      >
                        {{ user.status === 1 ? '🚫 禁用' : '✅ 启用' }}
                      </button>
                    </span>
                    <button
                      v-if="canEdit"
                      class="btn btn-secondary btn-sm"
                      type="button"
                      :disabled="resettingId === user.id"
                      @click="handleResetPassword(user)"
                    >
                      {{ resettingId === user.id ? '⏳ 重置中...' : '🔑 重置密码' }}
                    </button>
                    <span
                      v-if="canDisable"
                      class="action-tip"
                      :title="deleteDisabledReason(user) || undefined"
                    >
                      <button
                        class="btn btn-danger btn-sm"
                        type="button"
                        :disabled="isProtectedFromDelete(user) || deletingId === user.id"
                        @click="handleDeleteUser(user)"
                      >
                        {{ deletingId === user.id ? '⏳ 删除中...' : '🗑️ 删除' }}
                      </button>
                    </span>
                  </div>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div class="pagination">
        <div class="pagination-info">
          共 {{ total }} 条记录，第 {{ currentPage }}/{{ totalPages }} 页
        </div>
        <div class="pagination-btns">
          <button
            class="page-btn"
            type="button"
            :disabled="currentPage <= 1"
            @click="goPage(currentPage - 1)"
          >
            ‹
          </button>
          <template v-for="(item, index) in paginationItems" :key="`${item}-${index}`">
            <span v-if="item === '...'" class="page-ellipsis">...</span>
            <button
              v-else
              class="page-btn"
              :class="{ active: item === currentPage }"
              type="button"
              @click="goPage(item)"
            >
              {{ item }}
            </button>
          </template>
          <button
            class="page-btn"
            type="button"
            :disabled="currentPage >= totalPages"
            @click="goPage(currentPage + 1)"
          >
            ›
          </button>
          <PaginationJump :current-page="currentPage" :total-pages="totalPages" @jump="goPage" />
        </div>
      </div>
    </div>

    <!-- 新增 / 编辑用户弹窗 -->
    <div v-if="formVisible" class="modal-overlay" @click.self="closeFormModal">
      <div class="modal modal-form">
        <div class="modal-header">
          <h3 class="modal-title">{{ isEditMode ? '编辑用户' : '新增用户' }}</h3>
          <button
            class="modal-close"
            type="button"
            :disabled="formSubmitting"
            @click="closeFormModal"
          >
            ×
          </button>
        </div>
        <div class="modal-body">
          <div v-if="formError" class="form-error-banner">{{ formError }}</div>
          <form novalidate @submit.prevent="submitUserForm">
            <div class="form-row">
              <div class="form-group">
                <label class="required">用户名</label>
                <input
                  v-model="userForm.username"
                  type="text"
                  class="form-control"
                  :class="{ invalid: formErrors.username }"
                  placeholder="请输入用户名"
                  maxlength="50"
                  @input="clearFieldError('username')"
                />
                <div v-if="formErrors.username" class="field-error">
                  {{ formErrors.username }}
                </div>
              </div>
              <div class="form-group">
                <label class="required">手机号</label>
                <input
                  v-model="userForm.mobile"
                  type="text"
                  class="form-control"
                  :class="{ invalid: formErrors.mobile }"
                  placeholder="请输入手机号"
                  maxlength="11"
                  @input="clearFieldError('mobile')"
                />
                <div v-if="formErrors.mobile" class="field-error">{{ formErrors.mobile }}</div>
              </div>
            </div>
            <div class="form-row">
              <div class="form-group">
                <label>邮箱</label>
                <input
                  v-model="userForm.email"
                  type="email"
                  class="form-control"
                  :class="{ invalid: formErrors.email }"
                  placeholder="请输入邮箱（选填）"
                  maxlength="100"
                  @input="clearFieldError('email')"
                />
                <div v-if="formErrors.email" class="field-error">{{ formErrors.email }}</div>
              </div>
              <div class="form-group">
                <label class="required">角色</label>
                <template v-if="editingRoleLocked">
                  <input
                    type="text"
                    class="form-control"
                    :value="editingUser?.roleName || ''"
                    disabled
                  />
                  <div class="form-hint">内置超级管理员不可修改角色</div>
                </template>
                <template v-else>
                  <select
                    v-model="userForm.roleId"
                    class="form-control"
                    :class="{ invalid: formErrors.roleId }"
                    @change="clearFieldError('roleId')"
                  >
                    <option value="" disabled>请选择角色</option>
                    <option v-for="role in roleOptions" :key="role.id" :value="role.id">
                      {{ role.name }}
                    </option>
                  </select>
                  <div v-if="formErrors.roleId" class="field-error">{{ formErrors.roleId }}</div>
                </template>
              </div>
            </div>
            <div class="form-row">
              <div class="form-group">
                <label :class="{ required: !isEditMode }">{{ isEditMode ? '新密码' : '密码' }}</label>
                <input
                  v-model="userForm.password"
                  type="password"
                  class="form-control"
                  :class="{ invalid: formErrors.password }"
                  :placeholder="isEditMode ? '留空则不修改密码' : '请输入密码'"
                  maxlength="20"
                  autocomplete="new-password"
                  @input="clearFieldError('password')"
                />
                <div v-if="formErrors.password" class="field-error">{{ formErrors.password }}</div>
                <div v-else class="form-hint">
                  {{ isEditMode ? '留空保持原密码不变，修改请为6-20位' : '6-20位字符' }}
                </div>
              </div>
              <div class="form-group">
                <label>状态</label>
                <div class="toggle-field">
                  <label class="toggle-switch" :class="{ 'is-disabled': editingStatusLocked }">
                    <input
                      type="checkbox"
                      :checked="userForm.status === 1"
                      :disabled="editingStatusLocked"
                      @change="handleStatusToggle"
                    />
                    <span class="toggle-track"></span>
                    <span class="toggle-label">{{ statusLabel(userForm.status) }}</span>
                  </label>
                  <div v-if="editingStatusLocked" class="form-hint">
                    {{ editingStatusLockHint }}
                  </div>
                  <div v-if="formErrors.status" class="field-error">{{ formErrors.status }}</div>
                </div>
              </div>
            </div>
          </form>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="formSubmitting"
            @click="closeFormModal"
          >
            ✕ 取消
          </button>
          <button
            class="btn btn-primary"
            type="button"
            :disabled="formSubmitting"
            @click="submitUserForm"
          >
            {{
              formSubmitting
                ? isEditMode
                  ? '⏳ 保存中...'
                  : '⏳ 提交中...'
                : isEditMode
                  ? '💾 保存修改'
                  : '✅ 确认新增'
            }}
          </button>
        </div>
      </div>
    </div>

    <!-- 用户详情弹窗 -->
    <div v-if="detailVisible" class="modal-overlay" @click.self="closeDetail">
      <div class="modal modal-wide">
        <div class="modal-header">
          <h3 class="modal-title">用户详情</h3>
          <button class="modal-close" type="button" @click="closeDetail">×</button>
        </div>
        <div class="modal-body">
          <div v-if="detailLoading" class="detail-state">加载中...</div>
          <div v-else-if="detailError" class="detail-state is-error">{{ detailError }}</div>
          <div v-else-if="detail" class="detail-grid">
            <div class="detail-profile">
              <div class="user-avatar detail-avatar" :style="avatarStyle(detail.id)">
                <img
                  v-if="detail.avatarUrl && !detailAvatarError"
                  :src="detail.avatarUrl"
                  alt=""
                  @error="detailAvatarError = true"
                />
                <template v-else>{{ getFirstChar(detail.username) }}</template>
              </div>
              <h3>{{ detail.username }}</h3>
              <div class="detail-role">
                <span class="badge" :class="roleBadgeClass(detail.roleCode)">
                  {{ detail.roleName || '-' }}
                </span>
                ·
                <span class="status-tag" :class="statusClass(detail.status)">
                  {{ statusLabel(detail.status) }}
                </span>
              </div>
              <ul class="detail-info">
                <li>
                  <span class="label">手机号</span>
                  <span class="value">{{ detail.mobile || '-' }}</span>
                </li>
                <li>
                  <span class="label">邮箱</span>
                  <span class="value">{{ detail.email || '-' }}</span>
                </li>
                <li>
                  <span class="label">创建时间</span>
                  <span class="value">{{ formatDateTime(detail.createdAt) }}</span>
                </li>
                <li>
                  <span class="label">最后登录</span>
                  <span class="value">{{ formatDateTime(detail.lastLoginAt) }}</span>
                </li>
              </ul>
            </div>
            <div>
              <div class="detail-section">
                <h4>最近操作</h4>
                <ul
                  v-if="detail.recentOperations && detail.recentOperations.length > 0"
                  class="activity-log"
                >
                  <li v-for="operation in detail.recentOperations" :key="operation.id">
                    <span class="activity-dot"></span>
                    <div class="activity-content">
                      <div class="action">
                        {{ operation.action
                        }}<template v-if="recentOperationTarget(operation)">
                          - <span>{{ recentOperationTarget(operation) }}</span>
                        </template>
                      </div>
                      <div class="time">{{ formatDateTime(operation.createdAt) }}</div>
                    </div>
                  </li>
                </ul>
                <div v-else class="activity-empty">暂无操作记录</div>
              </div>
            </div>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" @click="closeDetail">✕ 关闭</button>
        </div>
      </div>
    </div>

    <!-- 重置密码结果弹窗（一次性展示默认密码） -->
    <div v-if="resetResult" class="modal-overlay" @click.self="closeResetResult">
      <div class="modal modal-reset">
        <div class="modal-header">
          <h3 class="modal-title">重置密码成功</h3>
          <button class="modal-close" type="button" @click="closeResetResult">×</button>
        </div>
        <div class="modal-body">
          <div class="reset-result">
            <div class="reset-icon">✓</div>
            <p class="reset-desc">
              用户「{{ resetResult.username }}」的密码已重置为系统默认密码：
            </p>
            <div class="reset-password-box">
              <code>{{ resetResult.password }}</code>
              <button class="btn btn-secondary btn-sm" type="button" @click="copyResetPassword">
                📋 复制密码
              </button>
            </div>
            <p class="reset-tip">该密码仅展示一次，请复制后妥善保管，关闭后将不再显示。</p>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn btn-primary" type="button" @click="closeResetResult">✅ 我知道了</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.users-page {
  color: #303133;
}

.card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.search-bar {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

.search-input {
  width: 200px;
  padding: 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
}

.search-input:focus,
.filter-select:focus {
  border-color: #409eff;
}

.filter-select {
  padding: 10px 36px 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  background-color: white;
  color: #606266;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%23909399' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 12px center;
  cursor: pointer;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 16px;
  font-size: 14px;
  font-weight: 500;
  border-radius: 8px;
  border: none;
  cursor: pointer;
  transition: all 0.2s;
  gap: 6px;
  white-space: nowrap;
}

.btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
}

.btn-primary {
  background: linear-gradient(135deg, #409eff 0%, #337ecc 100%);
  color: white;
}

.btn-primary:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(64, 158, 255, 0.4);
}

.btn-secondary {
  background: #f5f7fa;
  color: #606266;
  border: 1px solid #dcdfe6;
}

.btn-secondary:hover:not(:disabled) {
  color: #409eff;
  border-color: #409eff;
}

.btn-danger {
  background: linear-gradient(135deg, #f56c6c 0%, #e45656 100%);
  color: white;
}

.btn-danger:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(245, 108, 108, 0.35);
}

.btn-sm {
  padding: 6px 12px;
  font-size: 12px;
  border-radius: 6px;
}

.batch-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 24px;
  background: #f0f9ff;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  color: #606266;
}

.batch-actions .selected-count {
  font-weight: 600;
  color: #409eff;
}

.table-wrapper {
  overflow-x: auto;
  padding: 0 24px;
}

.table {
  width: 100%;
  min-width: 1180px;
  border-collapse: collapse;
}

.table th,
.table td {
  padding: 16px 8px;
  text-align: center;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  vertical-align: middle;
  white-space: nowrap;
}

.table th:first-child,
.table td:first-child {
  padding-left: 0;
}

.table th:last-child,
.table td:last-child {
  padding-right: 0;
}

.table th {
  font-size: 14px;
  font-weight: 600;
  color: #909399;
  text-align: center;
}

.table tbody tr:hover {
  background: #f5f7fa;
}

.col-checkbox {
  width: 40px;
  text-align: center !important;
}

.row-checkbox {
  width: 16px;
  height: 16px;
  cursor: pointer;
  accent-color: #409eff;
  vertical-align: middle;
}

.row-checkbox:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

.checkbox-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.user-cell {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 12px;
  cursor: pointer;
}

.user-cell:hover .user-info h4 {
  color: #409eff;
}

.user-avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-weight: 600;
  font-size: 13px;
  flex: none;
  overflow: hidden;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.user-info h4 {
  font-size: 14px;
  font-weight: 500;
  margin-bottom: 2px;
  transition: color 0.2s;
}

.user-info p {
  font-size: 12px;
  color: #909399;
}

.email-text {
  display: inline-block;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
  color: #606266;
}

.badge {
  display: inline-block;
  padding: 4px 10px;
  border-radius: 12px;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.4;
}

.badge-primary {
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.badge-success {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.badge-warning {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.badge-danger {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.status-tag {
  display: inline-block;
  padding: 4px 10px;
  border-radius: 12px;
  font-size: 12px;
  line-height: 1.4;
}

.status-tag.active {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.status-tag.disabled {
  background: rgba(144, 147, 153, 0.1);
  color: #909399;
}

.time-cell {
  font-size: 13px;
  color: #606266;
}

.operation-btns {
  display: flex;
  gap: 6px;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
}

.operation-btns .btn-sm {
  white-space: nowrap;
}

.action-tip {
  display: inline-flex;
}

.btn-toggle-disable {
  color: #f56c6c !important;
}

.btn-toggle-enable {
  color: #67c23a !important;
}

.btn-secondary.btn-toggle-disable:hover:not(:disabled) {
  color: #f56c6c !important;
  border-color: #f56c6c;
}

.btn-secondary.btn-toggle-enable:hover:not(:disabled) {
  color: #67c23a !important;
  border-color: #67c23a;
}

.empty-state {
  text-align: center;
  padding: 50px 20px;
  color: #909399;
}

.empty-state .empty-icon {
  font-size: 48px;
  margin-bottom: 12px;
  line-height: 1;
}

.empty-state p {
  font-size: 14px;
}

.pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
}

.pagination-info {
  font-size: 14px;
  color: #909399;
}

.pagination-btns {
  display: flex;
  gap: 8px;
  align-items: center;
}

.page-btn {
  min-width: 36px;
  height: 36px;
  padding: 0 8px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: white;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  font-size: 14px;
}

.page-btn:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.page-btn.active {
  background: #409eff;
  border-color: #409eff;
  color: white;
}

.page-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.page-ellipsis {
  color: #909399;
  font-size: 13px;
}

/* 弹窗 */
.modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
  padding: 16px;
}

.modal {
  background: white;
  border-radius: 12px;
  width: 100%;
  max-width: 520px;
  max-height: 86vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.modal-form {
  max-width: 620px;
}

.modal-wide {
  max-width: 860px;
}

.modal-reset {
  max-width: 460px;
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
}

.modal-title {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.modal-close {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  cursor: pointer;
  border-radius: 4px;
  font-size: 20px;
  color: #909399;
}

.modal-close:hover:not(:disabled) {
  background: #f5f7fa;
  color: #303133;
}

.modal-close:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.modal-body {
  padding: 24px;
  max-height: calc(86vh - 140px);
  overflow-y: auto;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
}

.form-error-banner {
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
}

.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.form-group {
  margin-bottom: 18px;
}

.form-group label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #606266;
  margin-bottom: 6px;
}

.form-group .required::after {
  content: ' *';
  color: #f56c6c;
}

.form-control {
  width: 100%;
  padding: 10px 14px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1.4;
  color: #303133;
  background: white;
  transition: border-color 0.2s;
  outline: none;
  box-sizing: border-box;
}

.form-control:focus {
  border-color: #409eff;
}

.form-control.invalid {
  border-color: #f56c6c;
}

.form-control:disabled {
  background: #f5f7fa;
  color: #909399;
  cursor: not-allowed;
}

.form-hint {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

.field-error {
  font-size: 12px;
  color: #f56c6c;
  margin-top: 4px;
}

.toggle-field {
  min-height: 40px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.toggle-switch {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

/* 提升优先级，避免被 .form-group label 的 display:block / margin-bottom 覆盖导致布局错乱 */
.form-group .toggle-switch {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 0;
  font-weight: 400;
  line-height: 1.4;
  cursor: pointer;
}

.toggle-switch input,
.form-group .toggle-switch input {
  display: none;
}

.toggle-track {
  width: 44px;
  height: 22px;
  background: #dcdfe6;
  border-radius: 11px;
  position: relative;
  transition: background 0.3s;
  flex: none;
}

.toggle-track::after {
  content: '';
  position: absolute;
  top: 2px;
  left: 2px;
  width: 18px;
  height: 18px;
  background: white;
  border-radius: 50%;
  transition: transform 0.3s;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.2);
}

.toggle-switch input:checked + .toggle-track {
  background: #67c23a;
}

.toggle-switch input:checked + .toggle-track::after {
  transform: translateX(22px);
}

.toggle-label {
  font-size: 14px;
  color: #606266;
}

.toggle-switch.is-disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

/* 用户详情弹窗 */
.detail-state {
  padding: 60px 20px;
  text-align: center;
  color: #909399;
  font-size: 14px;
}

.detail-state.is-error {
  color: #f56c6c;
}

.detail-grid {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 24px;
}

.detail-profile {
  text-align: center;
  padding: 24px;
  background: #f5f7fa;
  border-radius: 12px;
}

.detail-profile .detail-avatar {
  width: 72px;
  height: 72px;
  font-size: 24px;
  margin: 0 auto 12px;
}

.detail-profile h3 {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 6px;
  word-break: break-all;
}

.detail-profile .detail-role {
  font-size: 13px;
  color: #909399;
  margin-bottom: 16px;
}

.detail-info {
  list-style: none;
  text-align: left;
}

.detail-info li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
}

.detail-info li:last-child {
  border-bottom: none;
}

.detail-info .label {
  color: #909399;
  flex: none;
}

.detail-info .value {
  color: #303133;
  font-weight: 500;
  text-align: right;
  word-break: break-all;
}

.detail-section {
  margin-bottom: 24px;
}

.detail-section:last-child {
  margin-bottom: 0;
}

.detail-section h4 {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid #e4e7ed;
}

.activity-log {
  list-style: none;
}

.activity-log li {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid #f0f0f0;
}

.activity-log li:last-child {
  border-bottom: none;
}

.activity-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #409eff;
  margin-top: 6px;
  flex-shrink: 0;
}

.activity-content {
  flex: 1;
  min-width: 0;
}

.activity-content .action {
  font-size: 14px;
  color: #303133;
  word-break: break-word;
}

.activity-content .action span {
  color: #409eff;
}

.activity-content .time {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}

.activity-empty {
  padding: 20px 0;
  text-align: center;
  font-size: 14px;
  color: #909399;
}

/* 重置密码结果弹窗 */
.reset-result {
  text-align: center;
}

.reset-icon {
  width: 56px;
  height: 56px;
  margin: 0 auto 16px;
  border-radius: 50%;
  background: rgba(103, 194, 58, 0.12);
  color: #67c23a;
  font-size: 28px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.reset-desc {
  font-size: 14px;
  color: #606266;
  margin-bottom: 16px;
}

.reset-password-box {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 14px 16px;
  background: #f5f7fa;
  border-radius: 8px;
}

.reset-password-box code {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 2px;
  color: #303133;
  font-family: 'Courier New', Consolas, monospace;
  word-break: break-all;
}

.reset-tip {
  margin-top: 14px;
  font-size: 12px;
  color: #e6a23c;
  line-height: 1.6;
}

@media (max-width: 768px) {
  .card-header {
    align-items: flex-start;
  }

  .search-input {
    width: 100%;
  }

  .table-wrapper {
    padding: 0 16px;
  }

  .pagination {
    flex-direction: column;
    gap: 12px;
    align-items: flex-start;
  }

  .detail-grid {
    grid-template-columns: 1fr;
  }

  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
