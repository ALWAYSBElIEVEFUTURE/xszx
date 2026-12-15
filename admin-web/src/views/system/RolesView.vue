<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  rolesApi,
  type PermissionTreeGroup,
  type PermissionTreeItem,
  type RoleListItem
} from '@/api/roles'
import { useUserStore } from '@/store/user'

const MAX_VISIBLE_PERMS = 6

const userStore = useUserStore()
/** 角色管理接口仅超级管理员可访问，前端据此控制操作按钮展示 */
const canManage = computed(() => userStore.profile?.roleCode === 'super_admin')

// ============================
// 角色列表
// ============================
const roles = ref<RoleListItem[]>([])
const loading = ref(false)
const loadError = ref('')
/** 叶子权限码 -> 组名·权限名，用于卡片权限标签贴近原型展示 */
const permLabelMap = ref<Record<string, string>>({})

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

async function loadRoles() {
  loading.value = true
  loadError.value = ''
  try {
    roles.value = (await rolesApi.list()) || []
  } catch (error) {
    roles.value = []
    loadError.value = errorMessage(error, '角色列表加载失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function loadPermissionLabels() {
  try {
    const tree = (await rolesApi.permissionTree()) || []
    const map: Record<string, string> = {}
    for (const group of tree) {
      for (const leaf of group.permissions || []) {
        map[leaf.code] = `${group.name}·${leaf.name}`
      }
    }
    permLabelMap.value = map
  } catch {
    // 标签映射仅用于卡片展示，失败时卡片回退显示权限码
  }
}

function permLabel(code: string): string {
  return permLabelMap.value[code] || code
}

function visiblePerms(role: RoleListItem): string[] {
  return (role.permissions || []).slice(0, MAX_VISIBLE_PERMS)
}

function hiddenPermCount(role: RoleListItem): number {
  return Math.max(0, (role.permissions || []).length - MAX_VISIBLE_PERMS)
}

function permTitle(role: RoleListItem): string {
  if (role.isSuperAdmin) return '超级管理员拥有全部权限'
  if (!role.permissions?.length) return '暂无权限'
  return role.permissions.map((code) => permLabel(code)).join('、')
}

function deleteDisabled(role: RoleListItem): boolean {
  return role.isSuperAdmin || role.userCount > 0
}

function deleteTitle(role: RoleListItem): string {
  if (role.isSuperAdmin) return '内置超级管理员角色不可删除'
  if (role.userCount > 0) return `该角色下有${role.userCount}个用户，无法删除`
  return ''
}

function handleCardClick(role: RoleListItem) {
  if (role.isSuperAdmin) return
  openPermissionModal(role)
}

// ============================
// 新建角色弹窗
// ============================
const createVisible = ref(false)
const creating = ref(false)
const createFormError = ref('')
const createForm = reactive({
  name: '',
  code: '',
  description: ''
})
const createErrors = reactive({
  name: '',
  code: '',
  description: ''
})

function resetCreateForm() {
  createForm.name = ''
  createForm.code = ''
  createForm.description = ''
  createErrors.name = ''
  createErrors.code = ''
  createErrors.description = ''
  createFormError.value = ''
}

function openCreateModal() {
  if (!canManage.value) return
  resetCreateForm()
  createVisible.value = true
}

function closeCreateModal() {
  if (creating.value) return
  createVisible.value = false
}

function clearCreateError(field: keyof typeof createErrors) {
  createErrors[field] = ''
  createFormError.value = ''
}

function validateCreateForm(): boolean {
  const name = createForm.name.trim()
  const code = createForm.code.trim()
  const description = createForm.description.trim()

  createErrors.name = ''
  createErrors.code = ''
  createErrors.description = ''

  if (!name) {
    createErrors.name = '请输入角色名称'
  } else if (name.length > 50) {
    createErrors.name = '角色名称不能超过50个字符'
  }

  if (!code) {
    createErrors.code = '请输入角色编码'
  } else if (code.length > 50) {
    createErrors.code = '角色编码不能超过50个字符'
  }

  if (description.length > 255) {
    createErrors.description = '角色描述不能超过255个字符'
  }

  return !createErrors.name && !createErrors.code && !createErrors.description
}

async function submitCreateRole() {
  if (creating.value) return
  createFormError.value = ''
  if (!validateCreateForm()) return

  const name = createForm.name.trim()
  const code = createForm.code.trim()
  const description = createForm.description.trim()

  creating.value = true
  try {
    await rolesApi.create({
      name,
      code,
      description: description || undefined
    })
    ElMessage.success(`角色「${name}」创建成功`)
    creating.value = false
    createVisible.value = false
    await loadRoles()
  } catch (error) {
    createFormError.value = errorMessage(error, '创建失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

// ============================
// 删除角色
// ============================
async function handleDelete(role: RoleListItem) {
  if (deleteDisabled(role)) return
  try {
    await ElMessageBox.confirm(`确定要删除角色「${role.name}」吗？此操作不可撤销。`, '确认删除', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await rolesApi.remove(role.id)
    ElMessage.success(`角色「${role.name}」已删除`)
    await loadRoles()
  } catch {
    // 错误提示由请求拦截器统一处理（30003/30004 等）
  }
}

// ============================
// 角色授权弹窗（A-L04 / A-L05）
// ============================
const permVisible = ref(false)
const permRole = ref<RoleListItem | null>(null)
const permTree = ref<PermissionTreeGroup[]>([])
const checkedLeafIds = ref<Set<number>>(new Set())
const permLoading = ref(false)
const permLoadError = ref('')
const permSaving = ref(false)
const permSaveError = ref('')

function openPermissionModal(role: RoleListItem) {
  if (!canManage.value || role.isSuperAdmin) return
  permRole.value = role
  permTree.value = []
  checkedLeafIds.value = new Set()
  permLoadError.value = ''
  permSaveError.value = ''
  permVisible.value = true
  loadPermissionTree(role.id)
}

function closePermissionModal() {
  if (permSaving.value) return
  permVisible.value = false
  permRole.value = null
  permTree.value = []
  checkedLeafIds.value = new Set()
  permLoadError.value = ''
  permSaveError.value = ''
}

async function loadPermissionTree(roleId: number) {
  permLoading.value = true
  permLoadError.value = ''
  permSaveError.value = ''
  try {
    const tree = (await rolesApi.permissionTree(roleId)) || []
    // 弹窗打开期间角色可能已切换，仅接受当前角色的结果
    if (!permVisible.value || permRole.value?.id !== roleId) return
    permTree.value = tree
    const checked = new Set<number>()
    for (const group of tree) {
      for (const leaf of group.permissions || []) {
        if (leaf.checked) checked.add(leaf.id)
      }
    }
    checkedLeafIds.value = checked
  } catch (error) {
    if (!permVisible.value || permRole.value?.id !== roleId) return
    permTree.value = []
    checkedLeafIds.value = new Set()
    permLoadError.value = errorMessage(error, '权限加载失败，请稍后重试')
  } finally {
    if (permRole.value?.id === roleId) {
      permLoading.value = false
    }
  }
}

function retryLoadPermissionTree() {
  if (permRole.value) {
    loadPermissionTree(permRole.value.id)
  }
}

function groupLeaves(group: PermissionTreeGroup): PermissionTreeItem[] {
  return group.permissions || []
}

function groupCheckedCount(group: PermissionTreeGroup): number {
  return groupLeaves(group).filter((leaf) => checkedLeafIds.value.has(leaf.id)).length
}

function isGroupChecked(group: PermissionTreeGroup): boolean {
  const leaves = groupLeaves(group)
  return leaves.length > 0 && groupCheckedCount(group) === leaves.length
}

function isGroupIndeterminate(group: PermissionTreeGroup): boolean {
  const count = groupCheckedCount(group)
  return count > 0 && count < groupLeaves(group).length
}

function handleGroupChange(group: PermissionTreeGroup, value: string | number | boolean) {
  const checked = Boolean(value)
  const next = new Set(checkedLeafIds.value)
  for (const leaf of groupLeaves(group)) {
    if (checked) {
      next.add(leaf.id)
    } else {
      next.delete(leaf.id)
    }
  }
  checkedLeafIds.value = next
  permSaveError.value = ''
}

function handleLeafChange(leafId: number, value: string | number | boolean) {
  const next = new Set(checkedLeafIds.value)
  if (Boolean(value)) {
    next.add(leafId)
  } else {
    next.delete(leafId)
  }
  checkedLeafIds.value = next
  permSaveError.value = ''
}

function collectCheckedLeafIds(): number[] {
  const ids: number[] = []
  const seen = new Set<number>()
  for (const group of permTree.value) {
    for (const leaf of groupLeaves(group)) {
      if (checkedLeafIds.value.has(leaf.id) && !seen.has(leaf.id)) {
        seen.add(leaf.id)
        ids.push(leaf.id)
      }
    }
  }
  return ids
}

async function submitPermissions() {
  if (permSaving.value || permLoading.value || !permRole.value) return
  const role = permRole.value
  permSaving.value = true
  permSaveError.value = ''
  try {
    await rolesApi.savePermissions(role.id, collectCheckedLeafIds())
    ElMessage.success(`角色「${role.name}」权限更新成功`)
    permSaving.value = false
    permVisible.value = false
    permRole.value = null
    await loadRoles()
  } catch (error) {
    permSaveError.value = errorMessage(error, '权限保存失败，请稍后重试')
  } finally {
    permSaving.value = false
  }
}

onMounted(() => {
  if (!canManage.value) return
  loadRoles()
  loadPermissionLabels()
})
</script>

<template>
  <div class="roles-page">
    <div class="page-header">
      <h2>共 <strong>{{ roles.length }}</strong> 个角色</h2>
      <button v-if="canManage" class="btn btn-primary" type="button" @click="openCreateModal">
        ➕ 新建角色
      </button>
    </div>

    <div v-if="!canManage" class="state-block">
      <div class="state-title">无权访问</div>
      <div class="state-desc">角色管理仅超级管理员可操作</div>
    </div>

    <template v-else>
      <div v-if="loading" class="state-block">
        <div class="state-desc">加载中...</div>
      </div>

      <div v-else-if="loadError" class="state-block">
        <div class="state-title">角色列表加载失败</div>
        <div class="state-desc">{{ loadError }}</div>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadRoles">🔄 重新加载</button>
      </div>

      <div v-else-if="roles.length === 0" class="state-block">
        <div class="state-desc">暂无角色数据，点击右上角新建角色</div>
      </div>

      <div v-else class="roles-grid">
        <div
          v-for="role in roles"
          :key="role.id"
          class="role-card"
          :class="{ 'is-clickable': !role.isSuperAdmin }"
          @click="handleCardClick(role)"
        >
          <div class="role-card-header">
            <div>
              <div class="role-name-row">
                <span class="role-name">{{ role.name }}</span>
                <span v-if="role.isSuperAdmin" class="builtin-tag">内置</span>
              </div>
              <span class="role-code">{{ role.code }}</span>
            </div>
            <div class="role-user-count">
              <strong>{{ role.userCount }}</strong>
              用户
            </div>
          </div>

          <div class="role-desc" :title="role.description || ''">
            {{ role.description || '暂无描述' }}
          </div>

          <div class="role-perms" :title="permTitle(role)">
            <template v-if="role.isSuperAdmin">
              <span class="perm-tag all">全部权限</span>
            </template>
            <template v-else-if="!role.permissions || role.permissions.length === 0">
              <span class="perm-empty">暂无权限</span>
            </template>
            <template v-else>
              <span v-for="code in visiblePerms(role)" :key="code" class="perm-tag">
                {{ permLabel(code) }}
              </span>
              <span v-if="hiddenPermCount(role) > 0" class="perm-tag more">
                +{{ hiddenPermCount(role) }}
              </span>
            </template>
          </div>

          <div class="role-actions" @click.stop>
            <button
              class="btn btn-secondary btn-sm"
              type="button"
              :disabled="role.isSuperAdmin || !canManage"
              :title="role.isSuperAdmin ? '超级管理员角色权限不可编辑' : ''"
              @click="openPermissionModal(role)"
            >
              ✏️ 编辑权限
            </button>
            <button
              class="btn btn-secondary btn-sm btn-delete"
              :class="{ 'is-disabled': deleteDisabled(role) }"
              type="button"
              :disabled="deleteDisabled(role) || !canManage"
              :title="deleteTitle(role)"
              @click="handleDelete(role)"
            >
              🗑️ 删除
            </button>
          </div>
        </div>
      </div>
    </template>

    <!-- 新建角色弹窗 -->
    <div v-if="createVisible" class="modal-overlay active" @click.self="closeCreateModal">
      <div class="modal create-modal">
        <div class="modal-header">
          <h3 class="modal-title">新建角色</h3>
          <button class="modal-close" type="button" :disabled="creating" @click="closeCreateModal">
            ×
          </button>
        </div>
        <div class="modal-body">
          <div v-if="createFormError" class="form-error-banner">{{ createFormError }}</div>
          <div class="form-group">
            <label for="newRoleName">角色名称 <span class="required-mark">*</span></label>
            <input
              id="newRoleName"
              v-model="createForm.name"
              type="text"
              class="form-input"
              :class="{ 'has-error': createErrors.name }"
              placeholder="请输入角色名称"
              maxlength="50"
              autocomplete="off"
              @input="clearCreateError('name')"
            />
            <div v-if="createErrors.name" class="field-error">{{ createErrors.name }}</div>
          </div>
          <div class="form-group">
            <label for="newRoleCode">角色编码 <span class="required-mark">*</span></label>
            <input
              id="newRoleCode"
              v-model="createForm.code"
              type="text"
              class="form-input"
              :class="{ 'has-error': createErrors.code }"
              placeholder="请输入角色编码，如：editor"
              maxlength="50"
              autocomplete="off"
              @input="clearCreateError('code')"
            />
            <div v-if="createErrors.code" class="field-error">{{ createErrors.code }}</div>
          </div>
          <div class="form-group">
            <label for="newRoleDesc">角色描述</label>
            <textarea
              id="newRoleDesc"
              v-model="createForm.description"
              class="form-textarea"
              :class="{ 'has-error': createErrors.description }"
              placeholder="请输入角色描述"
              maxlength="255"
              @input="clearCreateError('description')"
            ></textarea>
            <div class="field-meta">
              <span v-if="createErrors.description" class="field-error">
                {{ createErrors.description }}
              </span>
              <span class="char-count">{{ createForm.description.length }}/255</span>
            </div>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" :disabled="creating" @click="closeCreateModal">
            ✕ 取消
          </button>
          <button class="btn btn-primary" type="button" :disabled="creating" @click="submitCreateRole">
            {{ creating ? '⏳ 创建中...' : '✅ 确定' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 角色授权弹窗 -->
    <div
      v-if="permVisible"
      class="modal-overlay active"
      @click.self="closePermissionModal"
    >
      <div class="modal perm-modal">
        <div class="modal-header">
          <h3 class="modal-title">编辑权限 - {{ permRole?.name }}</h3>
          <button class="modal-close" type="button" :disabled="permSaving" @click="closePermissionModal">
            ×
          </button>
        </div>
        <div class="modal-body perm-modal-body">
          <div v-if="permRole" class="edit-role-info">
            正在编辑：<strong>{{ permRole.name }}</strong>（{{ permRole.code }}）
          </div>

          <div v-if="permLoading" class="perm-state">加载权限中...</div>

          <div v-else-if="permLoadError" class="perm-state is-error">
            <div>{{ permLoadError }}</div>
            <button class="btn btn-secondary btn-sm" type="button" @click="retryLoadPermissionTree">
              🔄 重试
            </button>
          </div>

          <div v-else-if="permTree.length === 0" class="perm-state">暂无可配置的权限</div>

          <template v-else>
            <div v-for="group in permTree" :key="group.id" class="perm-group">
              <div class="perm-group-title">
                <el-checkbox
                  :model-value="isGroupChecked(group)"
                  :indeterminate="isGroupIndeterminate(group)"
                  :disabled="groupLeaves(group).length === 0"
                  @change="handleGroupChange(group, $event)"
                >
                  {{ group.name }}
                </el-checkbox>
                <span class="perm-group-count">
                  {{ groupCheckedCount(group) }}/{{ groupLeaves(group).length }}
                </span>
              </div>
              <div class="perm-checkboxes">
                <el-checkbox
                  v-for="leaf in groupLeaves(group)"
                  :key="leaf.id"
                  class="perm-checkbox"
                  :model-value="checkedLeafIds.has(leaf.id)"
                  :title="leaf.code"
                  @change="handleLeafChange(leaf.id, $event)"
                >
                  {{ leaf.name }}
                </el-checkbox>
              </div>
            </div>
          </template>
        </div>
        <div class="modal-footer perm-modal-footer">
          <div v-if="permSaveError" class="form-error-banner perm-save-error">
            {{ permSaveError }}
          </div>
          <div class="perm-footer-actions">
            <button
              class="btn btn-secondary"
              type="button"
              :disabled="permSaving"
              @click="closePermissionModal"
            >
              ✕ 取消
            </button>
            <button
              class="btn btn-primary"
              type="button"
              :disabled="permLoading || permSaving || Boolean(permLoadError) || permTree.length === 0"
              @click="submitPermissions"
            >
              {{ permSaving ? '⏳ 保存中...' : '💾 保存权限' }}
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.roles-page {
  color: #303133;
}

.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
}

.page-header h2 {
  font-size: 16px;
  color: #606266;
  font-weight: 500;
}

.page-header h2 strong {
  color: #303133;
}

/* 通用按钮 */
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 10px 20px;
  font-size: 14px;
  font-weight: 500;
  border-radius: 8px;
  border: none;
  cursor: pointer;
  transition: all 0.2s;
  gap: 6px;
  font-family: inherit;
}

.btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
}

.btn-primary {
  background: linear-gradient(135deg, #409eff, #337ecc);
  color: white;
}

.btn-primary:hover:not(:disabled) {
  transform: translateY(-2px);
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

.btn-sm {
  padding: 6px 12px;
  font-size: 12px;
}

/* 加载 / 空 / 错误状态 */
.state-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  grid-column: 1 / -1;
  text-align: center;
  padding: 60px 20px;
  color: #909399;
  font-size: 15px;
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.state-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}

.state-desc {
  font-size: 14px;
  color: #909399;
}

/* 角色卡片网格 */
.roles-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}

.role-card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  padding: 24px;
  transition: all 0.3s;
  display: flex;
  flex-direction: column;
}

.role-card.is-clickable {
  cursor: pointer;
}

.role-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
}

.role-card-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.role-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.role-name {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.builtin-tag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 11px;
  font-weight: 500;
  color: #e6a23c;
  background: rgba(230, 162, 60, 0.12);
}

.role-code {
  display: inline-block;
  padding: 2px 8px;
  background: #f5f7fa;
  border-radius: 4px;
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
  font-family: 'Courier New', monospace;
}

.role-user-count {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #909399;
  white-space: nowrap;
  padding-top: 2px;
}

.role-user-count strong {
  font-size: 24px;
  line-height: 1;
  color: #409eff;
}

.role-desc {
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
  margin-bottom: 16px;
  flex: 1;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 42px;
}

.role-perms {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-top: 16px;
  border-top: 1px solid #e4e7ed;
  min-height: 36px;
  align-content: flex-start;
}

.perm-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 12px;
  font-size: 11px;
  background: rgba(64, 158, 255, 0.08);
  color: #409eff;
}

.perm-tag.all {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
  font-weight: 600;
}

.perm-tag.more {
  background: #f5f7fa;
  color: #909399;
}

.perm-empty {
  font-size: 12px;
  color: #c0c4cc;
}

.role-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid #e4e7ed;
}

.btn-delete:not(.is-disabled):not(:disabled) {
  color: #f56c6c;
}

.btn-delete.is-disabled,
.btn-delete:disabled {
  color: #909399;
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
  padding: 20px;
}

.modal {
  background: white;
  border-radius: 12px;
  width: 90%;
  max-width: 520px;
  max-height: 85vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.15);
}

.perm-modal {
  max-width: 720px;
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex: none;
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

.modal-body {
  padding: 24px;
  max-height: calc(85vh - 140px);
  overflow-y: auto;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex: none;
}

/* 表单 */
.form-group {
  margin-bottom: 18px;
}

.form-group:last-child {
  margin-bottom: 0;
}

.form-group label {
  display: block;
  font-size: 13px;
  font-weight: 500;
  color: #606266;
  margin-bottom: 6px;
}

.required-mark {
  color: #f56c6c;
}

.form-input {
  width: 100%;
  padding: 10px 14px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  transition: border-color 0.2s;
  box-sizing: border-box;
  font-family: inherit;
  color: #303133;
}

.form-input:focus {
  outline: none;
  border-color: #409eff;
}

.form-textarea {
  width: 100%;
  padding: 10px 14px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  resize: vertical;
  min-height: 80px;
  transition: border-color 0.2s;
  box-sizing: border-box;
  font-family: inherit;
  color: #303133;
}

.form-textarea:focus {
  outline: none;
  border-color: #409eff;
}

.form-input.has-error,
.form-textarea.has-error {
  border-color: #f56c6c;
}

.field-error {
  margin-top: 4px;
  font-size: 12px;
  color: #f56c6c;
}

.field-meta {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.char-count {
  margin-top: 4px;
  margin-left: auto;
  font-size: 12px;
  color: #c0c4cc;
  white-space: nowrap;
}

.form-error-banner {
  padding: 10px 14px;
  margin-bottom: 16px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
}

/* 权限树弹窗 */
.perm-modal-body {
  max-height: calc(85vh - 160px);
}

.edit-role-info {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: #909399;
  margin-bottom: 20px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.edit-role-info strong {
  color: #303133;
}

.perm-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 40px 20px;
  color: #909399;
  font-size: 14px;
  text-align: center;
}

.perm-state.is-error {
  color: #f56c6c;
}

.perm-group {
  margin-bottom: 20px;
}

.perm-group:last-child {
  margin-bottom: 0;
}

.perm-group-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  padding-bottom: 6px;
  border-bottom: 1px solid #e4e7ed;
}

.perm-group-title :deep(.el-checkbox__label) {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.perm-group-count {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.perm-checkboxes {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding-left: 4px;
}

.perm-checkbox {
  margin-right: 0;
  padding: 4px 10px;
  border-radius: 6px;
  transition: background 0.2s;
  height: 28px;
}

.perm-checkbox:hover {
  background: #f5f7fa;
}

.perm-checkbox :deep(.el-checkbox__label) {
  font-size: 13px;
  color: #606266;
  padding-left: 8px;
}

.perm-checkbox.is-checked :deep(.el-checkbox__label) {
  color: #409eff;
}

.perm-save-error {
  margin-bottom: 0;
  flex: 1;
}

.perm-modal-footer {
  justify-content: space-between;
  flex-wrap: wrap;
}

.perm-footer-actions {
  display: flex;
  gap: 12px;
  margin-left: auto;
}

@media (max-width: 1200px) {
  .roles-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .roles-grid {
    grid-template-columns: 1fr;
  }

  .page-header {
    flex-wrap: wrap;
    gap: 12px;
  }

  .modal-body {
    padding: 18px;
  }

  .modal-header,
  .modal-footer {
    padding: 14px 18px;
  }
}
</style>
