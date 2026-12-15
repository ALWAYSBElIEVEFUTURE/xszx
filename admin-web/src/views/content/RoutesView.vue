<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  routesApi,
  type RouteCandidateCourse,
  type RouteCandidateGroup,
  type RouteCourseItem,
  type RouteDetail,
  type RouteListItem,
  type RouteStatus,
  type RouteSubjectOption,
  type SaveRoutePayload
} from '@/api/routes'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const permissionStore = usePermissionStore()
const routeQuery = useRoute()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canAdd = computed(() => hasPermission('route:add'))
const canEdit = computed(() => hasPermission('route:edit'))
const canDelete = computed(() => hasPermission('route:delete'))

interface CourseLite {
  courseId: number
  name: string
  bvid: string | null
  durationMinutes: number
}

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

function formatDuration(minutes: number | null | undefined): string {
  if (!minutes || minutes <= 0) return '0 小时'
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours > 0 && rest > 0) return `${hours} 小时 ${rest} 分钟`
  if (hours > 0) return `${hours} 小时`
  return `${rest} 分钟`
}

function formatDurationShort(minutes: number | null | undefined): string {
  if (!minutes || minutes <= 0) return '-'
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours > 0 && rest > 0) return `${hours}h${rest}min`
  if (hours > 0) return `${hours}h`
  return `${rest}min`
}

function bilibiliUrl(bvid: string | null): string {
  return bvid ? `https://www.bilibili.com/video/${bvid}` : ''
}

// ============================
// 路线列表
// ============================
const loading = ref(false)
const loadError = ref('')
const routes = ref<RouteListItem[]>([])
const subjectOptions = ref<RouteSubjectOption[]>([])

async function loadRoutes(silent = false) {
  if (!silent) loading.value = true
  loadError.value = ''
  try {
    routes.value = (await routesApi.list()) || []
  } catch (error) {
    if (!silent) {
      routes.value = []
      loadError.value = errorMessage(error, '学习路线加载失败，请稍后重试')
    }
  } finally {
    if (!silent) loading.value = false
  }
}

async function loadSubjectOptions() {
  try {
    subjectOptions.value = (await routesApi.subjectOptions()) || []
  } catch {
    subjectOptions.value = []
  }
}

const routeHeaderClasses = ['blue', 'green', 'orange', 'teal', 'pink', 'purple']

function routeHeaderClass(route: RouteListItem): string {
  const index = Math.abs(route.id + route.subjectId) % routeHeaderClasses.length
  return routeHeaderClasses[index]
}

const togglingRouteId = ref<number | null>(null)
const deletingRouteId = ref<number | null>(null)

async function handleToggleRouteStatus(route: RouteListItem) {
  if (!canEdit.value || togglingRouteId.value !== null) return
  const nextStatus: RouteStatus = route.status === 1 ? 0 : 1
  togglingRouteId.value = route.id
  try {
    await routesApi.updateStatus(route.id, nextStatus)
    ElMessage.success(nextStatus === 1 ? '路线已启用' : '路线已禁用')
    await loadRoutes(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    togglingRouteId.value = null
  }
}

async function handleDeleteRoute(route: RouteListItem) {
  if (!canDelete.value || deletingRouteId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定要删除学习路线「${route.name}」吗？此操作不可恢复。`,
      '确认删除',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  deletingRouteId.value = route.id
  try {
    await routesApi.remove(route.id)
    ElMessage.success('路线已删除')
    if (selectedRouteId.value === route.id) {
      selectedRouteId.value = null
      detail.value = null
    }
    await loadRoutes(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    deletingRouteId.value = null
  }
}

// ============================
// 路线详情（课程管理）
// ============================
const selectedRouteId = ref<number | null>(null)
const detail = ref<RouteDetail | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
const courseSorting = ref(false)

async function openDetail(route: RouteListItem) {
  selectedRouteId.value = route.id
  await reloadDetail(false)
}

async function reloadDetail(silent = false) {
  const routeId = selectedRouteId.value
  if (routeId === null) return
  if (!silent) detailLoading.value = true
  detailError.value = ''
  try {
    detail.value = await routesApi.detail(routeId)
  } catch (error) {
    if (!silent) {
      detail.value = null
      detailError.value = errorMessage(error, '路线详情加载失败，请稍后重试')
    }
  } finally {
    if (!silent) detailLoading.value = false
  }
}

function retryDetail() {
  reloadDetail(false)
}

function backToList() {
  selectedRouteId.value = null
  detail.value = null
  detailError.value = ''
  loadRoutes(true)
}

async function moveDetailCourse(index: number, direction: -1 | 1) {
  if (!canEdit.value || !detail.value || courseSorting.value) return
  const current = detail.value
  const targetIndex = index + direction
  if (targetIndex < 0 || targetIndex >= current.courses.length) return
  const nextCourses = current.courses.map((course) => ({ ...course }))
  const temp = nextCourses[index]
  nextCourses[index] = nextCourses[targetIndex]
  nextCourses[targetIndex] = temp
  nextCourses.forEach((course, i) => {
    course.sortOrder = i + 1
  })
  detail.value = { ...current, courses: nextCourses }
  courseSorting.value = true
  try {
    await routesApi.sortCourses(
      current.id,
      nextCourses.map((course) => course.courseId)
    )
    ElMessage.success('课程顺序已更新')
    await loadRoutes(true)
  } catch {
    // 失败时重新拉取，恢复服务端顺序
    await reloadDetail(false)
  } finally {
    courseSorting.value = false
  }
}

async function handleRemoveRouteCourse(course: RouteCourseItem) {
  if (!canEdit.value || !detail.value) return
  const routeId = detail.value.id
  try {
    await ElMessageBox.confirm(
      `确定要从本路线移除课程「${course.name}」吗？`,
      '移除课程',
      {
        confirmButtonText: '确定移除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  try {
    await routesApi.removeCourse(routeId, course.courseId)
    ElMessage.success('课程已移除')
    await Promise.all([reloadDetail(true), loadRoutes(true)])
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

// ============================
// 预览（学员视角）
// ============================
const previewVisible = ref(false)
const previewLoading = ref(false)
const previewError = ref('')
const previewRoute = ref<RouteListItem | null>(null)
const previewDetail = ref<RouteDetail | null>(null)

async function openPreview(route: RouteListItem) {
  previewVisible.value = true
  previewRoute.value = route
  previewDetail.value = null
  previewError.value = ''
  previewLoading.value = true
  try {
    previewDetail.value = await routesApi.detail(route.id)
  } catch (error) {
    previewError.value = errorMessage(error, '路线预览加载失败，请稍后重试')
  } finally {
    previewLoading.value = false
  }
}

function closePreview() {
  previewVisible.value = false
  previewRoute.value = null
  previewDetail.value = null
  previewError.value = ''
  previewLoading.value = false
}

// ============================
// 新建 / 编辑路线弹窗
// ============================
type RouteFormMode = 'create' | 'edit'

const formVisible = ref(false)
const formMode = ref<RouteFormMode>('create')
const editingRoute = ref<RouteListItem | null>(null)
const editOpening = ref(false)
const formSubmitting = ref(false)
const formError = ref('')
const formErrors = reactive<Record<string, string>>({})
const routeForm = reactive({
  name: '',
  subjectId: '' as number | '',
  status: 1 as RouteStatus,
  icon: '',
  targetEducation: '',
  description: ''
})
const selectedCourses = ref<CourseLite[]>([])
const originalCourseIds = ref<number[]>([])
const formCandidates = ref<RouteCandidateGroup[]>([])
const candidateLoading = ref(false)
const candidateError = ref('')
let candidateRequestId = 0

const subjectNameMap = computed<Record<number, string>>(() => {
  const map: Record<number, string> = {}
  for (const subject of subjectOptions.value) {
    map[subject.id] = subject.name
  }
  return map
})

const currentSubjectName = computed(() => {
  const id = routeForm.subjectId
  return id === '' ? '' : subjectNameMap.value[id] || ''
})

const formSubjectCourses = computed<RouteCandidateCourse[]>(() => {
  const mainGroup = formCandidates.value.find((group) => group.mainSubject)
  return mainGroup ? mainGroup.courses : []
})

function clearFormErrors() {
  Object.keys(formErrors).forEach((key) => delete formErrors[key])
}

function clearFieldError(field: string) {
  if (formErrors[field]) delete formErrors[field]
}

function resetRouteForm() {
  routeForm.name = ''
  routeForm.subjectId = ''
  routeForm.status = 1
  routeForm.icon = ''
  routeForm.targetEducation = ''
  routeForm.description = ''
}

function openCreateModal() {
  if (!canAdd.value) return
  formMode.value = 'create'
  editingRoute.value = null
  resetRouteForm()
  routeForm.subjectId = subjectOptions.value.length > 0 ? subjectOptions.value[0].id : ''
  selectedCourses.value = []
  originalCourseIds.value = []
  formCandidates.value = []
  candidateError.value = ''
  clearFormErrors()
  formError.value = ''
  formVisible.value = true
  if (routeForm.subjectId !== '') {
    void loadCandidatesForSubject(routeForm.subjectId, 0)
  }
}

async function openEditModal(route: RouteListItem) {
  if (!canEdit.value || editOpening.value) return
  editOpening.value = true
  try {
    const data = await routesApi.detail(route.id)
    formMode.value = 'edit'
    editingRoute.value = route
    routeForm.name = data.name
    routeForm.subjectId = data.subjectId
    routeForm.status = data.status === 0 ? 0 : 1
    routeForm.icon = data.icon || ''
    routeForm.targetEducation = data.targetEducation || ''
    routeForm.description = data.description || ''
    selectedCourses.value = (data.courses || []).map((course) => ({
      courseId: course.courseId,
      name: course.name,
      bvid: course.bvid,
      durationMinutes: course.durationMinutes
    }))
    originalCourseIds.value = (data.courses || []).map((course) => course.courseId)
    formCandidates.value = []
    candidateError.value = ''
    clearFormErrors()
    formError.value = ''
    formVisible.value = true
    void loadCandidatesForSubject(data.subjectId, route.id)
  } catch (error) {
    ElMessage.error(errorMessage(error, '加载路线信息失败，请稍后重试'))
  } finally {
    editOpening.value = false
  }
}

function closeFormModal() {
  if (formSubmitting.value) return
  formVisible.value = false
}

function currentFormRouteId(): number {
  if (formMode.value === 'edit' && editingRoute.value) return editingRoute.value.id
  return 0
}

async function loadCandidatesForSubject(subjectId: number | '', routeId: number) {
  const requestId = ++candidateRequestId
  formCandidates.value = []
  candidateError.value = ''
  if (subjectId === '') {
    candidateLoading.value = false
    return
  }
  candidateLoading.value = true
  try {
    const result = await routesApi.courseCandidates(
      routeId,
      routeId === 0 ? { subjectId } : {}
    )
    if (requestId !== candidateRequestId) return
    formCandidates.value = result.groups || []
  } catch (error) {
    if (requestId !== candidateRequestId) return
    formCandidates.value = []
    candidateError.value = errorMessage(error, '课程列表加载失败，请稍后重试')
  } finally {
    if (requestId === candidateRequestId) candidateLoading.value = false
  }
}

function handleRouteSubjectChange() {
  clearFieldError('subjectId')
  void loadCandidatesForSubject(routeForm.subjectId, currentFormRouteId())
}

function retryLoadCandidates() {
  void loadCandidatesForSubject(routeForm.subjectId, currentFormRouteId())
}

function isFormCourseSelected(courseId: number): boolean {
  return selectedCourses.value.some((course) => course.courseId === courseId)
}

function toggleFormCourse(course: RouteCandidateCourse, event: Event) {
  const checked = (event.target as HTMLInputElement).checked
  clearFieldError('courses')
  if (checked) {
    if (isFormCourseSelected(course.courseId)) return
    selectedCourses.value = [
      ...selectedCourses.value,
      {
        courseId: course.courseId,
        name: course.name,
        bvid: course.bvid,
        durationMinutes: course.durationMinutes
      }
    ]
  } else {
    selectedCourses.value = selectedCourses.value.filter(
      (item) => item.courseId !== course.courseId
    )
  }
}

function moveSelectedCourse(index: number, direction: -1 | 1) {
  const targetIndex = index + direction
  if (targetIndex < 0 || targetIndex >= selectedCourses.value.length) return
  const next = selectedCourses.value.slice()
  const temp = next[index]
  next[index] = next[targetIndex]
  next[targetIndex] = temp
  selectedCourses.value = next
}

function removeSelectedCourse(index: number) {
  const next = selectedCourses.value.slice()
  next.splice(index, 1)
  selectedCourses.value = next
}

function validateRouteForm(): boolean {
  clearFormErrors()
  const errors: Record<string, string> = {}
  const name = routeForm.name.trim()
  const icon = routeForm.icon.trim()
  const targetEducation = routeForm.targetEducation.trim()
  const description = routeForm.description.trim()

  if (!name) {
    errors.name = '请输入路线名称'
  } else if (name.length > 100) {
    errors.name = '路线名称不能超过100个字符'
  }
  if (routeForm.subjectId === '') {
    errors.subjectId = '请选择关联学科'
  }
  if (icon.length > 10) {
    errors.icon = '路线图标不能超过10个字符'
  }
  if (targetEducation.length > 100) {
    errors.targetEducation = '适合学历不能超过100个字符'
  }
  if (description.length > 1000) {
    errors.description = '路线描述不能超过1000个字符'
  }
  if (selectedCourses.value.length === 0) {
    errors.courses = '请至少选择一门课程'
  }
  Object.assign(formErrors, errors)
  return Object.keys(errors).length === 0
}

function applyServerFieldErrors(error: unknown) {
  if (!(error instanceof ApiError) || !error.fieldErrors) return
  for (const item of error.fieldErrors) {
    if (
      item.field === 'name' ||
      item.field === 'subjectId' ||
      item.field === 'icon' ||
      item.field === 'targetEducation' ||
      item.field === 'description'
    ) {
      if (!formErrors[item.field]) formErrors[item.field] = item.reason
    }
  }
}

async function submitRouteForm() {
  if (formSubmitting.value) return
  formError.value = ''
  if (!validateRouteForm()) return
  const payload: SaveRoutePayload = {
    name: routeForm.name.trim(),
    subjectId: routeForm.subjectId as number,
    targetEducation: routeForm.targetEducation.trim() || null,
    icon: routeForm.icon.trim() || null,
    description: routeForm.description.trim() || null,
    status: routeForm.status
  }
  const selectedIds = selectedCourses.value.map((course) => course.courseId)
  formSubmitting.value = true
  try {
    if (formMode.value === 'create') {
      const created = await routesApi.create(payload)
      const newRouteId = created.id
      let courseWarning = ''
      if (selectedIds.length > 0) {
        try {
          await routesApi.addCourses(newRouteId, selectedIds)
          await routesApi.sortCourses(newRouteId, selectedIds)
        } catch (courseError) {
          courseWarning = errorMessage(courseError, '请进入详情页重新添加课程')
        }
      }
      formSubmitting.value = false
      formVisible.value = false
      if (courseWarning) {
        ElMessage.warning(`路线已保存，但课程添加失败：${courseWarning}`)
      } else {
        ElMessage.success('路线已创建')
      }
      await loadRoutes(true)
    } else if (editingRoute.value) {
      const routeId = editingRoute.value.id
      await routesApi.update(routeId, payload)
      const original = originalCourseIds.value
      const toRemove = original.filter((id) => !selectedIds.includes(id))
      const toAdd = selectedIds.filter((id) => !original.includes(id))
      const sameSet =
        original.length === selectedIds.length && original.every((id) => selectedIds.includes(id))
      const orderChanged =
        sameSet && original.some((id, index) => id !== selectedIds[index])
      let courseWarning = ''
      try {
        for (const courseId of toRemove) {
          await routesApi.removeCourse(routeId, courseId)
        }
        if (toAdd.length > 0) {
          await routesApi.addCourses(routeId, toAdd)
        }
        if (toRemove.length > 0 || toAdd.length > 0 || orderChanged) {
          await routesApi.sortCourses(routeId, selectedIds)
        }
      } catch (courseError) {
        courseWarning = errorMessage(courseError, '请进入详情页重试')
      }
      formSubmitting.value = false
      formVisible.value = false
      if (courseWarning) {
        ElMessage.warning(`路线已更新，但课程同步失败：${courseWarning}`)
      } else {
        ElMessage.success('路线已更新')
      }
      await loadRoutes(true)
      if (selectedRouteId.value === routeId) {
        await reloadDetail(true)
      }
    }
  } catch (error) {
    applyServerFieldErrors(error)
    formError.value = errorMessage(error, '保存失败，请稍后重试')
  } finally {
    formSubmitting.value = false
  }
}

// ============================
// 从课程库添加课程弹窗
// ============================
const addVisible = ref(false)
const addRoute = ref<RouteListItem | null>(null)
const addGroups = ref<RouteCandidateGroup[]>([])
const addLoading = ref(false)
const addError = ref('')
const addKeyword = ref('')
const addSelectedIds = ref<number[]>([])
const addSubmitting = ref(false)

function openAddCoursesModal(route: RouteListItem) {
  if (!canEdit.value) return
  addRoute.value = route
  addKeyword.value = ''
  addSelectedIds.value = []
  addGroups.value = []
  addError.value = ''
  addVisible.value = true
  void loadAddCandidates()
}

function closeAddCoursesModal() {
  if (addSubmitting.value) return
  addVisible.value = false
  addRoute.value = null
  addGroups.value = []
  addSelectedIds.value = []
  addKeyword.value = ''
  addError.value = ''
}

async function loadAddCandidates() {
  if (!addRoute.value) return
  addLoading.value = true
  addError.value = ''
  try {
    const result = await routesApi.courseCandidates(addRoute.value.id)
    addGroups.value = result.groups || []
  } catch (error) {
    addGroups.value = []
    addError.value = errorMessage(error, '候选课程加载失败，请稍后重试')
  } finally {
    addLoading.value = false
  }
}

const orderedAddGroups = computed<RouteCandidateGroup[]>(() => {
  const keyword = addKeyword.value.trim().toLowerCase()
  const groups = addGroups.value
    .map((group) => ({
      ...group,
      courses: group.courses.filter((course) => {
        if (!keyword) return true
        return (
          course.name.toLowerCase().includes(keyword) ||
          (course.bvid || '').toLowerCase().includes(keyword)
        )
      })
    }))
    .filter((group) => group.courses.length > 0)
  return groups.sort((a, b) => Number(b.mainSubject) - Number(a.mainSubject))
})

function isAddSelected(courseId: number): boolean {
  return addSelectedIds.value.includes(courseId)
}

function toggleAddCourse(course: RouteCandidateCourse, event: Event) {
  if (course.added) return
  const checked = (event.target as HTMLInputElement).checked
  if (checked) {
    if (!isAddSelected(course.courseId)) {
      addSelectedIds.value = [...addSelectedIds.value, course.courseId]
    }
  } else {
    addSelectedIds.value = addSelectedIds.value.filter((id) => id !== course.courseId)
  }
}

async function confirmAddCourses() {
  if (!addRoute.value || addSubmitting.value) return
  if (addSelectedIds.value.length === 0) {
    ElMessage.warning('请先选择要添加的课程')
    return
  }
  addSubmitting.value = true
  addError.value = ''
  try {
    const result = await routesApi.addCourses(addRoute.value.id, addSelectedIds.value)
    const parts: string[] = []
    if (result.addedCount > 0) parts.push(`已添加 ${result.addedCount} 门课程`)
    if (result.skippedCount > 0) parts.push(`跳过 ${result.skippedCount} 门已添加课程`)
    ElMessage.success(parts.join('，') || '操作完成')
    addSelectedIds.value = []
    await Promise.all([loadAddCandidates(), reloadDetail(true), loadRoutes(true)])
  } catch (error) {
    addError.value = errorMessage(error, '添加课程失败，请稍后重试')
  } finally {
    addSubmitting.value = false
  }
}

onMounted(async () => {
  await Promise.all([loadRoutes(), loadSubjectOptions()])
  if (String(routeQuery.query.create) === '1' && canAdd.value) {
    openCreateModal()
  }
})
</script>

<template>
  <div class="routes-page">
    <!-- ==================== 路线详情（课程管理） ==================== -->
    <template v-if="selectedRouteId !== null">
      <div class="page-header detail-header">
        <h2 class="page-title-line">
          <button class="back-btn" type="button" @click="backToList">← 返回列表</button>
          <span class="detail-title-text">
            {{ detail ? `${detail.name} - 课程管理` : '路线详情' }}
          </span>
        </h2>
        <button
          v-if="canEdit && detail"
          class="btn btn-primary"
          type="button"
          @click="openAddCoursesModal(detail)"
        >
          ➕ 从课程库添加
        </button>
      </div>

      <div v-if="detailLoading" class="state-block">
        <div class="state-desc">加载中...</div>
      </div>

      <div v-else-if="detailError" class="state-block">
        <div class="state-title">路线详情加载失败</div>
        <div class="state-desc">{{ detailError }}</div>
        <div class="state-actions">
          <button class="btn btn-secondary btn-sm" type="button" @click="retryDetail">🔄 重试</button>
          <button class="btn btn-secondary btn-sm" type="button" @click="backToList">← 返回列表</button>
        </div>
      </div>

      <template v-else-if="detail">
        <div class="detail-card">
          <div class="detail-card-top">
            <h3 class="detail-route-name">{{ detail.icon || '🗺️' }} {{ detail.name }}</h3>
            <span class="badge badge-subject">📂 {{ detail.subjectName || '未关联学科' }}</span>
            <span
              class="badge"
              :class="detail.status === 1 ? 'badge-success' : 'badge-disabled'"
            >
              {{ detail.status === 1 ? '🟢 已启用' : '⭕ 已禁用' }}
            </span>
          </div>
          <p class="detail-desc">{{ detail.description || '暂无描述' }}</p>
          <div class="detail-stats-bar">
            <div class="detail-stat-item">
              <div class="stat-icon green">📹</div>
              <div class="stat-info">
                <div class="stat-number">{{ detail.courseCount }}</div>
                <div class="stat-label">课程数</div>
              </div>
            </div>
            <div class="detail-stat-item">
              <div class="stat-icon orange">⏱️</div>
              <div class="stat-info">
                <div class="stat-number">
                  {{ Math.round((detail.totalDurationMinutes || 0) / 60) }}h
                </div>
                <div class="stat-label">总时长</div>
              </div>
            </div>
            <div class="detail-stat-item">
              <div class="stat-icon purple">🎓</div>
              <div class="stat-info">
                <div class="stat-number education-number">
                  {{ detail.targetEducation || '不限' }}
                </div>
                <div class="stat-label">适合学历</div>
              </div>
            </div>
          </div>
        </div>

        <div class="card">
          <div class="card-header detail-card-header">
            <span class="card-title">路线课程</span>
            <span class="card-hint">按列表顺序学习，可用 ⬆️ ⬇️ 调整顺序</span>
          </div>

          <div v-if="detail.courses.length === 0" class="empty-state">
            <div class="empty-icon">📚</div>
            <p>暂无课程，点击右上角“从课程库添加”</p>
          </div>

          <div v-else class="table-wrapper">
            <table class="data-table">
              <thead>
                <tr>
                  <th style="width: 70px">序号</th>
                  <th style="width: 140px">BV号</th>
                  <th>课程名称</th>
                  <th style="width: 140px">时长</th>
                  <th style="width: 120px">排序</th>
                  <th style="width: 180px">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(course, index) in detail.courses" :key="course.courseId">
                  <td class="index-cell">{{ index + 1 }}</td>
                  <td>
                    <a
                      v-if="course.bvid"
                      class="bvid-badge preview-link"
                      :href="bilibiliUrl(course.bvid)"
                      target="_blank"
                      rel="noopener noreferrer"
                      title="点击跳转B站"
                    >
                      {{ course.bvid }}
                    </a>
                    <span v-else class="bvid-badge no-bvid">无BV号</span>
                  </td>
                  <td>
                    <div class="course-title-cell" :title="course.name">{{ course.name }}</div>
                  </td>
                  <td class="duration-cell">{{ formatDuration(course.durationMinutes) }}</td>
                  <td>
                    <div v-if="canEdit" class="sort-btns">
                      <button
                        class="sort-btn"
                        type="button"
                        title="上移"
                        :disabled="index === 0 || courseSorting"
                        @click="moveDetailCourse(index, -1)"
                      >
                        ⬆️
                      </button>
                      <button
                        class="sort-btn"
                        type="button"
                        title="下移"
                        :disabled="index === detail.courses.length - 1 || courseSorting"
                        @click="moveDetailCourse(index, 1)"
                      >
                        ⬇️
                      </button>
                    </div>
                    <span v-else class="muted-text">{{ index + 1 }}</span>
                  </td>
                  <td>
                    <div class="row-actions">
                      <a
                        v-if="course.bvid"
                        class="link-btn"
                        :href="bilibiliUrl(course.bvid)"
                        target="_blank"
                        rel="noopener noreferrer"
                        title="去B站查看"
                      >
                        🔗 B站查看
                      </a>
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm btn-remove"
                        type="button"
                        @click="handleRemoveRouteCourse(course)"
                      >
                        🗑️ 移除
                      </button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </template>
    </template>

    <!-- ==================== 路线列表 ==================== -->
    <template v-else>
      <div class="page-header">
        <h2 class="page-title-line">学习路线列表</h2>
        <button v-if="canAdd" class="btn btn-primary" type="button" @click="openCreateModal">
          ➕ 新建路线
        </button>
      </div>

      <div v-if="loading" class="state-block">
        <div class="state-desc">加载中...</div>
      </div>

      <div v-else-if="loadError" class="state-block">
        <div class="state-title">学习路线加载失败</div>
        <div class="state-desc">{{ loadError }}</div>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadRoutes()">
          🔄 重新加载
        </button>
      </div>

      <div v-else-if="routes.length === 0" class="state-block">
        <div class="empty-icon">🗺️</div>
        <div class="state-desc">暂无学习路线，点击上方“新建路线”创建一条</div>
      </div>

      <div v-else class="routes-grid">
        <div
          v-for="route in routes"
          :key="route.id"
          class="route-card"
          :class="{ disabled: route.status === 0 }"
        >
          <div class="route-header" :class="routeHeaderClass(route)">
            <h3 class="route-title" title="点击查看详情" @click="openDetail(route)">
              {{ route.icon || '🗺️' }} {{ route.name }}
              <span
                class="route-status-badge"
                :class="route.status === 1 ? 'active' : 'disabled'"
              >
                {{ route.status === 1 ? '已启用' : '已禁用' }}
              </span>
            </h3>
            <div class="route-actions">
              <button type="button" title="预览" @click="openPreview(route)">👁️</button>
              <button
                v-if="canEdit"
                type="button"
                title="编辑"
                :disabled="editOpening"
                @click="openEditModal(route)"
              >
                ✏️
              </button>
              <button
                v-if="canDelete"
                type="button"
                title="删除"
                :disabled="deletingRouteId === route.id"
                @click="handleDeleteRoute(route)"
              >
                🗑️
              </button>
            </div>
          </div>

          <div class="route-body">
            <div class="route-direction">📂 关联学科：{{ route.subjectName || '未关联' }}</div>
            <div class="route-meta-tags">
              <span class="tag tag-education">🎓 {{ route.targetEducation || '无学历要求' }}</span>
              <span class="tag tag-course">📚 共 {{ route.courseCount }} 门B站课程</span>
              <span class="tag tag-duration">⏱️ 总计 {{ formatDuration(route.totalDurationMinutes) }}</span>
            </div>
            <p class="route-desc">{{ route.description || '暂无描述' }}</p>

            <div class="route-stats">
              <div class="route-stat">
                <div class="route-stat-value">{{ route.courseCount }}</div>
                <div class="route-stat-label">课程数</div>
              </div>
              <div class="route-stat">
                <div class="route-stat-value">
                  {{ route.totalDurationMinutes > 0 ? formatDuration(route.totalDurationMinutes) : '-' }}
                </div>
                <div class="route-stat-label">总时长</div>
              </div>
              <div class="route-stat route-stat-status">
                <button
                  v-if="canEdit"
                  class="status-toggle"
                  :class="route.status === 1 ? 'active' : 'disabled'"
                  type="button"
                  :disabled="togglingRouteId === route.id"
                  :title="route.status === 1 ? '点击禁用路线' : '点击启用路线'"
                  @click="handleToggleRouteStatus(route)"
                >
                  {{ route.status === 1 ? '🟢 已启用' : '⭕ 已禁用' }}
                </button>
                <span v-else class="status-text">
                  {{ route.status === 1 ? '🟢 已启用' : '⭕ 已禁用' }}
                </span>
              </div>
            </div>

            <div class="courses-preview">
              <template v-if="route.coursePreview.length === 0">
                <div class="preview-empty">暂无课程</div>
              </template>
              <template v-else>
                <div
                  v-for="(course, index) in route.coursePreview"
                  :key="course.courseId"
                  class="course-preview-item"
                >
                  <div class="course-preview-num">{{ index + 1 }}</div>
                  <span class="course-preview-name" :title="course.name">{{ course.name }}</span>
                </div>
                <div v-if="route.courseCount > route.coursePreview.length" class="course-preview-more">
                  … 共 {{ route.courseCount }} 门课程，点击标题查看完整顺序
                </div>
              </template>
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- ==================== 新建 / 编辑路线弹窗 ==================== -->
    <div v-if="formVisible" class="modal-overlay" @click.self="closeFormModal">
      <div class="modal route-form-modal">
        <div class="modal-header">
          <h3 class="modal-title">{{ formMode === 'create' ? '新建路线' : '编辑路线' }}</h3>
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

          <div class="section-bar">📋 基本信息</div>

          <div class="form-group">
            <label for="routeName">路线名称 <span class="required">*</span></label>
            <input
              id="routeName"
              v-model="routeForm.name"
              type="text"
              class="form-control"
              :class="{ invalid: formErrors.name }"
              placeholder="例如：Java全栈开发工程师"
              maxlength="100"
              autocomplete="off"
              @input="clearFieldError('name')"
            />
            <div v-if="formErrors.name" class="field-error">{{ formErrors.name }}</div>
          </div>

          <div class="form-row">
            <div class="form-group">
              <label for="routeSubject">关联学科 <span class="required">*</span></label>
              <select
                id="routeSubject"
                v-model="routeForm.subjectId"
                class="form-control"
                :class="{ invalid: formErrors.subjectId }"
                @change="handleRouteSubjectChange"
              >
                <option value="">— 请选择学科 —</option>
                <option v-for="subject in subjectOptions" :key="subject.id" :value="subject.id">
                  {{ subject.name }}
                </option>
              </select>
              <div v-if="formErrors.subjectId" class="field-error">{{ formErrors.subjectId }}</div>
            </div>
            <div class="form-group">
              <label for="routeStatus">状态</label>
              <select
                id="routeStatus"
                v-model.number="routeForm.status"
                class="form-control"
              >
                <option :value="1">启用</option>
                <option :value="0">禁用</option>
              </select>
            </div>
          </div>

          <div class="form-group">
            <label for="routeIcon">路线图标</label>
            <input
              id="routeIcon"
              v-model="routeForm.icon"
              type="text"
              class="form-control"
              :class="{ invalid: formErrors.icon }"
              placeholder="留空自动使用学科图标"
              maxlength="10"
              autocomplete="off"
              @input="clearFieldError('icon')"
            />
            <div v-if="formErrors.icon" class="field-error">{{ formErrors.icon }}</div>
            <div v-else class="form-hint">请输入一个 Emoji，留空则自动使用关联学科图标</div>
          </div>

          <div class="form-group">
            <label for="routeEducation">适合学历</label>
            <textarea
              id="routeEducation"
              v-model="routeForm.targetEducation"
              class="form-control"
              :class="{ invalid: formErrors.targetEducation }"
              rows="2"
              placeholder="例如：大专及以上学历，具备编程基础更佳"
              maxlength="100"
              @input="clearFieldError('targetEducation')"
            ></textarea>
            <div v-if="formErrors.targetEducation" class="field-error">
              {{ formErrors.targetEducation }}
            </div>
          </div>

          <div class="form-group">
            <label for="routeDesc">路线描述</label>
            <textarea
              id="routeDesc"
              v-model="routeForm.description"
              class="form-control"
              :class="{ invalid: formErrors.description }"
              rows="2"
              placeholder="请输入路线描述"
              maxlength="1000"
              @input="clearFieldError('description')"
            ></textarea>
            <div v-if="formErrors.description" class="field-error">
              {{ formErrors.description }}
            </div>
          </div>

          <div class="section-bar">
            <span>📚 路线课程</span>
            <span class="section-hint">从所选学科课程中勾选本路线要学习的课程</span>
          </div>

          <div class="course-checklist">
            <div v-if="routeForm.subjectId === ''" class="checklist-placeholder">
              请先选择关联学科，加载该学科下的B站课程
            </div>
            <div v-else-if="candidateLoading" class="checklist-placeholder">
              ⏳ 正在加载课程列表...
            </div>
            <div v-else-if="candidateError" class="checklist-placeholder is-error">
              <div>{{ candidateError }}</div>
              <button class="btn btn-secondary btn-sm" type="button" @click="retryLoadCandidates">
                🔄 重新加载
              </button>
            </div>
            <div v-else-if="formSubjectCourses.length === 0" class="checklist-placeholder">
              该学科暂无关联的B站课程，请先在「B站课程库」中添加
            </div>
            <template v-else>
              <div class="checklist-caption">
                📘 {{ currentSubjectName || '本学科' }} — 共 {{ formSubjectCourses.length }}
                门B站课程，勾选要加入本路线的课程
              </div>
              <label
                v-for="course in formSubjectCourses"
                :key="course.courseId"
                class="checklist-item"
              >
                <input
                  type="checkbox"
                  :checked="isFormCourseSelected(course.courseId)"
                  @change="toggleFormCourse(course, $event)"
                />
                <span v-if="course.bvid" class="bvid-badge">{{ course.bvid }}</span>
                <span v-else class="bvid-badge no-bvid">无BV号</span>
                <span class="checklist-item-name" :title="course.name">{{ course.name }}</span>
                <span class="checklist-item-duration">
                  {{ formatDuration(course.durationMinutes) }}
                </span>
              </label>
              <div class="checklist-note">
                其他学科课程可在路线保存后，进入路线详情点击「从课程库添加」进行跨学科补充
              </div>
            </template>
          </div>

          <div class="selected-courses-box">
            <div class="selected-courses-header">
              <span>📚 已选课程 {{ selectedCourses.length }} 门</span>
              <span class="selected-courses-hint">⬆️⬇️ 点击箭头调整学习顺序</span>
            </div>
            <div v-if="selectedCourses.length === 0" class="selected-empty">
              还未选择课程，请在上方勾选
            </div>
            <div v-else class="selected-course-list">
              <div
                v-for="(course, index) in selectedCourses"
                :key="course.courseId"
                class="selected-course-item"
              >
                <span class="selected-order">{{ index + 1 }}</span>
                <span v-if="course.bvid" class="bvid-badge">{{ course.bvid }}</span>
                <span v-else class="bvid-badge no-bvid">无BV号</span>
                <span class="selected-course-name" :title="course.name">{{ course.name }}</span>
                <span class="selected-course-duration">
                  {{ formatDuration(course.durationMinutes) }}
                </span>
                <span class="selected-course-actions">
                  <button
                    type="button"
                    title="上移"
                    :disabled="index === 0"
                    @click="moveSelectedCourse(index, -1)"
                  >
                    ⬆️
                  </button>
                  <button
                    type="button"
                    title="下移"
                    :disabled="index === selectedCourses.length - 1"
                    @click="moveSelectedCourse(index, 1)"
                  >
                    ⬇️
                  </button>
                  <button
                    type="button"
                    class="remove-btn"
                    title="移除"
                    @click="removeSelectedCourse(index)"
                  >
                    ✕
                  </button>
                </span>
              </div>
            </div>
          </div>
          <div v-if="formErrors.courses" class="field-error courses-error">
            {{ formErrors.courses }}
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
            @click="submitRouteForm"
          >
            {{
              formSubmitting
                ? '⏳ 保存中...'
                : formMode === 'edit'
                  ? '💾 保存修改'
                  : '✅ 创建路线'
            }}
          </button>
        </div>
      </div>
    </div>

    <!-- ==================== 从课程库添加课程弹窗 ==================== -->
    <div v-if="addVisible" class="modal-overlay" @click.self="closeAddCoursesModal">
      <div class="modal add-courses-modal">
        <div class="modal-header">
          <h3 class="modal-title">从课程库添加课程 — {{ addRoute?.name }}</h3>
          <button
            class="modal-close"
            type="button"
            :disabled="addSubmitting"
            @click="closeAddCoursesModal"
          >
            ×
          </button>
        </div>
        <div class="modal-body">
          <div class="form-group add-search-group">
            <label for="addCourseSearch">搜索课程</label>
            <input
              id="addCourseSearch"
              v-model="addKeyword"
              type="text"
              class="form-control"
              placeholder="输入课程名称或BV号筛选..."
              autocomplete="off"
            />
          </div>

          <div class="chain-banner">
            <span class="chain-label">🔗 关联链路：</span>
            <span class="chain-subject">📂 {{ addRoute?.subjectName || '未关联学科' }}</span>
            <span class="chain-arrow">→</span>
            <span class="chain-route">{{ addRoute?.name }}</span>
          </div>

          <div v-if="addLoading" class="checklist-placeholder">⏳ 正在加载候选课程...</div>
          <div v-else-if="addError" class="checklist-placeholder is-error">
            <div>{{ addError }}</div>
            <button class="btn btn-secondary btn-sm" type="button" @click="loadAddCandidates">
              🔄 重新加载
            </button>
          </div>
          <div v-else-if="orderedAddGroups.length === 0" class="checklist-placeholder">
            未找到匹配的课程
          </div>
          <div v-else class="candidate-groups">
            <div v-for="group in orderedAddGroups" :key="group.subjectId ?? 'other'" class="candidate-group">
              <div class="candidate-group-title">
                {{ group.mainSubject ? '📘 本学科课程' : '📌 其他学科课程（跨学科补充）' }}
                <span class="candidate-group-subject">{{ group.subjectName }}</span>
                <span class="candidate-group-count">{{ group.courses.length }}</span>
              </div>
              <div class="candidate-list">
                <label
                  v-for="course in group.courses"
                  :key="course.courseId"
                  class="candidate-item"
                  :class="{ added: course.added }"
                >
                  <input
                    type="checkbox"
                    :checked="course.added || isAddSelected(course.courseId)"
                    :disabled="course.added"
                    @change="toggleAddCourse(course, $event)"
                  />
                  <span v-if="course.bvid" class="bvid-badge">{{ course.bvid }}</span>
                  <span v-else class="bvid-badge no-bvid">无BV号</span>
                  <span class="candidate-name" :title="course.name">{{ course.name }}</span>
                  <span class="candidate-duration">
                    {{ formatDuration(course.durationMinutes) }}
                  </span>
                  <span v-if="course.added" class="added-tag">已添加</span>
                </label>
              </div>
            </div>
          </div>
          <div class="checklist-note">
            💡 已添加的课程显示为灰色不可重复选择；新添加的课程排在路线末尾，可在详情列表中用 ⬆️⬇️ 调整顺序
          </div>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="addSubmitting"
            @click="closeAddCoursesModal"
          >
            ✕ 取消
          </button>
          <button
            class="btn btn-primary"
            type="button"
            :disabled="addSubmitting || addSelectedIds.length === 0 || addLoading"
            @click="confirmAddCourses"
          >
            {{ addSubmitting ? '⏳ 添加中...' : `➕ 添加选中课程（${addSelectedIds.length}）` }}
          </button>
          <button
            class="btn btn-success"
            type="button"
            :disabled="addSubmitting"
            @click="closeAddCoursesModal"
          >
            ✅ 完成添加
          </button>
        </div>
      </div>
    </div>

    <!-- ==================== 路线预览弹窗 ==================== -->
    <div v-if="previewVisible" class="modal-overlay" @click.self="closePreview">
      <div class="modal preview-modal">
        <div class="modal-header">
          <h3 class="modal-title">路线预览 - 学员视角</h3>
          <button class="modal-close" type="button" @click="closePreview">×</button>
        </div>
        <div class="modal-body">
          <div v-if="previewLoading" class="checklist-placeholder">⏳ 正在加载预览...</div>
          <div v-else-if="previewError" class="checklist-placeholder is-error">
            <div>{{ previewError }}</div>
            <button class="btn btn-secondary btn-sm" type="button" @click="previewRoute && openPreview(previewRoute)">
              🔄 重试
            </button>
          </div>
          <template v-else>
            <div class="preview-title">
              {{ previewDetail?.icon || previewRoute?.icon || '🗺️' }}
              {{ previewDetail?.name || previewRoute?.name }}
            </div>
            <div class="preview-desc">
              {{ previewDetail?.description || previewRoute?.description || '暂无描述' }}
            </div>
            <div class="preview-meta">
              <span>📂 关联学科：{{ previewDetail?.subjectName || previewRoute?.subjectName || '-' }}</span>
              <span>🎓 {{ previewDetail?.targetEducation || previewRoute?.targetEducation || '无学历要求' }}</span>
              <span>📹 共 {{ previewDetail?.courseCount ?? previewRoute?.courseCount ?? 0 }} 门课程</span>
              <span>
                ⏱️ 总计
                {{ formatDuration(previewDetail?.totalDurationMinutes ?? previewRoute?.totalDurationMinutes ?? 0) }}
              </span>
            </div>

            <div
              v-if="!previewDetail || previewDetail.courses.length === 0"
              class="preview-empty-courses"
            >
              暂无课程
            </div>
            <div v-else class="preview-courses-flat">
              <div
                v-for="(course, index) in previewDetail.courses"
                :key="course.courseId"
                class="preview-course-row"
              >
                <span class="preview-course-num">{{ index + 1 }}</span>
                <span class="preview-course-title">
                  <span v-if="course.bvid" class="bvid-badge small">{{ course.bvid }}</span>
                  <span :title="course.name">{{ course.name }}</span>
                </span>
                <span class="preview-course-duration">
                  {{ formatDuration(course.durationMinutes) }}
                </span>
              </div>
            </div>
          </template>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" @click="closePreview">关闭预览</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.routes-page {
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

.btn-success {
  background: linear-gradient(135deg, #67c23a 0%, #529b2e 100%);
  color: white;
}

.btn-success:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(103, 194, 58, 0.35);
}

.btn-sm {
  padding: 6px 12px;
  font-size: 12px;
  border-radius: 6px;
}

.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 24px;
  flex-wrap: wrap;
}

.page-title-line {
  font-size: 16px;
  font-weight: 500;
  color: #606266;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.detail-title-text {
  color: #303133;
  font-weight: 600;
}

.back-btn {
  border: none;
  background: transparent;
  color: #409eff;
  font-size: 14px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0;
  font-family: inherit;
}

.back-btn:hover {
  text-decoration: underline;
  color: #337ecc;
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

.state-block .empty-icon {
  font-size: 48px;
  line-height: 1;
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

.state-actions {
  display: flex;
  gap: 8px;
}

/* 路线卡片网格 */
.routes-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
}

.route-card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  overflow: hidden;
  transition: all 0.3s;
  display: flex;
  flex-direction: column;
}

.route-card:hover {
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
}

.route-card.disabled {
  opacity: 0.62;
}

.route-header {
  padding: 18px 20px;
  color: white;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.route-header.blue {
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.route-header.green {
  background: linear-gradient(135deg, #43e97b 0%, #38c9a0 100%);
}

.route-header.orange {
  background: linear-gradient(135deg, #fa709a 0%, #f7a95c 100%);
}

.route-header.purple {
  background: linear-gradient(135deg, #8e7cf2 0%, #c58bf2 100%);
}

.route-header.teal {
  background: linear-gradient(135deg, #4facfe 0%, #00c6fb 100%);
}

.route-header.pink {
  background: linear-gradient(135deg, #f093fb 0%, #f5576c 100%);
}

.route-title {
  font-size: 17px;
  font-weight: 600;
  cursor: pointer;
  transition: opacity 0.2s;
  line-height: 1.5;
  word-break: break-word;
  flex: 1;
  min-width: 0;
}

.route-title:hover {
  opacity: 0.88;
}

.route-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.route-actions button {
  width: 32px;
  height: 32px;
  border: none;
  background: rgba(255, 255, 255, 0.22);
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.2s;
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
}

.route-actions button:hover:not(:disabled) {
  background: rgba(255, 255, 255, 0.36);
}

.route-actions button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.route-status-badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 500;
  margin-left: 8px;
  vertical-align: middle;
}

.route-status-badge.active {
  background: rgba(103, 194, 58, 0.28);
  color: #ffffff;
}

.route-status-badge.disabled {
  background: rgba(144, 147, 153, 0.32);
  color: #ffffff;
}

.route-body {
  padding: 20px;
  display: flex;
  flex-direction: column;
  flex: 1;
}

.route-direction {
  font-size: 12px;
  color: #909399;
  margin-bottom: 10px;
}

.route-meta-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.route-meta-tags .tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  padding: 3px 10px;
  border-radius: 12px;
  background: #f0f9eb;
  color: #67c23a;
}

.route-meta-tags .tag.tag-course {
  background: #ecf5ff;
  color: #409eff;
}

.route-meta-tags .tag.tag-duration {
  background: #fdf6ec;
  color: #e6a23c;
}

.route-meta-tags .tag.tag-education {
  background: #fef0f0;
  color: #f56c6c;
}

.route-desc {
  font-size: 14px;
  color: #606266;
  margin-bottom: 16px;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.route-stats {
  display: flex;
  gap: 28px;
  margin-bottom: 14px;
  align-items: center;
}

.route-stat {
  text-align: center;
}

.route-stat-value {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  line-height: 1.3;
}

.route-stat-label {
  font-size: 12px;
  color: #909399;
}

.route-stat-status {
  margin-left: auto;
}

.status-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  cursor: pointer;
  padding: 5px 12px;
  border-radius: 12px;
  border: none;
  transition: all 0.2s;
  font-family: inherit;
}

.status-toggle.active {
  background: rgba(103, 194, 58, 0.15);
  color: #67c23a;
}

.status-toggle.disabled {
  background: rgba(144, 147, 153, 0.15);
  color: #909399;
}

.status-toggle:hover:not(:disabled) {
  opacity: 0.8;
}

.status-toggle:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.status-text {
  font-size: 13px;
  color: #606266;
}

.courses-preview {
  margin-top: auto;
  border-top: 1px dashed #e4e7ed;
  padding-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.preview-empty {
  font-size: 12px;
  color: #909399;
  padding: 6px 0;
}

.course-preview-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #606266;
}

.course-preview-num {
  width: 18px;
  height: 18px;
  border-radius: 4px;
  background: #ecf5ff;
  color: #409eff;
  font-size: 11px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.course-preview-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.course-preview-more {
  font-size: 12px;
  color: #909399;
  padding-left: 26px;
}

/* 详情 */
.detail-card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  padding: 24px;
  margin-bottom: 20px;
}

.detail-card-top {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.detail-route-name {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 12px;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.5;
}

.badge-subject {
  background: #ecf5ff;
  color: #409eff;
}

.badge-success {
  background: rgba(103, 194, 58, 0.12);
  color: #67c23a;
}

.badge-disabled {
  background: rgba(144, 147, 153, 0.14);
  color: #909399;
}

.detail-desc {
  font-size: 14px;
  color: #606266;
  line-height: 1.6;
  margin-bottom: 16px;
  white-space: pre-wrap;
}

.detail-stats-bar {
  display: flex;
  gap: 36px;
  padding: 16px 24px;
  background: #f5f7fa;
  border-radius: 8px;
  flex-wrap: wrap;
}

.detail-stat-item {
  display: flex;
  align-items: center;
  gap: 10px;
}

.detail-stat-item .stat-icon {
  width: 40px;
  height: 40px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex: none;
}

.detail-stat-item .stat-icon.green {
  background: #f0f9eb;
}

.detail-stat-item .stat-icon.orange {
  background: #fdf6ec;
}

.detail-stat-item .stat-icon.purple {
  background: #f5f0ff;
}

.stat-number {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  line-height: 1.2;
}

.stat-number.education-number {
  font-size: 14px;
  font-weight: 500;
  line-height: 1.4;
}

.stat-label {
  font-size: 12px;
  color: #909399;
}

.card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  overflow: hidden;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.card-hint {
  font-size: 12px;
  color: #909399;
}

.table-wrapper {
  overflow-x: auto;
  padding: 0 24px;
}

.data-table {
  width: 100%;
  min-width: 820px;
  border-collapse: collapse;
}

.data-table th,
.data-table td {
  padding: 14px 8px;
  text-align: center;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  vertical-align: middle;
}

.data-table th {
  font-size: 14px;
  font-weight: 600;
  color: #909399;
}

.data-table tbody tr:hover {
  background: #f5f7fa;
}

.index-cell {
  color: #909399;
  font-size: 13px;
}

.bvid-badge {
  display: inline-block;
  font-family: monospace;
  font-size: 11px;
  background: #fb7299;
  color: white;
  padding: 2px 6px;
  border-radius: 4px;
  font-weight: 600;
  white-space: nowrap;
  text-decoration: none;
}

.bvid-badge.preview-link:hover {
  background: #e86188;
}

.bvid-badge.no-bvid {
  background: #dcdfe6;
  color: #909399;
}

.bvid-badge.small {
  font-size: 10px;
  padding: 1px 5px;
}

.course-title-cell {
  max-width: 420px;
  margin: 0 auto;
  color: #303133;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.duration-cell {
  color: #909399;
  font-size: 13px;
  white-space: nowrap;
}

.sort-btns {
  display: flex;
  gap: 4px;
  justify-content: center;
}

.sort-btn {
  width: 28px;
  height: 28px;
  border: 1px solid #dcdfe6;
  background: white;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  padding: 0;
}

.sort-btn:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.sort-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
}

.link-btn {
  color: #409eff;
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
}

.link-btn:hover {
  text-decoration: underline;
}

.btn-remove {
  color: #f56c6c;
}

.btn-remove:hover:not(:disabled) {
  color: #f56c6c !important;
  border-color: #f56c6c;
}

.muted-text {
  color: #c0c4cc;
  font-size: 13px;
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
  max-width: 560px;
  max-height: 90vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.15);
}

.route-form-modal {
  max-width: 820px;
}

.add-courses-modal {
  max-width: 840px;
}

.preview-modal {
  max-width: 720px;
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex: none;
}

.modal-title {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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
  flex: none;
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
  padding: 20px 24px 24px;
  overflow-y: auto;
  flex: 1;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex: none;
  flex-wrap: wrap;
}

/* 表单 */
.section-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  background: #f5f7fa;
  border-radius: 8px;
  padding: 8px 14px;
  margin-bottom: 16px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.section-bar .section-hint {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}

.form-group {
  margin-bottom: 16px;
}

.form-group > label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #606266;
  margin-bottom: 6px;
}

.required {
  color: #f56c6c;
}

.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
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

textarea.form-control {
  resize: vertical;
  min-height: 60px;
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

.form-error-banner {
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
}

/* 课程勾选 */
.course-checklist {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 12px;
  max-height: 220px;
  overflow-y: auto;
  margin-bottom: 12px;
  background: white;
}

.checklist-placeholder {
  color: #909399;
  font-size: 13px;
  text-align: center;
  padding: 20px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.checklist-placeholder.is-error {
  color: #f56c6c;
}

.checklist-caption {
  font-size: 12px;
  color: #606266;
  margin-bottom: 8px;
  line-height: 1.5;
}

.checklist-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 8px;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.2s;
}

.checklist-item:hover {
  background: #f5f7fa;
}

.checklist-item input[type='checkbox'],
.candidate-item input[type='checkbox'] {
  width: 16px;
  height: 16px;
  cursor: pointer;
  accent-color: #409eff;
  flex: none;
}

.checklist-item-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.checklist-item-duration {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
  flex: none;
}

.checklist-note {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
  margin-top: 6px;
}

/* 已选课程 */
.selected-courses-box {
  background: #f0f9eb;
  border-radius: 8px;
  padding: 12px;
}

.selected-courses-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 500;
  color: #303133;
  flex-wrap: wrap;
}

.selected-courses-hint {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}

.selected-empty {
  font-size: 13px;
  color: #909399;
  text-align: center;
  padding: 16px 0;
}

.selected-course-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.selected-course-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.72);
}

.selected-order {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: #409eff;
  color: white;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  flex: none;
}

.selected-course-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #303133;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.selected-course-duration {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
  flex: none;
}

.selected-course-actions {
  display: flex;
  gap: 4px;
  flex: none;
}

.selected-course-actions button {
  width: 26px;
  height: 26px;
  border: 1px solid #dcdfe6;
  background: white;
  border-radius: 4px;
  cursor: pointer;
  font-size: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  padding: 0;
}

.selected-course-actions button:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.selected-course-actions button:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.selected-course-actions button.remove-btn {
  color: #f56c6c;
}

.selected-course-actions button.remove-btn:hover:not(:disabled) {
  border-color: #f56c6c;
  color: #f56c6c;
}

.courses-error {
  margin-top: 8px;
}

/* 添加课程弹窗 */
.add-search-group {
  margin-bottom: 12px;
}

.chain-banner {
  background: #f0f9eb;
  border-radius: 8px;
  padding: 10px 12px;
  margin-bottom: 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 13px;
  color: #606266;
}

.chain-label {
  color: #909399;
}

.chain-subject {
  display: inline-block;
  background: #ecf5ff;
  color: #409eff;
  padding: 2px 10px;
  border-radius: 12px;
  font-weight: 500;
}

.chain-arrow {
  color: #909399;
}

.chain-route {
  font-weight: 500;
  color: #303133;
}

.candidate-groups {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 360px;
  overflow-y: auto;
  padding-right: 4px;
}

.candidate-group-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 6px;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.candidate-group-subject {
  font-size: 12px;
  font-weight: 500;
  color: #409eff;
  background: #ecf5ff;
  padding: 1px 8px;
  border-radius: 10px;
}

.candidate-group-count {
  font-size: 12px;
  font-weight: 500;
  color: #909399;
}

.candidate-list {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 4px;
}

.candidate-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.2s;
}

.candidate-item:hover:not(.added) {
  background: #f5f7fa;
}

.candidate-item.added {
  opacity: 0.55;
  cursor: not-allowed;
  background: #f5f7fa;
}

.candidate-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.candidate-duration {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
  flex: none;
}

.added-tag {
  font-size: 11px;
  color: #909399;
  background: #e9ebef;
  padding: 1px 6px;
  border-radius: 4px;
  flex: none;
}

.add-error-banner {
  margin-top: 12px;
  margin-bottom: 0;
}

/* 预览弹窗 */
.preview-title {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin-bottom: 8px;
  line-height: 1.4;
}

.preview-desc {
  font-size: 14px;
  color: #606266;
  margin-bottom: 18px;
  line-height: 1.6;
  white-space: pre-wrap;
}

.preview-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 18px;
  font-size: 13px;
  color: #606266;
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
  margin-bottom: 16px;
}

.preview-empty-courses {
  text-align: center;
  padding: 36px 0;
  color: #909399;
  font-size: 14px;
}

.preview-courses-flat {
  display: flex;
  flex-direction: column;
}

.preview-course-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  border-bottom: 1px solid #f5f7fa;
}

.preview-course-row:last-child {
  border-bottom: none;
}

.preview-course-num {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #f0f9eb;
  color: #67c23a;
  font-size: 12px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.preview-course-title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #303133;
  display: flex;
  align-items: center;
  gap: 8px;
}

.preview-course-title > span:last-child {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-course-duration {
  color: #909399;
  font-size: 12px;
  white-space: nowrap;
  flex: none;
}

@media (max-width: 1200px) {
  .routes-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }

  .route-stats {
    flex-wrap: wrap;
    gap: 16px;
  }

  .route-stat-status {
    margin-left: 0;
  }

  .detail-stats-bar {
    gap: 16px;
  }
}
</style>
