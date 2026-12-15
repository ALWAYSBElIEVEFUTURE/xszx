<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  coursesApi,
  type CourseImportPreview,
  type CourseListItem,
  type CourseSource,
  type CourseSubjectOption,
  type SaveCoursePayload
} from '@/api/courses'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'
import type { FileErrorItem } from '@/types/api'
import PaginationJump from '@/components/PaginationJump.vue'

const PAGE_SIZE = 10
const MAX_IMPORT_FILE_SIZE = 5 * 1024 * 1024
const OTHER_SUBJECT_KEY = 'other' as const
type SubjectPick = number | typeof OTHER_SUBJECT_KEY

const userStore = useUserStore()
const permissionStore = usePermissionStore()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canAdd = computed(() => hasPermission('course:add'))
const canEdit = computed(() => hasPermission('course:edit'))
const canDelete = computed(() => hasPermission('course:delete'))

// ============================
// 统计与筛选
// ============================
const loading = ref(false)
const loadError = ref('')
const courses = ref<CourseListItem[]>([])
const total = ref(0)
const currentPage = ref(1)
const subjectOptions = ref<CourseSubjectOption[]>([])
const stats = reactive({
  totalCourses: 0,
  totalDurationHours: 0,
  subjectCount: 0
})
const brokenCoverIds = ref<Set<number>>(new Set())

const filters = reactive<{
  keyword: string
  subjectId: number | ''
  source: CourseSource | ''
}>({
  keyword: '',
  subjectId: '',
  source: ''
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

function markCoverError(id: number) {
  const next = new Set(brokenCoverIds.value)
  next.add(id)
  brokenCoverIds.value = next
}

// ============================
// 封面图片预览
// ============================
const previewImage = ref<{ url: string; name: string } | null>(null)

function openCoverPreview(course: CourseListItem) {
  if (!course.coverUrl || brokenCoverIds.value.has(course.id)) return
  previewImage.value = { url: course.coverUrl, name: course.name }
}

function closeImagePreview() {
  previewImage.value = null
}

function handlePreviewImageError() {
  ElMessage.error('封面图片加载失败')
  closeImagePreview()
}

function handlePreviewKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && previewImage.value) {
    closeImagePreview()
  }
}

let listRequestId = 0

async function loadCourses() {
  const requestId = ++listRequestId
  loading.value = true
  loadError.value = ''
  try {
    const result = await coursesApi.list({
      keyword: filters.keyword.trim() || undefined,
      subjectId: filters.subjectId === '' ? undefined : filters.subjectId,
      source: filters.source === '' ? undefined : filters.source,
      page: currentPage.value,
      pageSize: PAGE_SIZE
    })
    if (requestId !== listRequestId) return
    courses.value = result.list || []
    total.value = result.total || 0
    const maxPage = Math.max(1, Math.ceil(total.value / PAGE_SIZE))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadCourses()
    }
  } catch (error) {
    if (requestId !== listRequestId) return
    courses.value = []
    total.value = 0
    loadError.value = errorMessage(error, '课程列表加载失败，请稍后重试')
  } finally {
    if (requestId === listRequestId) loading.value = false
  }
}

let statsRequestId = 0

async function loadStats() {
  const requestId = ++statsRequestId
  try {
    const result = await coursesApi.stats()
    if (requestId !== statsRequestId) return
    stats.totalCourses = result.totalCourses ?? 0
    stats.totalDurationHours = result.totalDurationHours ?? 0
    stats.subjectCount = result.subjectCount ?? 0
    subjectOptions.value = result.subjects || []
  } catch {
    // 统计与学科字典加载失败时保留已有数据，列表单独提示错误
  }
}

async function loadAll(silent = false) {
  if (!silent) loading.value = true
  await Promise.all([loadStats(), loadCourses()])
  if (!silent) loading.value = false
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

function applyFilters() {
  if (keywordTimer) {
    clearTimeout(keywordTimer)
    keywordTimer = null
  }
  currentPage.value = 1
  loadCourses()
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
  loadCourses()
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
// 展示辅助
// ============================
function formatDuration(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined) return '-'
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours <= 0) return `${rest}min`
  return `${hours}h${rest}min`
}

function formatDurationInput(minutes: number): string {
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return `${hours}:${String(rest).padStart(2, '0')}`
}

/** 解析表单时长输入：支持「小时:分钟」与纯分钟数 */
function parseDurationInput(raw: string): number | null {
  const value = raw.trim()
  if (!value) return null
  let minutes: number
  if (/^\d+$/.test(value)) {
    minutes = Number.parseInt(value, 10)
  } else {
    const match = /^(\d+):(\d{1,2})$/.exec(value)
    if (!match) return null
    const hours = Number.parseInt(match[1], 10)
    const rest = Number.parseInt(match[2], 10)
    if (rest > 59) return null
    minutes = hours * 60 + rest
  }
  if (!Number.isInteger(minutes) || minutes <= 0 || minutes > 1_000_000) return null
  return minutes
}

function sourceLabel(source: number): string {
  return source === 2 ? '其他' : 'B站'
}

function statusLabel(status: string): string {
  if (status === 'create') return '新增'
  if (status === 'update') return '覆盖更新'
  return '警告'
}

function statusIcon(status: string): string {
  if (status === 'create') return '🆕'
  if (status === 'update') return '🔄'
  return '⚠️'
}

function formatFileSize(size: number): string {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

// ============================
// 新增 / 编辑课程弹窗
// ============================
const formVisible = ref(false)
const editingCourse = ref<CourseListItem | null>(null)
const formSubmitting = ref(false)
const formError = ref('')
const formErrors = reactive<Record<string, string>>({})
const subjectPopoverVisible = ref(false)
const subjectSelection = ref<SubjectPick[]>([])

const courseForm = reactive({
  name: '',
  bvid: '',
  coverUrl: '',
  durationInput: '',
  source: 1 as CourseSource,
  link: ''
})

const isEditMode = computed(() => editingCourse.value !== null)

function clearFormErrors() {
  Object.keys(formErrors).forEach((key) => delete formErrors[key])
}

function clearFieldError(field: string) {
  if (formErrors[field]) delete formErrors[field]
}

function resetCourseForm() {
  courseForm.name = ''
  courseForm.bvid = ''
  courseForm.coverUrl = ''
  courseForm.durationInput = ''
  courseForm.source = 1
  courseForm.link = ''
  subjectSelection.value = []
}

function openCreateModal() {
  if (!canAdd.value) return
  editingCourse.value = null
  resetCourseForm()
  clearFormErrors()
  formError.value = ''
  subjectPopoverVisible.value = false
  formVisible.value = true
}

function openEditModal(course: CourseListItem) {
  if (!canEdit.value) return
  editingCourse.value = course
  courseForm.name = course.name
  courseForm.bvid = course.bvid || ''
  courseForm.coverUrl = course.coverUrl || ''
  courseForm.durationInput = formatDurationInput(course.durationMinutes)
  courseForm.source = course.source === 2 ? 2 : 1
  courseForm.link = course.link || ''
  if (course.subjectId === null || course.subjectId === undefined) {
    subjectSelection.value = [OTHER_SUBJECT_KEY]
  } else {
    const optionIds = new Set(subjectOptions.value.map((item) => item.id))
    const picks: SubjectPick[] = [course.subjectId]
    for (const id of course.subjectIds || []) {
      if (id !== course.subjectId && optionIds.has(id) && !picks.includes(id)) {
        picks.push(id)
      }
    }
    subjectSelection.value = picks
  }
  clearFormErrors()
  formError.value = ''
  subjectPopoverVisible.value = false
  formVisible.value = true
}

function closeFormModal() {
  if (formSubmitting.value) return
  formVisible.value = false
  subjectPopoverVisible.value = false
}

function isSubjectSelected(id: number): boolean {
  return subjectSelection.value.includes(id)
}

function subjectOrderIndex(id: number): number {
  return subjectSelection.value.indexOf(id)
}

function toggleSubjectOption(id: number) {
  const current = subjectSelection.value
  if (current.includes(OTHER_SUBJECT_KEY)) {
    subjectSelection.value = [id]
  } else if (current.includes(id)) {
    subjectSelection.value = current.filter((item) => item !== id)
  } else {
    subjectSelection.value = [...current, id]
  }
  clearFieldError('subjects')
}

function removeSelectedSubject(pick: SubjectPick) {
  subjectSelection.value = subjectSelection.value.filter((item) => item !== pick)
}

function selectedSubjectName(pick: SubjectPick): string {
  if (pick === OTHER_SUBJECT_KEY) return '其他学科'
  return subjectOptions.value.find((item) => item.id === pick)?.name || `学科#${pick}`
}

function parseSelectedSubjects(): { subjectId: number | null; subjectIds: number[] } {
  const selection = subjectSelection.value
  if (selection.length === 0 || selection[0] === OTHER_SUBJECT_KEY) {
    return { subjectId: null, subjectIds: [] }
  }
  const subjectId = selection[0] as number
  const subjectIds = selection.slice(1).filter((item): item is number => item !== OTHER_SUBJECT_KEY)
  return { subjectId, subjectIds }
}

function validateCourseForm(): boolean {
  clearFormErrors()
  const errors: Record<string, string> = {}
  const name = courseForm.name.trim()
  const bvid = courseForm.bvid.trim()
  const coverUrl = courseForm.coverUrl.trim()
  const link = courseForm.link.trim()

  if (!name) {
    errors.name = '请输入课程名称'
  } else if (name.length > 100) {
    errors.name = '课程名称不能超过100个字符'
  }
  if (bvid.length > 20) {
    errors.bvid = 'BV号不能超过20个字符'
  }
  if (coverUrl.length > 500) {
    errors.coverUrl = '封面地址不能超过500个字符'
  }
  if (!courseForm.durationInput.trim()) {
    errors.durationInput = '请输入时长'
  } else if (parseDurationInput(courseForm.durationInput) === null) {
    errors.durationInput = '时长格式不正确，请使用 小时:分钟（例如 75:12）或分钟数'
  }
  if (subjectSelection.value.length === 0) {
    errors.subjects = '请选择所属学科'
  }
  if (link.length > 500) {
    errors.link = '课程链接不能超过500个字符'
  }
  Object.assign(formErrors, errors)
  return Object.keys(errors).length === 0
}

function applyServerFieldErrors(error: unknown) {
  if (error instanceof ApiError && error.code === 30001) {
    formErrors.bvid = error.message || 'BV号已存在'
    return
  }
  if (!(error instanceof ApiError) || !error.fieldErrors) return
  for (const item of error.fieldErrors) {
    const key = item.field === 'durationMinutes' ? 'durationInput' : item.field
    if (
      key === 'name' ||
      key === 'bvid' ||
      key === 'coverUrl' ||
      key === 'durationInput' ||
      key === 'link'
    ) {
      if (!formErrors[key]) formErrors[key] = item.reason
    }
  }
}

async function submitCourseForm() {
  if (formSubmitting.value) return
  formError.value = ''
  if (!validateCourseForm()) return
  const durationMinutes = parseDurationInput(courseForm.durationInput)
  if (durationMinutes === null) return
  const { subjectId, subjectIds } = parseSelectedSubjects()
  const payload: SaveCoursePayload = {
    name: courseForm.name.trim(),
    bvid: courseForm.bvid.trim() || null,
    coverUrl: courseForm.coverUrl.trim() || null,
    durationMinutes,
    source: courseForm.source,
    link: courseForm.link.trim() || null,
    subjectId,
    subjectIds
  }
  formSubmitting.value = true
  try {
    if (editingCourse.value) {
      await coursesApi.update(editingCourse.value.id, payload)
      ElMessage.success('课程已更新')
    } else {
      await coursesApi.create(payload)
      ElMessage.success('课程已新增')
      currentPage.value = 1
    }
    formSubmitting.value = false
    formVisible.value = false
    subjectPopoverVisible.value = false
    await loadAll(true)
  } catch (error) {
    applyServerFieldErrors(error)
    formError.value = errorMessage(error, '保存失败，请稍后重试')
  } finally {
    formSubmitting.value = false
  }
}

function handleFormModalKeydown(event: KeyboardEvent) {
  const target = event.target as HTMLElement | null
  if (!target) return
  if (target.tagName === 'TEXTAREA' || target.tagName === 'BUTTON' || target.tagName === 'A') return
  if (event.key === 'Enter') {
    event.preventDefault()
    submitCourseForm()
  }
}

// ============================
// 删除课程
// ============================
const deletingId = ref<number | null>(null)

async function handleDeleteCourse(course: CourseListItem) {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(`确定要删除课程「${course.name}」吗？此操作不可恢复。`, '确认删除', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  deletingId.value = course.id
  try {
    await coursesApi.remove(course.id)
    ElMessage.success('课程已删除')
    await loadAll(true)
  } catch {
    // 被路线引用 30007 等错误提示由请求拦截器统一处理
  } finally {
    deletingId.value = null
  }
}

// ============================
// Excel 批量导入
// ============================
const importVisible = ref(false)
const importFile = ref<File | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const previewLoading = ref(false)
const previewError = ref('')
const importFileErrors = ref<FileErrorItem[]>([])
const importPreview = ref<CourseImportPreview | null>(null)
const confirmingImport = ref(false)
const importSubmitError = ref('')
const downloadingTemplate = ref(false)

function resetImportState() {
  importFile.value = null
  importPreview.value = null
  importFileErrors.value = []
  previewError.value = ''
  importSubmitError.value = ''
  previewLoading.value = false
  confirmingImport.value = false
}

function openImportModal() {
  if (!canAdd.value) return
  resetImportState()
  importVisible.value = true
}

function closeImportModal() {
  if (previewLoading.value || confirmingImport.value) return
  importVisible.value = false
  resetImportState()
}

function triggerFilePicker() {
  if (previewLoading.value || confirmingImport.value) return
  fileInputRef.value?.click()
}

function handleImportFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const lowerName = file.name.toLowerCase()
  if (!lowerName.endsWith('.xlsx') && !lowerName.endsWith('.xls')) {
    ElMessage.error('仅支持 .xlsx / .xls 格式的 Excel 文件')
    return
  }
  if (file.size > MAX_IMPORT_FILE_SIZE) {
    ElMessage.error('文件大小不能超过5MB')
    return
  }
  importFile.value = file
  importPreview.value = null
  importFileErrors.value = []
  previewError.value = ''
  importSubmitError.value = ''
}

async function downloadTemplate() {
  if (downloadingTemplate.value) return
  downloadingTemplate.value = true
  try {
    await coursesApi.downloadTemplate()
    ElMessage.success('导入模板已下载')
  } catch (error) {
    ElMessage.error(errorMessage(error, '模板下载失败，请稍后重试'))
  } finally {
    downloadingTemplate.value = false
  }
}

async function runImportPreview() {
  if (!importFile.value || previewLoading.value || confirmingImport.value) return
  previewLoading.value = true
  importPreview.value = null
  importFileErrors.value = []
  previewError.value = ''
  importSubmitError.value = ''
  try {
    importPreview.value = await coursesApi.importPreview(importFile.value)
  } catch (error) {
    if (error instanceof ApiError && error.fileErrors && error.fileErrors.length > 0) {
      importFileErrors.value = error.fileErrors
    } else {
      previewError.value = errorMessage(error, '文件解析失败，请稍后重试')
    }
  } finally {
    previewLoading.value = false
  }
}

async function confirmImport() {
  if (!importPreview.value || confirmingImport.value) return
  importSubmitError.value = ''
  confirmingImport.value = true
  try {
    const result = await coursesApi.importConfirm(importPreview.value.previewToken)
    ElMessage.success(`导入成功：新增 ${result.createCount} 门，更新 ${result.updateCount} 门`)
    confirmingImport.value = false
    importVisible.value = false
    resetImportState()
    currentPage.value = 1
    await loadAll(true)
  } catch (error) {
    importSubmitError.value = errorMessage(error, '导入失败，请稍后重试')
    if (error instanceof ApiError && error.code === 10003) {
      importPreview.value = null
    }
  } finally {
    confirmingImport.value = false
  }
}

onMounted(() => {
  window.addEventListener('keydown', handlePreviewKeydown)
  loadAll()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handlePreviewKeydown)
  if (keywordTimer) clearTimeout(keywordTimer)
})
</script>

<template>
  <div class="courses-page">
    <!-- 统计卡片 -->
    <div class="course-stats-bar">
      <div class="course-stat-card">
        <div class="course-stat-icon blue">🎬</div>
        <div class="course-stat-info">
          <h3>{{ stats.totalCourses }}</h3>
          <p>课程总数</p>
        </div>
      </div>
      <div class="course-stat-card">
        <div class="course-stat-icon green">⏱️</div>
        <div class="course-stat-info">
          <h3>{{ stats.totalDurationHours }}h</h3>
          <p>总时长</p>
        </div>
      </div>
      <div class="course-stat-card">
        <div class="course-stat-icon orange">📂</div>
        <div class="course-stat-info">
          <h3>{{ stats.subjectCount }} 个</h3>
          <p>关联学科</p>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="toolbar">
          <input
            v-model="filters.keyword"
            type="text"
            class="search-input"
            placeholder="搜索课程标题..."
            @input="handleKeywordInput"
            @keyup.enter="handleKeywordEnter"
          />
          <select v-model="filters.subjectId" class="filter-select" @change="applyFilters">
            <option value="">全部学科</option>
            <option v-for="subject in subjectOptions" :key="subject.id" :value="subject.id">
              {{ subject.name }}
            </option>
          </select>
          <select v-model="filters.source" class="filter-select" @change="applyFilters">
            <option value="">全部来源</option>
            <option :value="1">B站</option>
            <option :value="2">其他</option>
          </select>
        </div>
        <div class="header-actions">
          <button v-if="canAdd" class="btn btn-primary" type="button" @click="openCreateModal">
            ➕ 新增课程
          </button>
          <button v-if="canAdd" class="btn btn-secondary" type="button" @click="openImportModal">
            📋 批量导入
          </button>
        </div>
      </div>

      <div v-if="loadError" class="table-error">
        <span>{{ loadError }}</span>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadAll()">🔄 重新加载</button>
      </div>

      <div class="table-wrapper">
        <table class="table">
          <thead>
            <tr>
              <th style="width: 80px">序号</th>
              <th style="width: 200px">封面</th>
              <th style="min-width: 260px">课程名称</th>
              <th style="width: 150px">BV号</th>
              <th style="width: 130px">时长</th>
              <th style="min-width: 200px">学科</th>
              <th style="width: 90px">来源</th>
              <th style="width: 180px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading">
              <td colspan="8">
                <div class="empty-state">
                  <p>加载中...</p>
                </div>
              </td>
            </tr>
            <tr v-else-if="courses.length === 0">
              <td colspan="8">
                <div class="empty-state">
                  <div class="empty-icon">🎬</div>
                  <p>暂无匹配的课程，试试调整筛选条件</p>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="(course, index) in courses" :key="course.id">
                <td class="index-cell">{{ (currentPage - 1) * PAGE_SIZE + index + 1 }}</td>
                <td>
                  <img
                    v-if="course.coverUrl && !brokenCoverIds.has(course.id)"
                    class="course-thumb clickable"
                    :src="course.coverUrl"
                    :alt="course.name"
                    title="点击查看大图"
                    referrerpolicy="no-referrer"
                    @click="openCoverPreview(course)"
                    @error="markCoverError(course.id)"
                  />
                  <div v-else class="course-thumb placeholder">无封面</div>
                </td>
                <td>
                  <div class="course-title-cell" :title="course.name">
                    <a
                      v-if="course.link"
                      :href="course.link"
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      {{ course.name }}
                    </a>
                    <span v-else>{{ course.name }}</span>
                  </div>
                </td>
                <td>
                  <span v-if="course.bvid" class="bv-tag">{{ course.bvid }}</span>
                  <span v-else class="muted-text">-</span>
                </td>
                <td>
                  <span class="duration-text" :title="`${course.durationMinutes} 分钟`">
                    {{ formatDuration(course.durationMinutes) }}
                  </span>
                </td>
                <td>
                  <div class="subject-tags">
                    <span
                      v-if="course.subjectId === null || course.subjectId === undefined"
                      class="subject-tag other"
                    >
                      其他学科
                    </span>
                    <span
                      v-for="(subject, subjectIndex) in course.subjects"
                      :key="subject.id"
                      class="subject-tag"
                      :title="
                        subjectIndex === 0 && course.subjectId !== null ? `${subject.name}（主学科）` : subject.name
                      "
                    >
                      {{ subject.name }}
                    </span>
                  </div>
                </td>
                <td>
                  <span class="source-text">{{ sourceLabel(course.source) }}</span>
                </td>
                <td>
                  <div class="operation-btns">
                    <button
                      v-if="canEdit"
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openEditModal(course)"
                    >
                      ✏️ 编辑
                    </button>
                    <button
                      v-if="canDelete"
                      class="btn btn-danger btn-sm"
                      type="button"
                      :disabled="deletingId === course.id"
                      @click="handleDeleteCourse(course)"
                    >
                      {{ deletingId === course.id ? '⏳ 删除中...' : '🗑️ 删除' }}
                    </button>
                    <span v-if="!canEdit && !canDelete" class="muted-text">-</span>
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

    <!-- 新增 / 编辑课程弹窗 -->
    <div v-if="formVisible" class="modal-overlay" @click.self="closeFormModal">
      <div class="modal modal-form" @keydown="handleFormModalKeydown">
        <div class="modal-header">
          <h3 class="modal-title">{{ isEditMode ? '编辑课程' : '新增课程' }}</h3>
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
          <div class="form-group">
            <label for="courseName">课程名称 <span class="required">*</span></label>
            <input
              id="courseName"
              v-model="courseForm.name"
              type="text"
              class="form-control"
              :class="{ invalid: formErrors.name }"
              placeholder="请输入课程名称"
              maxlength="100"
              autocomplete="off"
              @input="clearFieldError('name')"
            />
            <div v-if="formErrors.name" class="field-error">{{ formErrors.name }}</div>
          </div>
          <div class="form-row">
            <div class="form-group">
              <label for="courseBvid">BV号</label>
              <input
                id="courseBvid"
                v-model="courseForm.bvid"
                type="text"
                class="form-control"
                :class="{ invalid: formErrors.bvid }"
                placeholder="例如：BV17F411T7Ao"
                maxlength="20"
                autocomplete="off"
                @input="clearFieldError('bvid')"
              />
              <div v-if="formErrors.bvid" class="field-error">{{ formErrors.bvid }}</div>
              <div v-else class="form-hint">选填，全库唯一</div>
            </div>
            <div class="form-group">
              <label for="courseSource">来源</label>
              <select
                id="courseSource"
                v-model.number="courseForm.source"
                class="form-control"
                @change="clearFieldError('source')"
              >
                <option :value="1">B站</option>
                <option :value="2">其他</option>
              </select>
            </div>
          </div>
          <div class="form-row">
            <div class="form-group">
              <label for="courseDuration">时长 <span class="required">*</span></label>
              <input
                id="courseDuration"
                v-model="courseForm.durationInput"
                type="text"
                class="form-control"
                :class="{ invalid: formErrors.durationInput }"
                placeholder="格式 小时:分钟，例如 75:12"
                autocomplete="off"
                @input="clearFieldError('durationInput')"
              />
              <div v-if="formErrors.durationInput" class="field-error">
                {{ formErrors.durationInput }}
              </div>
              <div v-else class="form-hint">格式：小时:分钟，例如 75:12（也支持直接填分钟数）</div>
            </div>
            <div class="form-group">
              <label>所属学科 <span class="required">*</span></label>
              <el-popover
                v-model:visible="subjectPopoverVisible"
                placement="bottom-start"
                :width="380"
                trigger="click"
                popper-class="course-subject-popover"
              >
                <template #reference>
                  <div
                    class="subject-picker-trigger"
                    :class="{ invalid: formErrors.subjects }"
                    tabindex="0"
                  >
                    <div v-if="subjectSelection.length > 0" class="subject-picker-tags">
                      <span
                        v-for="(pick, pickIndex) in subjectSelection"
                        :key="pick"
                        class="picked-tag"
                        :class="{ other: pick === OTHER_SUBJECT_KEY }"
                      >
                        <span v-if="pickIndex === 0" class="primary-mark">主</span>
                        {{ selectedSubjectName(pick) }}
                        <button
                          type="button"
                          class="tag-remove"
                          aria-label="移除学科"
                          @click.stop="removeSelectedSubject(pick)"
                        >
                          ×
                        </button>
                      </span>
                    </div>
                    <span v-else class="subject-placeholder">— 请选择学科 —</span>
                    <span class="picker-arrow">▾</span>
                  </div>
                </template>
                <div class="subject-option-panel">
                  <button
                    v-for="subject in subjectOptions"
                    :key="subject.id"
                    type="button"
                    class="subject-option-item"
                    :class="{ selected: isSubjectSelected(subject.id) }"
                    @click="toggleSubjectOption(subject.id)"
                  >
                    <span class="option-check">
                      {{ isSubjectSelected(subject.id) ? '☑' : '☐' }}
                    </span>
                    <span class="option-name">{{ subject.name }}</span>
                    <span
                      v-if="isSubjectSelected(subject.id)"
                      class="option-order"
                    >
                      {{
                        subjectOrderIndex(subject.id) === 0
                          ? '主学科'
                          : `关联 ${subjectOrderIndex(subject.id)}`
                      }}
                    </span>
                  </button>
                  <div class="subject-popover-hint">
                    按选择顺序，第一个为主学科，其余为关联学科
                  </div>
                </div>
              </el-popover>
              <div v-if="formErrors.subjects" class="field-error">{{ formErrors.subjects }}</div>
              <div v-else class="form-hint">可多选，按选择顺序区分主学科与关联学科</div>
            </div>
          </div>
          <div class="form-group">
            <label for="courseCover">封面图片 URL</label>
            <input
              id="courseCover"
              v-model="courseForm.coverUrl"
              type="text"
              class="form-control"
              :class="{ invalid: formErrors.coverUrl }"
              placeholder="请输入封面图片URL"
              maxlength="500"
              autocomplete="off"
              @input="clearFieldError('coverUrl')"
            />
            <div v-if="formErrors.coverUrl" class="field-error">{{ formErrors.coverUrl }}</div>
          </div>
          <div class="form-group">
            <label for="courseLink">课程链接</label>
            <input
              id="courseLink"
              v-model="courseForm.link"
              type="text"
              class="form-control"
              :class="{ invalid: formErrors.link }"
              placeholder="请输入课程完整链接"
              maxlength="500"
              autocomplete="off"
              @input="clearFieldError('link')"
            />
            <div v-if="formErrors.link" class="field-error">{{ formErrors.link }}</div>
          </div>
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
            @click="submitCourseForm"
          >
            {{ formSubmitting ? '⏳ 保存中...' : '💾 保存' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 批量导入弹窗 -->
    <div v-if="importVisible" class="modal-overlay" @click.self="closeImportModal">
      <div class="modal modal-import">
        <div class="modal-header">
          <h3 class="modal-title">批量导入B站课程</h3>
          <button
            class="modal-close"
            type="button"
            :disabled="previewLoading || confirmingImport"
            @click="closeImportModal"
          >
            ×
          </button>
        </div>
        <div class="modal-body">
          <div class="import-format-box">
            <div class="format-title">📋 导入格式说明</div>
            <div class="format-line">
              支持 <strong>.xlsx / .xls</strong> 文件，单次最多 <strong>2000</strong> 行，文件大小
              ≤ <strong>5MB</strong>；按表头名识别列，列顺序可变。
            </div>
            <div class="format-line">
              表头：<code>课程名称｜所属学科｜来源｜时长（分钟）｜BV号｜封面｜播放链接</code>
            </div>
            <div class="format-line">
              必需列：<strong>课程名称</strong>、<strong>时长（分钟）</strong>；其余为可选列。
              「所属学科」可选多个学科（中英文逗号分隔，第一个为主学科）；「来源」填 B站 或 其他（留空默认
              B站）；「时长（分钟）」填整数分钟数。
            </div>
            <div class="format-actions">
              <button
                class="btn btn-secondary btn-sm"
                type="button"
                :disabled="downloadingTemplate || previewLoading || confirmingImport"
                @click="downloadTemplate"
              >
                {{ downloadingTemplate ? '⏳ 下载中...' : '📥 下载导入模板' }}
              </button>
            </div>
          </div>

          <!-- 选择文件 -->
          <div class="import-upload-row">
            <input
              ref="fileInputRef"
              type="file"
              class="hidden-file-input"
              accept=".xlsx,.xls"
              @change="handleImportFileChange"
            />
            <button
              class="btn btn-secondary"
              type="button"
              :disabled="previewLoading || confirmingImport"
              @click="triggerFilePicker"
            >
              📁 {{ importFile ? '重新选择文件' : '选择 Excel 文件' }}
            </button>
            <span v-if="importFile" class="selected-file" :title="importFile.name">
              {{ importFile.name }}（{{ formatFileSize(importFile.size) }}）
            </span>
            <span v-else class="selected-file is-empty">未选择文件</span>
          </div>

          <div v-if="previewError" class="form-error-banner">{{ previewError }}</div>

          <!-- 行级校验错误 -->
          <div v-if="importFileErrors.length > 0" class="import-error-panel">
            <div class="import-error-title">
              ❌ 发现 {{ importFileErrors.length }} 处错误，整份文件未导入，请修正后重新上传：
            </div>
            <div class="import-error-list">
              <table class="preview-table">
                <thead>
                  <tr>
                    <th style="width: 70px">行号</th>
                    <th style="width: 130px">字段</th>
                    <th>原因</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(item, index) in importFileErrors" :key="`${item.row}-${item.field}-${index}`">
                    <td>第 {{ item.row }} 行</td>
                    <td>{{ item.field }}</td>
                    <td class="error-reason">{{ item.reason }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <!-- 预览结果 -->
          <template v-if="importPreview">
            <div class="preview-summary">
              <span>
                共解析 <strong>{{ importPreview.totalCount }}</strong> 条：
                新增 <strong class="text-success">{{ importPreview.createCount }}</strong> 条，
                覆盖更新 <strong class="text-primary">{{ importPreview.updateCount }}</strong> 条，
                警告 <strong class="text-warning">{{ importPreview.warningCount }}</strong> 条
                <span class="summary-note">（警告行仍会照常导入，重复 BV号的前行除外）</span>
              </span>
            </div>
            <div v-if="importPreview.referencedCourseCount > 0" class="preview-route-tip">
              ⚠️ 其中 {{ importPreview.referencedCourseCount }} 门课程已被
              {{ importPreview.referencedRouteCount }} 条学习路线引用，覆盖更新将放行，不影响学习路线与学习完成记录。
            </div>
            <div class="preview-table-wrap">
              <table class="preview-table">
                <thead>
                  <tr>
                    <th style="width: 60px">#</th>
                    <th>课程名称</th>
                    <th style="width: 90px">时长</th>
                    <th style="width: 140px">学科</th>
                    <th style="width: 60px">来源</th>
                    <th style="width: 130px">BV号</th>
                    <th style="width: 180px">状态</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in importPreview.rows" :key="row.row">
                    <td>{{ row.row }}</td>
                    <td class="preview-name" :title="row.name">{{ row.name }}</td>
                    <td>{{ row.durationMinutes ? formatDuration(row.durationMinutes) : '-' }}</td>
                    <td>{{ row.subjectText || '其他学科' }}</td>
                    <td>{{ row.sourceLabel }}</td>
                    <td>{{ row.bvid || '-' }}</td>
                    <td>
                      <span class="preview-status" :class="row.status">
                        {{ statusIcon(row.status) }} {{ statusLabel(row.status) }}
                      </span>
                      <div v-if="row.reason" class="preview-reason">{{ row.reason }}</div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-if="importPreview.totalCount > importPreview.rows.length" class="preview-limit">
              仅展示前 {{ importPreview.rows.length }} 行，共 {{ importPreview.totalCount }} 行
            </div>
            <div v-if="importSubmitError" class="form-error-banner import-submit-error">
              {{ importSubmitError }}
            </div>
          </template>

          <div v-if="previewLoading" class="import-loading">⏳ 正在解析并校验 Excel，请稍候...</div>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="previewLoading || confirmingImport"
            @click="closeImportModal"
          >
            ✕ 取消
          </button>
          <template v-if="!importPreview">
            <button
              class="btn btn-primary"
              type="button"
              :disabled="!importFile || previewLoading || confirmingImport"
              @click="runImportPreview"
            >
              {{ previewLoading ? '⏳ 解析中...' : '🔍 解析并预览' }}
            </button>
          </template>
          <template v-else>
            <button
              class="btn btn-primary"
              type="button"
              :disabled="confirmingImport || previewLoading"
              @click="confirmImport"
            >
              {{ confirmingImport ? '⏳ 导入中...' : '✅ 确认导入' }}
            </button>
          </template>
        </div>
      </div>
    </div>

    <!-- 封面图片预览 -->
    <div
      v-if="previewImage"
      class="image-preview-overlay"
      @click.self="closeImagePreview"
    >
      <button
        class="image-preview-close"
        type="button"
        title="关闭预览（Esc）"
        aria-label="关闭预览"
        @click="closeImagePreview"
      >
        ×
      </button>
      <div class="image-preview-content">
        <img
          class="image-preview-img"
          :src="previewImage.url"
          :alt="previewImage.name"
          referrerpolicy="no-referrer"
          @error="handlePreviewImageError"
        />
        <div class="image-preview-caption">{{ previewImage.name }}</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.courses-page {
  color: #303133;
}

/* 统计卡片 */
.course-stats-bar {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-bottom: 24px;
}

.course-stat-card {
  background: white;
  border-radius: 12px;
  padding: 20px;
  display: flex;
  align-items: center;
  gap: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.course-stat-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  flex: none;
}

.course-stat-icon.blue {
  background: rgba(64, 158, 255, 0.1);
}

.course-stat-icon.green {
  background: rgba(103, 194, 58, 0.1);
}

.course-stat-icon.orange {
  background: rgba(230, 162, 60, 0.1);
}

.course-stat-info h3 {
  font-size: 24px;
  font-weight: 700;
  color: #303133;
  line-height: 1.2;
}

.course-stat-info p {
  font-size: 13px;
  color: #909399;
  margin-top: 2px;
}

/* 卡片与工具栏 */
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

.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.search-input {
  width: 240px;
  padding: 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
  transition: border-color 0.2s;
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
  gap: 10px;
  flex-wrap: wrap;
}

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
  white-space: nowrap;
  font-family: inherit;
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

.table-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 16px 24px 0;
  padding: 12px 16px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.08);
  color: #f56c6c;
  font-size: 13px;
}

/* 表格 */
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
  padding: 14px 8px;
  text-align: center;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  vertical-align: middle;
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

.index-cell {
  font-size: 13px;
  color: #909399;
}

.course-thumb {
  width: 180px;
  height: 100px;
  border-radius: 6px;
  object-fit: cover;
  display: inline-block;
  background: #f5f7fa;
  vertical-align: middle;
}

.course-thumb.clickable {
  cursor: zoom-in;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.course-thumb.clickable:hover {
  transform: scale(1.03);
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.16);
}

/* 封面图片预览 */
.image-preview-overlay {
  position: fixed;
  inset: 0;
  z-index: 2000;
  background: rgba(0, 0, 0, 0.78);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
}

.image-preview-close {
  position: absolute;
  top: 20px;
  right: 24px;
  width: 40px;
  height: 40px;
  border: none;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.16);
  color: white;
  font-size: 26px;
  line-height: 1;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background 0.2s;
  z-index: 1;
}

.image-preview-close:hover {
  background: rgba(255, 255, 255, 0.3);
}

.image-preview-content {
  max-width: 92vw;
  max-height: 90vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.image-preview-img {
  max-width: 92vw;
  max-height: 80vh;
  object-fit: contain;
  border-radius: 8px;
  background: white;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.45);
  display: block;
}

.image-preview-caption {
  color: rgba(255, 255, 255, 0.88);
  font-size: 14px;
  line-height: 1.5;
  text-align: center;
  max-width: 80vw;
  word-break: break-word;
}

.course-thumb.placeholder {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: #909399;
}

.course-title-cell {
  max-width: 320px;
  margin: 0 auto;
  font-weight: 500;
  line-height: 1.5;
  word-break: break-word;
}

.course-title-cell a {
  color: #409eff;
  text-decoration: none;
}

.course-title-cell a:hover {
  text-decoration: underline;
  color: #337ecc;
}

.bv-tag {
  display: inline-block;
  padding: 3px 8px;
  border-radius: 4px;
  background: rgba(64, 158, 255, 0.08);
  color: #409eff;
  font-size: 12px;
  font-family: monospace;
}

.duration-text {
  font-size: 13px;
  color: #606266;
  font-family: monospace;
}

.subject-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
  justify-content: center;
}

.subject-tag {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.subject-tag.other {
  background: rgba(144, 147, 153, 0.1);
  color: #909399;
}

.source-text {
  font-size: 13px;
  color: #606266;
}

.muted-text {
  color: #c0c4cc;
  font-size: 13px;
}

.operation-btns {
  display: flex;
  gap: 8px;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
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

/* 分页 */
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
  max-height: 88vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.15);
}

.modal-form {
  max-width: 660px;
}

.modal-import {
  max-width: 900px;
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

.modal-close:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.modal-body {
  padding: 24px;
  max-height: calc(88vh - 140px);
  overflow-y: auto;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex: none;
}

/* 表单 */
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

.form-group > label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #606266;
  margin-bottom: 6px;
}

.form-group .required {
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
  font-family: inherit;
}

.form-control:focus {
  border-color: #409eff;
}

.form-control.invalid {
  border-color: #f56c6c;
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

/* 学科多选 */
.subject-picker-trigger {
  min-height: 40px;
  padding: 6px 30px 6px 10px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  background: white;
  cursor: pointer;
  position: relative;
  display: flex;
  align-items: center;
  box-sizing: border-box;
  transition: border-color 0.2s;
}

.subject-picker-trigger:hover {
  border-color: #c0c4cc;
}

.subject-picker-trigger.invalid {
  border-color: #f56c6c;
}

.subject-picker-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.picked-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px 2px 6px;
  border-radius: 4px;
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
  font-size: 12px;
  line-height: 1.5;
}

.picked-tag.other {
  background: rgba(144, 147, 153, 0.12);
  color: #909399;
}

.primary-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  border-radius: 3px;
  background: #67c23a;
  color: white;
  font-size: 10px;
  font-weight: 600;
}

.tag-remove {
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  font-size: 14px;
  line-height: 1;
  padding: 0 2px;
  opacity: 0.7;
}

.tag-remove:hover {
  opacity: 1;
}

.subject-placeholder {
  color: #c0c4cc;
  font-size: 14px;
}

.picker-arrow {
  position: absolute;
  right: 12px;
  top: 50%;
  transform: translateY(-50%);
  color: #909399;
  font-size: 12px;
}

.subject-option-panel {
  max-height: 300px;
  overflow-y: auto;
}

.subject-option-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  cursor: pointer;
  font-family: inherit;
  font-size: 14px;
  color: #303133;
  text-align: left;
}

.subject-option-item:hover {
  background: #f5f7fa;
}

.subject-option-item.selected {
  color: #409eff;
  background: rgba(64, 158, 255, 0.06);
}

.option-check {
  width: 16px;
  flex: none;
  text-align: center;
  color: #409eff;
}

.option-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.option-order {
  font-size: 11px;
  color: #909399;
  flex: none;
}

.subject-popover-hint {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid #f0f2f5;
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}

/* 批量导入 */
.import-format-box {
  background: #f5f7fa;
  border-radius: 8px;
  padding: 14px 16px;
  font-size: 13px;
  line-height: 1.8;
  color: #606266;
  margin-bottom: 16px;
}

.format-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}

.format-line code {
  display: inline-block;
  background: #1d1e2c;
  color: #a8e6cf;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-family: 'Courier New', monospace;
}

.format-actions {
  margin-top: 8px;
}

.import-upload-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.hidden-file-input {
  display: none;
}

.selected-file {
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}

.selected-file.is-empty {
  color: #909399;
}

.import-loading {
  text-align: center;
  padding: 32px 0;
  color: #909399;
  font-size: 14px;
}

.import-error-panel {
  border: 1px solid rgba(245, 108, 108, 0.35);
  background: rgba(245, 108, 108, 0.04);
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 16px;
}

.import-error-title {
  font-size: 13px;
  font-weight: 600;
  color: #f56c6c;
  margin-bottom: 8px;
}

.import-error-list {
  max-height: 220px;
  overflow-y: auto;
}

.import-error-list .preview-table td {
  text-align: left;
}

.import-error-list .preview-table th {
  text-align: left;
}

.error-reason {
  color: #f56c6c;
}

.preview-summary {
  padding: 10px 14px;
  border-radius: 8px;
  background: #f0f9eb;
  font-size: 14px;
  color: #303133;
  margin-bottom: 10px;
  line-height: 1.6;
}

.summary-note {
  font-size: 12px;
  color: #909399;
}

.text-success {
  color: #67c23a;
}

.text-primary {
  color: #409eff;
}

.text-warning {
  color: #e6a23c;
}

.preview-route-tip {
  padding: 8px 14px;
  border-radius: 8px;
  background: rgba(230, 162, 60, 0.1);
  color: #b88230;
  font-size: 13px;
  line-height: 1.5;
  margin-bottom: 10px;
}

.preview-table-wrap {
  max-height: 320px;
  overflow: auto;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
}

.preview-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.preview-table th {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: 8px 10px;
  background: #f5f7fa;
  color: #606266;
  font-weight: 600;
  border-bottom: 1px solid #e4e7ed;
  text-align: center;
  white-space: nowrap;
}

.preview-table td {
  padding: 8px 10px;
  border-bottom: 1px solid #f0f2f5;
  color: #303133;
  text-align: center;
  vertical-align: top;
}

.preview-name {
  text-align: left !important;
  max-width: 260px;
  word-break: break-word;
}

.preview-status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.preview-status.create {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.preview-status.update {
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.preview-status.warning {
  background: rgba(230, 162, 60, 0.12);
  color: #b88230;
}

.preview-reason {
  margin-top: 4px;
  font-size: 11px;
  color: #b88230;
  line-height: 1.4;
  white-space: normal;
  text-align: left;
}

.preview-limit {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
}

.import-submit-error {
  margin-top: 12px;
  margin-bottom: 0;
}

@media (max-width: 960px) {
  .course-stats-bar {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .course-stats-bar {
    grid-template-columns: 1fr;
  }

  .card-header {
    align-items: stretch;
  }

  .toolbar {
    flex-direction: column;
    align-items: stretch;
  }

  .search-input {
    width: 100%;
  }

  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
