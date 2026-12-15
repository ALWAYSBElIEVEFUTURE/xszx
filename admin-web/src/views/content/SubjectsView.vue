<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  subjectsApi,
  type StageItem,
  type StageStatus,
  type SubjectCardItem,
  type SubjectStats
} from '@/api/subjects'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'

const DEFAULT_STAGE_ICON = '📁'
const SUBJECT_COLORS = [
  '#667eea', '#4facfe', '#43e97b', '#fa709a',
  '#a18cd1', '#ff758c', '#20c997', '#f093fb',
  '#f5576c', '#4facfe', '#667eea', '#ff9a9e'
]

const userStore = useUserStore()
const permissionStore = usePermissionStore()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canAdd = computed(() => hasPermission('subject:add'))
const canEdit = computed(() => hasPermission('subject:edit'))
const canDelete = computed(() => hasPermission('subject:delete'))

// ============================
// 列表与统计
// ============================
const loading = ref(false)
const loadError = ref('')
const subjects = ref<SubjectCardItem[]>([])
const stats = reactive<SubjectStats>({
  totalSubjects: 0,
  subjectsWithStages: 0,
  totalStages: 0,
  totalQuestions: 0
})

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

async function loadAll(silent = false) {
  if (!silent) loading.value = true
  loadError.value = ''
  try {
    const [statsData, listData] = await Promise.all([subjectsApi.stats(), subjectsApi.list()])
    if (statsData) {
      stats.totalSubjects = statsData.totalSubjects ?? 0
      stats.subjectsWithStages = statsData.subjectsWithStages ?? 0
      stats.totalStages = statsData.totalStages ?? 0
      stats.totalQuestions = statsData.totalQuestions ?? 0
    }
    subjects.value = listData || []
  } catch (error) {
    if (!silent) {
      loadError.value = errorMessage(error, '学科数据加载失败，请稍后重试')
    }
  } finally {
    loading.value = false
  }
}

// ============================
// 学科新增 / 编辑弹窗
// ============================
const subjectModalVisible = ref(false)
const editingSubject = ref<SubjectCardItem | null>(null)
const subjectSaving = ref(false)
const subjectFormError = ref('')
const subjectForm = reactive({
  name: '',
  icon: '',
  description: '',
  sortOrder: 1,
  themeColor: SUBJECT_COLORS[0]
})
const subjectErrors = reactive<Record<string, string>>({})

function clearSubjectError(field: string) {
  if (subjectErrors[field]) delete subjectErrors[field]
}

function openAddSubjectModal() {
  editingSubject.value = null
  subjectForm.name = ''
  subjectForm.icon = ''
  subjectForm.description = ''
  subjectForm.sortOrder = subjects.value.length + 1
  subjectForm.themeColor = SUBJECT_COLORS[0]
  resetSubjectErrors()
  subjectFormError.value = ''
  subjectModalVisible.value = true
}

function openEditSubjectModal(subject: SubjectCardItem) {
  editingSubject.value = subject
  subjectForm.name = subject.name
  subjectForm.icon = subject.icon
  subjectForm.description = subject.description
  subjectForm.sortOrder = subject.sortOrder || 1
  subjectForm.themeColor = SUBJECT_COLORS.includes(subject.themeColor)
    ? subject.themeColor
    : SUBJECT_COLORS[0]
  resetSubjectErrors()
  subjectFormError.value = ''
  subjectModalVisible.value = true
}

function resetSubjectErrors() {
  for (const key of Object.keys(subjectErrors)) delete subjectErrors[key]
}

function closeSubjectModal() {
  if (subjectSaving.value) return
  subjectModalVisible.value = false
}

function validateSubjectForm(): boolean {
  resetSubjectErrors()
  const name = subjectForm.name.trim()
  const icon = subjectForm.icon.trim()
  const description = subjectForm.description.trim()
  if (!name) subjectErrors.name = '请输入学科名称'
  else if (name.length > 20) subjectErrors.name = '学科名称不能超过20个字符'
  if (!icon) subjectErrors.icon = '请输入学科图标'
  else if (icon.length > 10) subjectErrors.icon = '学科图标不能超过10个字符'
  if (!description) subjectErrors.description = '请输入学科描述'
  else if (description.length > 100) subjectErrors.description = '学科描述不能超过100个字符'
  const sort = Number(subjectForm.sortOrder)
  if (!Number.isInteger(sort) || sort < 1 || sort > 999) {
    subjectErrors.sortOrder = '排序号范围为1-999'
  }
  if (!subjectForm.themeColor) subjectErrors.themeColor = '请选择主题颜色'
  return Object.keys(subjectErrors).length === 0
}

async function submitSubjectForm() {
  if (subjectSaving.value) return
  subjectFormError.value = ''
  if (!validateSubjectForm()) return
  const payload = {
    name: subjectForm.name.trim(),
    icon: subjectForm.icon.trim(),
    description: subjectForm.description.trim(),
    themeColor: subjectForm.themeColor,
    sortOrder: Number(subjectForm.sortOrder)
  }
  subjectSaving.value = true
  try {
    if (editingSubject.value) {
      await subjectsApi.update(editingSubject.value.id, payload)
      ElMessage.success(`学科 "${payload.name}" 已更新`)
    } else {
      await subjectsApi.create(payload)
      ElMessage.success(`学科 "${payload.name}" 已新增`)
    }
    subjectSaving.value = false
    subjectModalVisible.value = false
    await loadAll(true)
  } catch (error) {
    subjectFormError.value = errorMessage(error, '保存失败，请稍后重试')
  } finally {
    subjectSaving.value = false
  }
}

function handleSubjectModalKeydown(event: KeyboardEvent) {
  const target = event.target as HTMLElement | null
  if (!target) return
  if (target.tagName === 'TEXTAREA' || target.tagName === 'BUTTON') return
  if (event.key === 'Enter') {
    event.preventDefault()
    submitSubjectForm()
  }
}

// ============================
// 学科排序 / 删除
// ============================
const movingSubjectId = ref<number | null>(null)

async function moveSubject(subject: SubjectCardItem, move: 'up' | 'down') {
  if (movingSubjectId.value !== null) return
  movingSubjectId.value = subject.id
  try {
    await subjectsApi.sort(subject.id, move)
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    movingSubjectId.value = null
  }
}

async function deleteSubject(subject: SubjectCardItem) {
  const stageCount = subject.stages.length
  const questionCount = subject.questionCount
  let message: string
  if (stageCount > 0 && questionCount > 0) {
    message = `学科 "${subject.name}" 下有 ${stageCount} 个阶段和 ${questionCount.toLocaleString()} 道题目。删除后相关阶段和题目数据将失去归属。确定要删除吗？`
  } else if (stageCount > 0) {
    message = `学科 "${subject.name}" 下有 ${stageCount} 个阶段。删除后阶段将被移除。确定要删除吗？`
  } else {
    message = `确定要删除学科 "${subject.name}" 吗？此操作不可撤销。`
  }
  try {
    await ElMessageBox.confirm(message, '确认删除', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await subjectsApi.remove(subject.id)
    clearInlineState()
    ElMessage.success(`学科 "${subject.name}" 已删除`)
    await loadAll(true)
  } catch {
    // 关联内容 30007 等错误提示由请求拦截器统一处理
  }
}

// ============================
// 阶段行内新增 / 编辑
// ============================
const addingStageSubjectId = ref<number | null>(null)
const editingStage = ref<{ subjectId: number; stageId: number } | null>(null)
const stageSaving = ref(false)
const stagePendingIds = ref<Set<number>>(new Set())
const movingStageId = ref<number | null>(null)
const inlineError = ref('')
const addStageForm = reactive({
  icon: '',
  name: '',
  sortOrder: 1
})
const editStageForm = reactive({
  icon: '',
  name: '',
  sortOrder: 1
})

function clearInlineState() {
  addingStageSubjectId.value = null
  editingStage.value = null
  inlineError.value = ''
}

function nextStageSortOrder(subject: SubjectCardItem): number {
  let max = 0
  for (const stage of subject.stages) {
    if ((stage.sortOrder || 0) > max) max = stage.sortOrder || 0
  }
  return max + 1
}

function showAddStageInline(subject: SubjectCardItem) {
  if (!canAdd.value) return
  editingStage.value = null
  inlineError.value = ''
  addingStageSubjectId.value = subject.id
  addStageForm.icon = ''
  addStageForm.name = ''
  addStageForm.sortOrder = nextStageSortOrder(subject)
  nextTick(() => {
    document.getElementById('newStageName')?.focus()
  })
}

function showEditStageInline(subject: SubjectCardItem, stage: StageItem) {
  if (!canEdit.value) return
  addingStageSubjectId.value = null
  inlineError.value = ''
  editingStage.value = { subjectId: subject.id, stageId: stage.id }
  editStageForm.icon = stage.icon || ''
  editStageForm.name = stage.name
  editStageForm.sortOrder = stage.sortOrder || 1
  nextTick(() => {
    document.getElementById('editStageName')?.focus()
  })
}

function validateStageForm(form: { name: string; sortOrder: number }): boolean {
  const name = form.name.trim()
  if (!name) {
    ElMessage.warning('请输入阶段名称')
    return false
  }
  if (name.length > 50) {
    ElMessage.warning('阶段名称不能超过50个字符')
    return false
  }
  const sort = Number(form.sortOrder)
  if (!Number.isInteger(sort) || sort < 1 || sort > 999) {
    ElMessage.warning('排序号范围为1-999')
    return false
  }
  return true
}

async function submitAddStage(subject: SubjectCardItem) {
  if (stageSaving.value) return
  inlineError.value = ''
  if (!validateStageForm(addStageForm)) {
    document.getElementById('newStageName')?.focus()
    return
  }
  const name = addStageForm.name.trim()
  const icon = addStageForm.icon.trim() || DEFAULT_STAGE_ICON
  if (icon === subject.icon) {
    ElMessage.warning('阶段图标不能与所属学科图标相同')
    document.getElementById('newStageIcon')?.focus()
    return
  }
  stageSaving.value = true
  try {
    await subjectsApi.createStage(subject.id, {
      name,
      icon,
      sortOrder: Number(addStageForm.sortOrder)
    })
    addingStageSubjectId.value = null
    ElMessage.success(`阶段 "${name}" 已添加`)
    await loadAll(true)
  } catch (error) {
    inlineError.value = errorMessage(error, '添加阶段失败，请稍后重试')
  } finally {
    stageSaving.value = false
  }
}

async function submitEditStage(subject: SubjectCardItem, stage: StageItem) {
  if (stageSaving.value) return
  inlineError.value = ''
  if (!validateStageForm(editStageForm)) {
    document.getElementById('editStageName')?.focus()
    return
  }
  const name = editStageForm.name.trim()
  const icon = editStageForm.icon.trim() || DEFAULT_STAGE_ICON
  if (icon === subject.icon) {
    ElMessage.warning('阶段图标不能与所属学科图标相同')
    document.getElementById('editStageIcon')?.focus()
    return
  }
  stageSaving.value = true
  try {
    await subjectsApi.updateStage(subject.id, stage.id, {
      name,
      icon,
      sortOrder: Number(editStageForm.sortOrder)
    })
    editingStage.value = null
    ElMessage.success(`阶段 "${name}" 已更新`)
    await loadAll(true)
  } catch (error) {
    inlineError.value = errorMessage(error, '更新阶段失败，请稍后重试')
  } finally {
    stageSaving.value = false
  }
}

function cancelInlineForm() {
  clearInlineState()
}

// ============================
// 阶段启用 / 停用、排序、删除
// ============================
async function toggleStageStatus(subject: SubjectCardItem, stage: StageItem, checked: boolean) {
  if (!canEdit.value) return
  if (stagePendingIds.value.has(stage.id)) return
  const nextStatus: StageStatus = checked ? 1 : 0
  const pending = new Set(stagePendingIds.value)
  pending.add(stage.id)
  stagePendingIds.value = pending
  try {
    await subjectsApi.updateStageStatus(subject.id, stage.id, nextStatus)
    ElMessage.success(`阶段已${checked ? '启用' : '禁用'}`)
    await loadAll(true)
  } catch {
    // 失败时重新拉取，恢复开关状态
    await loadAll(true)
  } finally {
    const nextPending = new Set(stagePendingIds.value)
    nextPending.delete(stage.id)
    stagePendingIds.value = nextPending
  }
}

async function moveStage(subject: SubjectCardItem, stage: StageItem, move: 'up' | 'down') {
  if (movingStageId.value !== null || stageSaving.value) return
  movingStageId.value = stage.id
  try {
    await subjectsApi.sortStage(subject.id, stage.id, move)
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    movingStageId.value = null
  }
}

async function deleteStage(subject: SubjectCardItem, stage: StageItem) {
  const message = stage.questionCount > 0
    ? `阶段 "${stage.name}" 下有 ${stage.questionCount} 道关联题目，删除后题目将失去阶段归属。确定要删除吗？`
    : `确定要删除阶段 "${stage.name}" 吗？此操作不可撤销。`
  try {
    await ElMessageBox.confirm(message, '确认删除', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await subjectsApi.removeStage(subject.id, stage.id)
    if (editingStage.value?.stageId === stage.id) editingStage.value = null
    ElMessage.success(`阶段 "${stage.name}" 已删除`)
    await loadAll(true)
  } catch {
    // 关联题目 30007 等错误提示由请求拦截器统一处理
  }
}

// ============================
// 展示辅助
// ============================
function hexToRgba(hex: string, alpha: number): string {
  let value = (hex || '#667eea').replace('#', '')
  if (value.length === 3) {
    value = value[0] + value[0] + value[1] + value[1] + value[2] + value[2]
  }
  const r = parseInt(value.substring(0, 2), 16)
  const g = parseInt(value.substring(2, 4), 16)
  const b = parseInt(value.substring(4, 6), 16)
  if (Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b)) {
    return `rgba(102, 126, 234, ${alpha})`
  }
  return `rgba(${r}, ${g}, ${b}, ${alpha})`
}

function adjustColor(hex: string, amount: number): string {
  let value = (hex || '#667eea').replace('#', '')
  if (value.length === 3) {
    value = value[0] + value[0] + value[1] + value[1] + value[2] + value[2]
  }
  const r = Math.max(0, Math.min(255, parseInt(value.substring(0, 2), 16) + amount))
  const g = Math.max(0, Math.min(255, parseInt(value.substring(2, 4), 16) + amount))
  const b = Math.max(0, Math.min(255, parseInt(value.substring(4, 6), 16) + amount))
  if (Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b)) return '#5566cc'
  return '#' + ((1 << 24) + (r << 16) + (g << 8) + b).toString(16).slice(1)
}

function isEditingStage(subjectId: number, stageId: number): boolean {
  return editingStage.value?.subjectId === subjectId && editingStage.value?.stageId === stageId
}

function isStagePending(stageId: number): boolean {
  return stagePendingIds.value.has(stageId)
}

onMounted(() => {
  loadAll()
})
</script>

<template>
  <div class="subjects-page">
    <!-- 统计卡片 -->
    <div class="stats-grid">
      <div class="stat-card">
        <div class="stat-icon blue">🎓</div>
        <div class="stat-info">
          <h3>{{ stats.totalSubjects }}</h3>
          <p>总学科数</p>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon green">📂</div>
        <div class="stat-info">
          <h3>{{ stats.subjectsWithStages }}</h3>
          <p>有阶段的学科</p>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon orange">📁</div>
        <div class="stat-info">
          <h3>{{ stats.totalStages }}</h3>
          <p>阶段总数</p>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon purple">📝</div>
        <div class="stat-info">
          <h3>{{ stats.totalQuestions.toLocaleString() }}</h3>
          <p>题目总数</p>
        </div>
      </div>
    </div>

    <div v-if="loading" class="state-block">
      <div class="state-desc">加载中...</div>
    </div>

    <div v-else-if="loadError" class="state-block">
      <div class="state-title">学科数据加载失败</div>
      <div class="state-desc">{{ loadError }}</div>
      <button class="btn btn-secondary btn-sm" type="button" @click="loadAll()">🔄 重新加载</button>
    </div>

    <div v-else class="subjects-grid">
      <div v-for="(subject, subjectIndex) in subjects" :key="subject.id" class="subject-card">
        <div
          class="subject-card-accent"
          :style="{ background: `linear-gradient(135deg, ${subject.themeColor}, ${adjustColor(subject.themeColor, -20)})` }"
        ></div>

        <div class="subject-card-header">
          <div class="subject-card-info">
            <div
              class="subject-icon"
              :style="{ background: hexToRgba(subject.themeColor, 0.12) }"
            >
              {{ subject.icon }}
            </div>
            <div class="subject-meta">
              <div class="subject-name-row">
                <span class="subject-name-text" :title="subject.name">{{ subject.name }}</span>
                <span class="sort-badge" title="排序号">第{{ subject.sortOrder }}位</span>
              </div>
              <div class="subject-desc" :title="subject.description">{{ subject.description }}</div>
            </div>
          </div>
          <div v-if="canEdit || canDelete" class="subject-card-actions">
            <button
              class="btn-icon"
              type="button"
              title="上移"
              :disabled="!canEdit || subjectIndex === 0 || movingSubjectId === subject.id"
              @click="moveSubject(subject, 'up')"
            >
              ⬆️
            </button>
            <button
              class="btn-icon"
              type="button"
              title="下移"
              :disabled="!canEdit || subjectIndex === subjects.length - 1 || movingSubjectId === subject.id"
              @click="moveSubject(subject, 'down')"
            >
              ⬇️
            </button>
            <button
              v-if="canEdit"
              class="btn-icon"
              type="button"
              title="编辑学科"
              @click="openEditSubjectModal(subject)"
            >
              ✏️
            </button>
            <button
              v-if="canDelete"
              class="btn-icon danger"
              type="button"
              title="删除学科"
              @click="deleteSubject(subject)"
            >
              🗑️
            </button>
          </div>
        </div>

        <div class="subject-card-stats">
          <div class="subject-stat">🎬 课程 <span class="subject-stat-value">{{ subject.courseCount }}</span></div>
          <div class="subject-stat">🗺️ 路线 <span class="subject-stat-value">{{ subject.routeCount }}</span></div>
          <div class="subject-stat">📝 题目 <span class="subject-stat-value">{{ subject.questionCount.toLocaleString() }}</span></div>
        </div>

        <div class="subject-card-body">
          <div class="catalogs-section-title">
            <span>阶段</span>
            <span class="count">{{ subject.stages.length }}</span>
          </div>

          <div v-if="subject.stages.length === 0 && addingStageSubjectId !== subject.id" class="empty-catalogs">
            暂无阶段，点击下方按钮添加
          </div>

          <div v-else class="catalog-list">
            <template v-for="(stage, stageIndex) in subject.stages" :key="stage.id">
              <!-- 行内编辑 -->
              <div v-if="isEditingStage(subject.id, stage.id)" class="catalog-item catalog-inline-form is-editing">
                <input
                  id="editStageIcon"
                  v-model="editStageForm.icon"
                  type="text"
                  class="inline-input icon-input"
                  placeholder="图标"
                  maxlength="10"
                  :disabled="stageSaving"
                />
                <input
                  id="editStageName"
                  v-model="editStageForm.name"
                  type="text"
                  class="inline-input name-input"
                  placeholder="阶段名称"
                  maxlength="50"
                  :disabled="stageSaving"
                  @keydown.enter="submitEditStage(subject, stage)"
                />
                <input
                  id="editStageSort"
                  v-model.number="editStageForm.sortOrder"
                  type="number"
                  class="inline-input sort-input"
                  min="1"
                  max="999"
                  title="排序号"
                  :disabled="stageSaving"
                  @keydown.enter="submitEditStage(subject, stage)"
                />
                <div class="inline-actions">
                  <button
                    class="btn btn-sm btn-primary"
                    type="button"
                    :disabled="stageSaving"
                    @click="submitEditStage(subject, stage)"
                  >
                    {{ stageSaving ? '⏳' : '✅' }} 保存
                  </button>
                  <button
                    class="btn btn-sm btn-secondary"
                    type="button"
                    :disabled="stageSaving"
                    @click="cancelInlineForm"
                  >
                    ✕ 取消
                  </button>
                </div>
              </div>

              <!-- 阶段行 -->
              <div v-else class="catalog-item">
                <span class="catalog-item-icon">{{ stage.icon || DEFAULT_STAGE_ICON }}</span>
                <div class="catalog-item-info">
                  <div class="catalog-item-name" :title="stage.name">{{ stage.name }}</div>
                  <div class="catalog-item-meta">
                    <span class="sort-badge-sm" title="排序号">排序 {{ stage.sortOrder }}</span>
                    <span>{{ stage.questionCount }} 道题目</span>
                  </div>
                </div>
                <div class="catalog-item-actions">
                  <template v-if="canEdit">
                    <button
                      class="catalog-sm-btn"
                      type="button"
                      title="上移"
                      :disabled="stageIndex === 0 || movingStageId === stage.id"
                      @click="moveStage(subject, stage, 'up')"
                    >
                      ⬆️
                    </button>
                    <button
                      class="catalog-sm-btn"
                      type="button"
                      title="下移"
                      :disabled="stageIndex === subject.stages.length - 1 || movingStageId === stage.id"
                      @click="moveStage(subject, stage, 'down')"
                    >
                      ⬇️
                    </button>
                  </template>
                  <label
                    v-if="canEdit"
                    class="status-switch"
                    :class="{ disabled: isStagePending(stage.id) }"
                    title="启用/禁用"
                  >
                    <input
                      type="checkbox"
                      :checked="stage.status === 1"
                      :disabled="isStagePending(stage.id)"
                      @change="toggleStageStatus(subject, stage, ($event.target as HTMLInputElement).checked)"
                    />
                    <span class="slider"></span>
                  </label>
                  <button
                    v-if="canEdit"
                    class="catalog-sm-btn"
                    type="button"
                    title="编辑"
                    @click="showEditStageInline(subject, stage)"
                  >
                    ✏️
                  </button>
                  <button
                    v-if="canDelete"
                    class="catalog-sm-btn danger"
                    type="button"
                    title="删除"
                    @click="deleteStage(subject, stage)"
                  >
                    🗑️
                  </button>
                </div>
              </div>
            </template>

            <!-- 行内新增 -->
            <div v-if="addingStageSubjectId === subject.id" class="catalog-item catalog-inline-form is-adding">
              <input
                id="newStageIcon"
                v-model="addStageForm.icon"
                type="text"
                class="inline-input icon-input"
                placeholder="图标"
                maxlength="10"
                :disabled="stageSaving"
              />
              <input
                id="newStageName"
                v-model="addStageForm.name"
                type="text"
                class="inline-input name-input"
                placeholder="阶段名称"
                maxlength="50"
                :disabled="stageSaving"
                @keydown.enter="submitAddStage(subject)"
              />
              <input
                id="newStageSort"
                v-model.number="addStageForm.sortOrder"
                type="number"
                class="inline-input sort-input"
                min="1"
                max="999"
                title="排序号"
                :disabled="stageSaving"
                @keydown.enter="submitAddStage(subject)"
              />
              <div class="inline-actions">
                <button
                  class="btn btn-sm btn-primary"
                  type="button"
                  :disabled="stageSaving"
                  @click="submitAddStage(subject)"
                >
                  {{ stageSaving ? '⏳' : '✅' }} 确定
                </button>
                <button
                  class="btn btn-sm btn-secondary"
                  type="button"
                  :disabled="stageSaving"
                  @click="cancelInlineForm"
                >
                  ✕ 取消
                </button>
              </div>
            </div>
          </div>

          <div
            v-if="inlineError && (addingStageSubjectId === subject.id || editingStage?.subjectId === subject.id)"
            class="inline-error"
          >
            {{ inlineError }}
          </div>

          <button
            v-if="canAdd"
            class="add-catalog-btn"
            type="button"
            @click="showAddStageInline(subject)"
          >
            ➕ 添加阶段
          </button>
        </div>
      </div>

      <!-- 新增学科入口 -->
      <button
        v-if="canAdd"
        type="button"
        class="add-subject-card"
        @click="openAddSubjectModal"
      >
        <span class="plus-icon">＋</span>
        <span class="add-label">新增学科</span>
        <span class="add-hint">点击创建新学科</span>
      </button>
    </div>

    <!-- 新增 / 编辑学科弹窗 -->
    <div
      v-if="subjectModalVisible"
      class="modal-overlay"
      @click.self="closeSubjectModal"
    >
      <div class="modal subject-modal" @keydown="handleSubjectModalKeydown">
        <div class="modal-header">
          <h3 class="modal-title">{{ editingSubject ? '编辑学科' : '新增学科' }}</h3>
          <button
            class="modal-close"
            type="button"
            :disabled="subjectSaving"
            @click="closeSubjectModal"
          >
            ×
          </button>
        </div>
        <div class="modal-body">
          <div v-if="subjectFormError" class="form-error-banner">{{ subjectFormError }}</div>
          <div class="form-group">
            <label for="formSubjectName">学科名称 <span class="required-mark">*</span></label>
            <input
              id="formSubjectName"
              v-model="subjectForm.name"
              type="text"
              class="form-control"
              :class="{ 'has-error': subjectErrors.name }"
              placeholder="请输入学科名称"
              maxlength="20"
              autocomplete="off"
              @input="clearSubjectError('name')"
            />
            <div v-if="subjectErrors.name" class="field-error">{{ subjectErrors.name }}</div>
          </div>
          <div class="form-group">
            <label for="formSubjectIcon">学科图标（Emoji） <span class="required-mark">*</span></label>
            <input
              id="formSubjectIcon"
              v-model="subjectForm.icon"
              type="text"
              class="form-control"
              :class="{ 'has-error': subjectErrors.icon }"
              placeholder="例如：☕、🌐、🐍"
              maxlength="10"
              autocomplete="off"
              @input="clearSubjectError('icon')"
            />
            <div v-if="subjectErrors.icon" class="field-error">{{ subjectErrors.icon }}</div>
            <div v-else class="form-hint">请输入一个 Emoji 作为学科图标</div>
          </div>
          <div class="form-group">
            <label for="formSubjectDesc">学科描述 <span class="required-mark">*</span></label>
            <textarea
              id="formSubjectDesc"
              v-model="subjectForm.description"
              class="form-control"
              :class="{ 'has-error': subjectErrors.description }"
              placeholder="请输入学科描述"
              maxlength="100"
              @input="clearSubjectError('description')"
            ></textarea>
            <div v-if="subjectErrors.description" class="field-error">{{ subjectErrors.description }}</div>
          </div>
          <div class="form-group">
            <label for="formSubjectSort">排序号 <span class="required-mark">*</span></label>
            <input
              id="formSubjectSort"
              v-model.number="subjectForm.sortOrder"
              type="number"
              class="form-control"
              :class="{ 'has-error': subjectErrors.sortOrder }"
              min="1"
              max="999"
              placeholder="数字越小越靠前"
              @input="clearSubjectError('sortOrder')"
            />
            <div v-if="subjectErrors.sortOrder" class="field-error">{{ subjectErrors.sortOrder }}</div>
            <div v-else class="form-hint">数字越小排序越靠前</div>
          </div>
          <div class="form-group">
            <label>主题颜色 <span class="required-mark">*</span></label>
            <div class="color-options">
              <button
                v-for="color in SUBJECT_COLORS"
                :key="color"
                type="button"
                class="color-option"
                :class="{ selected: subjectForm.themeColor === color }"
                :style="{ background: color }"
                :title="color"
                :aria-label="`主题颜色 ${color}`"
                @click="subjectForm.themeColor = color; clearSubjectError('themeColor')"
              ></button>
            </div>
            <div v-if="subjectErrors.themeColor" class="field-error">{{ subjectErrors.themeColor }}</div>
          </div>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="subjectSaving"
            @click="closeSubjectModal"
          >
            ✕ 取消
          </button>
          <button
            class="btn btn-primary"
            type="button"
            :disabled="subjectSaving"
            @click="submitSubjectForm"
          >
            {{ subjectSaving ? '⏳ 保存中...' : editingSubject ? '💾 保存修改' : '✅ 确认新增' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.subjects-page {
  color: #303133;
}

/* 状态块 */
.state-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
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

/* 统计卡片 */
.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;
  margin-bottom: 24px;
}

.stat-card {
  background: white;
  border-radius: 12px;
  padding: 24px;
  display: flex;
  align-items: center;
  gap: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.stat-icon {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
  flex: none;
}

.stat-icon.blue {
  background: rgba(64, 158, 255, 0.1);
}

.stat-icon.green {
  background: rgba(103, 194, 58, 0.1);
}

.stat-icon.orange {
  background: rgba(230, 162, 60, 0.1);
}

.stat-icon.purple {
  background: rgba(114, 69, 209, 0.1);
}

.stat-info h3 {
  font-size: 28px;
  font-weight: 700;
  color: #303133;
  margin-bottom: 4px;
  line-height: 1.2;
}

.stat-info p {
  font-size: 13px;
  color: #909399;
}

/* 学科卡片网格 */
.subjects-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(380px, 1fr));
  gap: 24px;
}

.add-subject-card {
  min-height: 220px;
  border: 2px dashed #dcdfe6;
  border-radius: 14px;
  background: transparent;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  cursor: pointer;
  color: #909399;
  font-family: inherit;
  transition: all 0.25s ease;
}

.add-subject-card:hover {
  border-color: #409eff;
  color: #409eff;
  background: rgba(64, 158, 255, 0.04);
}

.add-subject-card .plus-icon {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: #f5f7fa;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  line-height: 1;
  transition: all 0.25s ease;
}

.add-subject-card:hover .plus-icon {
  background: rgba(64, 158, 255, 0.12);
}

.add-subject-card .add-label {
  font-size: 15px;
  font-weight: 600;
}

.add-subject-card .add-hint {
  font-size: 12px;
  color: #c0c4cc;
}

.subject-card {
  background: white;
  border-radius: 14px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
  overflow: hidden;
  transition: all 0.3s ease;
  display: flex;
  flex-direction: column;
}

.subject-card:hover {
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.1);
  transform: translateY(-2px);
}

.subject-card-accent {
  height: 6px;
  width: 100%;
}

.subject-card-header {
  padding: 20px 24px 0 24px;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.subject-card-info {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  min-width: 0;
  flex: 1;
}

.subject-icon {
  width: 52px;
  height: 52px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  flex-shrink: 0;
  margin-top: 2px;
}

.subject-meta {
  flex: 1;
  min-width: 0;
}

.subject-name-row {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 4px;
  min-width: 0;
}

.subject-name-text {
  flex: 1;
  min-width: 0;
  font-size: 18px;
  font-weight: 700;
  color: #303133;
  line-height: 1.4;
  word-break: break-word;
}

.subject-name-row .sort-badge {
  margin-left: 0;
  flex: none;
  white-space: nowrap;
  line-height: 1.6;
  margin-top: 1px;
}

.subject-desc {
  font-size: 13px;
  color: #909399;
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.subject-card-actions {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
  margin-left: 8px;
}

.subject-card-actions .btn-icon {
  width: 30px;
  height: 30px;
  border: none;
  background: #f5f7fa;
  border-radius: 8px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  color: #909399;
  transition: all 0.2s;
}

.subject-card-actions .btn-icon:hover:not(:disabled) {
  background: #e8eaed;
  color: #303133;
}

.subject-card-actions .btn-icon:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.subject-card-actions .btn-icon.danger:hover:not(:disabled) {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.subject-card-stats {
  display: flex;
  gap: 24px;
  padding: 16px 24px;
  margin-top: 12px;
}

.subject-stat {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #909399;
}

.subject-stat-value {
  font-weight: 700;
  color: #606266;
}

.subject-card-body {
  padding: 0 24px 20px 24px;
  flex: 1;
}

.catalogs-section-title {
  font-size: 13px;
  font-weight: 600;
  color: #909399;
  padding: 12px 0 8px 0;
  border-top: 1px solid #f0f2f5;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.catalogs-section-title .count {
  background: #f0f2f5;
  padding: 2px 8px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 500;
  color: #909399;
}

.catalog-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.catalog-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: #f8f9fb;
  border-radius: 10px;
  transition: all 0.2s;
}

.catalog-item:hover {
  background: #f0f2f5;
}

.catalog-item.is-adding {
  background: #ecf5ff;
}

.catalog-item.is-editing {
  background: #fdf6ec;
}

.catalog-item-icon {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: white;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  line-height: 1;
  flex-shrink: 0;
}

.catalog-item-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.catalog-item-name {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.catalog-item-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
  white-space: nowrap;
}

.catalog-item-meta .sort-badge-sm {
  margin-left: 0;
  flex: none;
}

.sort-badge {
  display: inline-block;
  font-size: 11px;
  font-weight: 500;
  color: #909399;
  background: #f4f4f5;
  padding: 1px 6px;
  border-radius: 4px;
  margin-left: 6px;
  vertical-align: middle;
}

.sort-badge-sm {
  display: inline-block;
  font-size: 10px;
  font-weight: 500;
  color: #909399;
  background: #f4f4f5;
  padding: 0 4px;
  border-radius: 3px;
  margin-left: 4px;
  vertical-align: middle;
}

.catalog-item-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

/* 状态开关 */
.status-switch {
  position: relative;
  display: inline-block;
  width: 36px;
  height: 20px;
  cursor: pointer;
  flex: none;
}

.status-switch.disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.status-switch input {
  opacity: 0;
  width: 0;
  height: 0;
}

.status-switch .slider {
  position: absolute;
  cursor: pointer;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: #dcdfe6;
  border-radius: 10px;
  transition: all 0.3s;
}

.status-switch .slider::before {
  content: '';
  position: absolute;
  width: 16px;
  height: 16px;
  left: 2px;
  top: 2px;
  background: white;
  border-radius: 50%;
  transition: all 0.3s;
}

.status-switch input:checked + .slider {
  background: #67c23a;
}

.status-switch input:checked + .slider::before {
  transform: translateX(16px);
}

.status-switch input:disabled + .slider {
  cursor: not-allowed;
}

.catalog-sm-btn {
  width: 28px;
  height: 28px;
  border: none;
  background: transparent;
  border-radius: 6px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  color: #909399;
  transition: all 0.15s;
  flex: none;
}

.catalog-sm-btn:hover:not(:disabled) {
  background: #e8eaed;
  color: #303133;
}

.catalog-sm-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.catalog-sm-btn.danger:hover:not(:disabled) {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.add-catalog-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  padding: 10px;
  border: 1.5px dashed #dcdfe6;
  border-radius: 10px;
  background: transparent;
  color: #909399;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s;
  margin-top: 8px;
  font-family: inherit;
}

.add-catalog-btn:hover {
  border-color: #409eff;
  color: #409eff;
  background: rgba(64, 158, 255, 0.04);
}

.empty-catalogs {
  text-align: center;
  padding: 20px 0 4px 0;
  color: #c0c4cc;
  font-size: 13px;
}

/* 行内表单 */
.inline-input {
  height: 32px;
  padding: 0 10px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  font-size: 13px;
  outline: none;
  font-family: inherit;
  color: #303133;
  box-sizing: border-box;
}

.inline-input:focus {
  border-color: #409eff;
}

.inline-input.icon-input {
  width: 48px;
  padding: 0 4px;
  text-align: center;
  font-size: 16px;
  flex: none;
}

.inline-input.name-input {
  flex: 1;
  min-width: 0;
}

.inline-input.sort-input {
  width: 56px;
  padding: 0 4px;
  text-align: center;
  font-size: 12px;
  flex: none;
}

.inline-actions {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}

.inline-error {
  margin-top: 8px;
  font-size: 12px;
  color: #f56c6c;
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

.form-group {
  margin-bottom: 18px;
}

.form-group:last-child {
  margin-bottom: 0;
}

.form-group label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #303133;
  margin-bottom: 6px;
}

.required-mark {
  color: #f56c6c;
}

.form-group .form-control {
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
  transition: border-color 0.2s;
  box-sizing: border-box;
  font-family: inherit;
  color: #303133;
  background: white;
}

.form-group .form-control:focus {
  border-color: #409eff;
}

.form-group .form-control.has-error {
  border-color: #f56c6c;
}

.form-group .form-hint {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

.form-group textarea.form-control {
  height: auto;
  min-height: 72px;
  padding: 10px 12px;
  resize: vertical;
}

.field-error {
  margin-top: 4px;
  font-size: 12px;
  color: #f56c6c;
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

/* 颜色选择行 */
.color-options {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.color-option {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: 2.5px solid transparent;
  cursor: pointer;
  transition: all 0.2s;
  padding: 0;
}

.color-option:hover {
  transform: scale(1.1);
}

.color-option.selected {
  border-color: #303133;
  transform: scale(1.15);
}

@media (max-width: 960px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 860px) {
  .subjects-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }

  .catalog-item.catalog-inline-form {
    flex-wrap: wrap;
  }
}
</style>
