<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  studentsApi,
  type StudentDetail,
  type StudentInterviewItem,
  type StudentListItem,
  type StudentStatus
} from '@/api/students'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'
import { useSettingsStore } from '@/store/settings'
import PaginationJump from '@/components/PaginationJump.vue'

const PAGE_SIZE = 10
const INTERVIEW_PAGE_SIZE = 5

const userStore = useUserStore()
const permissionStore = usePermissionStore()
const settingsStore = useSettingsStore()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canEdit = computed(() => hasPermission('student:edit'))
const canDelete = computed(() => hasPermission('student:delete'))

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

// ============================
// 列表与筛选
// ============================
const loading = ref(false)
const loadError = ref('')
const students = ref<StudentListItem[]>([])
const total = ref(0)
const currentPage = ref(1)
const rowAvatarErrors = ref<Set<number>>(new Set())

const filters = reactive<{
  keyword: string
  status: StudentStatus | ''
}>({
  keyword: '',
  status: ''
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

function markRowAvatarError(id: number) {
  const next = new Set(rowAvatarErrors.value)
  next.add(id)
  rowAvatarErrors.value = next
}

function rowAvatarUrl(student: StudentListItem): string {
  return student.avatar || settingsStore.defaultAvatar || ''
}

let listRequestId = 0

async function loadStudents() {
  const requestId = ++listRequestId
  loading.value = true
  loadError.value = ''
  try {
    const result = await studentsApi.list({
      keyword: filters.keyword.trim() || undefined,
      status: filters.status === '' ? undefined : filters.status,
      page: currentPage.value,
      pageSize: PAGE_SIZE
    })
    if (requestId !== listRequestId) return
    students.value = result.list || []
    total.value = result.total || 0
    // 选中项仅保留当前页，避免批量操作作用到不可见数据
    const pageIds = new Set(students.value.map((item) => item.id))
    const nextSelected = new Set<number>()
    selectedIds.value.forEach((id) => {
      if (pageIds.has(id)) nextSelected.add(id)
    })
    selectedIds.value = nextSelected
    const maxPage = Math.max(1, Math.ceil(total.value / PAGE_SIZE))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadStudents()
    }
  } catch (error) {
    if (requestId !== listRequestId) return
    students.value = []
    total.value = 0
    loadError.value = errorMessage(error, '学员列表加载失败，请稍后重试')
  } finally {
    if (requestId === listRequestId) loading.value = false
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

function applyFilters() {
  if (keywordTimer) {
    clearTimeout(keywordTimer)
    keywordTimer = null
  }
  clearSelection()
  currentPage.value = 1
  loadStudents()
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
  loadStudents()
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
// 选择与批量操作
// ============================
const selectedIds = ref<Set<number>>(new Set())
const batchOperating = ref(false)

const selectedCount = computed(() => selectedIds.value.size)
const allPageSelected = computed(
  () => students.value.length > 0 && students.value.every((item) => selectedIds.value.has(item.id))
)

function selectedNamesSummary(): string {
  const names = students.value
    .filter((item) => selectedIds.value.has(item.id))
    .map((item) => item.nickname)
  const shown = names.slice(0, 5).join('、')
  return names.length > 5 ? `${shown} 等 ${names.length} 个学员` : shown
}

function toggleRowSelection(id: number, checked: boolean) {
  const next = new Set(selectedIds.value)
  if (checked) next.add(id)
  else next.delete(id)
  selectedIds.value = next
}

function toggleSelectAll(checked: boolean) {
  const next = new Set(selectedIds.value)
  for (const item of students.value) {
    if (checked) next.add(item.id)
    else next.delete(item.id)
  }
  selectedIds.value = next
}

function clearSelection() {
  selectedIds.value = new Set()
}

async function handleBatchStatus(status: StudentStatus) {
  if (batchOperating.value) return
  if (selectedIds.value.size === 0) {
    ElMessage.warning('请先选择学员')
    return
  }
  const ids = Array.from(selectedIds.value)
  const label = status === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(
      `确认${label}以下 ${ids.length} 个学员吗？\n名单：${selectedNamesSummary()}`,
      `批量${label}`,
      {
        confirmButtonText: `确定${label}`,
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  batchOperating.value = true
  try {
    await studentsApi.batchStatus(ids, status)
    ElMessage.success(`已${label} ${ids.length} 个学员`)
    clearSelection()
    await loadStudents()
  } catch {
    // 错误提示由请求拦截器统一处理，保留选择便于重试
  } finally {
    batchOperating.value = false
  }
}

async function handleBatchDelete() {
  if (batchOperating.value) return
  if (selectedIds.value.size === 0) {
    ElMessage.warning('请先选择学员')
    return
  }
  const ids = Array.from(selectedIds.value)
  try {
    await ElMessageBox.confirm(
      `确认删除以下 ${ids.length} 个学员吗？此操作不可恢复！\n名单：${selectedNamesSummary()}`,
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
    await studentsApi.batchRemove(ids)
    ElMessage.success(`已删除 ${ids.length} 个学员`)
    clearSelection()
    await loadStudents()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    batchOperating.value = false
  }
}

// ============================
// 单行操作
// ============================
const togglingId = ref<number | null>(null)
const deletingId = ref<number | null>(null)

async function handleToggleStatus(student: StudentListItem) {
  if (!canEdit.value || togglingId.value !== null) return
  const newStatus: StudentStatus = student.status === 1 ? 0 : 1
  const label = newStatus === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(`确认${label}学员「${student.nickname}」吗？`, `${label}学员`, {
      confirmButtonText: `确定${label}`,
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  togglingId.value = student.id
  try {
    await studentsApi.updateStatus(student.id, newStatus)
    ElMessage.success(`学员已${label}`)
    await loadStudents()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    togglingId.value = null
  }
}

async function handleDeleteStudent(student: StudentListItem) {
  if (!canDelete.value || deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除学员「${student.nickname}」吗？此操作不可恢复！`,
      '删除学员',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }
  deletingId.value = student.id
  try {
    await studentsApi.remove(student.id)
    ElMessage.success('学员已删除')
    const next = new Set(selectedIds.value)
    next.delete(student.id)
    selectedIds.value = next
    await loadStudents()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    deletingId.value = null
  }
}

// ============================
// 导出
// ============================
const exporting = ref(false)

async function handleExport() {
  if (exporting.value) return
  exporting.value = true
  try {
    await studentsApi.exportExcel({
      keyword: filters.keyword.trim() || undefined,
      status: filters.status === '' ? undefined : filters.status
    })
    ElMessage.success('学员列表导出成功')
  } catch (error) {
    ElMessage.error(errorMessage(error, '导出失败，请稍后重试'))
  } finally {
    exporting.value = false
  }
}

// ============================
// 详情弹窗
// ============================
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref<StudentDetail | null>(null)
const detailStudentId = ref<number | null>(null)
const detailAvatarError = ref(false)

const interviews = ref<StudentInterviewItem[]>([])
const interviewTotal = ref(0)
const interviewPage = ref(1)
const interviewLoading = ref(false)
const interviewError = ref('')

const interviewTotalPages = computed(() =>
  Math.max(1, Math.ceil(interviewTotal.value / INTERVIEW_PAGE_SIZE))
)

const avatarColors = [
  'linear-gradient(135deg, #667eea, #764ba2)',
  'linear-gradient(135deg, #43e97b, #38f9d7)',
  'linear-gradient(135deg, #fa709a, #fee140)',
  'linear-gradient(135deg, #4facfe, #00f2fe)',
  'linear-gradient(135deg, #f093fb, #f5576c)',
  'linear-gradient(135deg, #4bc0c8, #c779d0)'
]

function avatarStyle(id: number): Record<string, string> {
  return { background: avatarColors[Math.abs(id) % avatarColors.length] }
}

function getFirstChar(name: string | null | undefined): string {
  return name ? name.charAt(0).toUpperCase() : '?'
}

function detailAvatarUrl(): string {
  if (detail.value?.avatar) return detail.value.avatar
  return settingsStore.defaultAvatar || ''
}

async function openDetail(student: StudentListItem) {
  detailVisible.value = true
  detailStudentId.value = student.id
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  detailAvatarError.value = false
  interviews.value = []
  interviewTotal.value = 0
  interviewPage.value = 1
  interviewError.value = ''
  try {
    detail.value = await studentsApi.detail(student.id)
  } catch (error) {
    detailError.value = errorMessage(error, '学员详情加载失败，请稍后重试')
  } finally {
    detailLoading.value = false
  }
  if (detail.value) {
    void loadInterviews(1)
  }
}

function retryDetail() {
  if (detailStudentId.value === null) return
  const id = detailStudentId.value
  const placeholder = students.value.find((item) => item.id === id)
  if (placeholder) {
    void openDetail(placeholder)
  } else {
    detailVisible.value = true
    detailLoading.value = true
    detailError.value = ''
    studentsApi
      .detail(id)
      .then((data) => {
        detail.value = data
        void loadInterviews(1)
      })
      .catch((error) => {
        detailError.value = errorMessage(error, '学员详情加载失败，请稍后重试')
      })
      .finally(() => {
        detailLoading.value = false
      })
  }
}

function closeDetail() {
  detailVisible.value = false
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
  detailAvatarError.value = false
  interviewError.value = ''
  interviews.value = []
  interviewTotal.value = 0
  interviewPage.value = 1
}

async function loadInterviews(page: number) {
  if (!detail.value) return
  if (page < 1 || page > interviewTotalPages.value) return
  interviewLoading.value = true
  interviewError.value = ''
  try {
    const result = await studentsApi.interviews(detail.value.id, page, INTERVIEW_PAGE_SIZE)
    interviews.value = result.list || []
    interviewTotal.value = result.total || 0
    interviewPage.value = result.page || page
  } catch (error) {
    interviewError.value = errorMessage(error, '面试记录加载失败，请稍后重试')
  } finally {
    interviewLoading.value = false
  }
}

function retryInterviews() {
  void loadInterviews(interviewPage.value)
}

function interviewGoPage(page: number) {
  if (page < 1 || page > interviewTotalPages.value || page === interviewPage.value) return
  void loadInterviews(page)
}

// ============================
// 展示辅助
// ============================
function statusLabel(status: number): string {
  return status === 1 ? '已启用' : '已禁用'
}

function statusClass(status: number): string {
  return status === 1 ? 'active' : 'disabled'
}

function difficultyLabel(difficulty: number | null | undefined): string {
  switch (difficulty) {
    case 1:
      return '简单'
    case 2:
      return '中等'
    case 3:
      return '困难'
    default:
      return '-'
  }
}

function formatScore(score: number | null | undefined): string {
  if (score === null || score === undefined) return '-'
  const value = Number(score)
  return Number.isNaN(value) ? '-' : value.toFixed(1)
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

onMounted(() => {
  loadStudents()
})

onBeforeUnmount(() => {
  if (keywordTimer) clearTimeout(keywordTimer)
})
</script>

<template>
  <div class="students-page">
    <div class="card">
      <div class="card-header">
        <div class="search-bar">
          <input
            v-model="filters.keyword"
            type="text"
            class="search-input"
            placeholder="搜索昵称/手机号..."
            @input="handleKeywordInput"
            @keyup.enter="handleKeywordEnter"
          />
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
            v-if="canDelete"
            class="btn btn-danger btn-sm"
            type="button"
            :disabled="batchOperating"
            @click="handleBatchDelete"
          >
            🗑️ 批量删除
          </button>
          <button
            class="btn btn-secondary btn-sm"
            type="button"
            :disabled="exporting"
            @click="handleExport"
          >
            {{ exporting ? '⏳ 导出中...' : '📥 导出' }}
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

      <div v-if="loadError" class="table-error">
        <span>{{ loadError }}</span>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadStudents()">
          🔄 重新加载
        </button>
      </div>

      <div class="table-wrapper">
        <table class="table">
          <thead>
            <tr>
              <th class="col-checkbox">
                <input
                  type="checkbox"
                  class="row-checkbox"
                  aria-label="全选当前页"
                  :checked="allPageSelected"
                  :disabled="loading || students.length === 0"
                  @change="toggleSelectAll(($event.target as HTMLInputElement).checked)"
                />
              </th>
              <th>学员</th>
              <th>手机号</th>
              <th>注册时间</th>
              <th>学习天数</th>
              <th>刷题/面试</th>
              <th>状态</th>
              <th>操作</th>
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
            <tr v-else-if="students.length === 0">
              <td colspan="8">
                <div class="empty-state">
                  <div class="empty-icon">🔍</div>
                  <p>没有找到匹配的学员</p>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="student in students" :key="student.id">
                <td class="col-checkbox">
                  <input
                    type="checkbox"
                    class="row-checkbox"
                    :checked="selectedIds.has(student.id)"
                    @change="toggleRowSelection(student.id, ($event.target as HTMLInputElement).checked)"
                  />
                </td>
                <td>
                  <div class="student-cell" @click="openDetail(student)">
                    <div class="student-avatar" :style="avatarStyle(student.id)">
                      <img
                        v-if="rowAvatarUrl(student) && !rowAvatarErrors.has(student.id)"
                        :src="rowAvatarUrl(student)"
                        alt=""
                        @error="markRowAvatarError(student.id)"
                      />
                      <template v-else>{{ getFirstChar(student.nickname) }}</template>
                    </div>
                    <div class="student-info">
                      <h4>{{ student.nickname }}</h4>
                    </div>
                  </div>
                </td>
                <td>{{ student.mobile }}</td>
                <td class="time-cell">{{ formatDateTime(student.createdAt) }}</td>
                <td class="stat-cell">{{ student.studyDays }} 天</td>
                <td class="stat-cell">
                  {{ student.practiceCount }}题 / {{ student.interviewCount }}次
                </td>
                <td>
                  <span class="status-tag" :class="statusClass(student.status)">
                    {{ statusLabel(student.status) }}
                  </span>
                </td>
                <td>
                  <div class="operation-btns">
                    <button
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openDetail(student)"
                    >
                      👁️ 查看详情
                    </button>
                    <button
                      v-if="canEdit"
                      class="btn btn-secondary btn-sm"
                      :class="student.status === 1 ? 'btn-toggle-disable' : 'btn-toggle-enable'"
                      type="button"
                      :disabled="togglingId === student.id"
                      @click="handleToggleStatus(student)"
                    >
                      {{ student.status === 1 ? '🚫 禁用' : '✅ 启用' }}
                    </button>
                    <button
                      v-if="canDelete"
                      class="btn btn-danger btn-sm"
                      type="button"
                      :disabled="deletingId === student.id"
                      @click="handleDeleteStudent(student)"
                    >
                      {{ deletingId === student.id ? '⏳ 删除中...' : '🗑️ 删除' }}
                    </button>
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
          <span v-if="selectedCount > 0" class="pagination-selected">，已选择 {{ selectedCount }} 项</span>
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

    <!-- 学员详情弹窗 -->
    <div v-if="detailVisible" class="modal-overlay" @click.self="closeDetail">
      <div class="modal detail-modal">
        <div class="modal-header">
          <h3 class="modal-title">学员详情</h3>
          <button class="modal-close" type="button" @click="closeDetail">×</button>
        </div>
        <div class="modal-body">
          <div v-if="detailLoading" class="detail-state">加载中...</div>
          <div v-else-if="detailError" class="detail-state is-error">
            <div>{{ detailError }}</div>
            <button class="btn btn-secondary btn-sm" type="button" @click="retryDetail">
              🔄 重试
            </button>
          </div>
          <template v-else-if="detail">
            <div class="detail-grid">
              <div class="detail-profile">
                <div class="detail-avatar" :style="avatarStyle(detail.id)">
                  <img
                    v-if="detailAvatarUrl() && !detailAvatarError"
                    :src="detailAvatarUrl()"
                    alt="学员头像"
                    @error="detailAvatarError = true"
                  />
                  <template v-else>{{ getFirstChar(detail.nickname) }}</template>
                </div>
                <h3>{{ detail.nickname }}</h3>
                <div class="detail-status">
                  <span class="status-tag" :class="statusClass(detail.status)">
                    {{ statusLabel(detail.status) }}
                  </span>
                </div>
                <ul class="detail-info">
                  <li>
                    <span class="label">手机号</span>
                    <span class="value">{{ detail.mobile }}</span>
                  </li>
                  <li>
                    <span class="label">邮箱</span>
                    <span class="value">{{ detail.email || '-' }}</span>
                  </li>
                  <li>
                    <span class="label">注册时间</span>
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
                  <h4>学习统计</h4>
                  <div class="stats-row">
                    <div class="stat-item">
                      <div class="num blue">{{ detail.studyDays }}</div>
                      <div class="desc">学习天数</div>
                    </div>
                    <div class="stat-item">
                      <div class="num green">{{ detail.courseCount }}</div>
                      <div class="desc">已学课程</div>
                    </div>
                    <div class="stat-item">
                      <div class="num orange">{{ detail.practiceCount }}</div>
                      <div class="desc">刷题总数</div>
                    </div>
                    <div class="stat-item">
                      <div class="num purple">{{ detail.accuracyRate }}%</div>
                      <div class="desc">正确率</div>
                    </div>
                  </div>
                </div>
                <div class="detail-section">
                  <h4>面试记录</h4>
                  <div class="interview-count-box">
                    <div class="interview-count-number">{{ detail.interviewCount }}</div>
                    <div class="interview-count-label">累计面试次数</div>
                  </div>
                </div>
              </div>
            </div>

            <div class="detail-section interview-detail-section">
              <h4>面试记录明细</h4>
              <div class="table-wrapper interview-table-wrapper">
                <table class="table interview-table">
                  <thead>
                    <tr>
                      <th>面试时间</th>
                      <th>学科</th>
                      <th>难度</th>
                      <th>题数</th>
                      <th>综合评分</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-if="interviewLoading">
                      <td colspan="5">
                        <div class="interview-empty">加载中...</div>
                      </td>
                    </tr>
                    <tr v-else-if="interviewError">
                      <td colspan="5">
                        <div class="interview-empty is-error">
                          <div>{{ interviewError }}</div>
                          <button
                            class="btn btn-secondary btn-sm"
                            type="button"
                            @click="retryInterviews"
                          >
                            🔄 重试
                          </button>
                        </div>
                      </td>
                    </tr>
                    <tr v-else-if="interviews.length === 0">
                      <td colspan="5">
                        <div class="interview-empty">该学员暂无面试记录</div>
                      </td>
                    </tr>
                    <template v-else>
                      <tr v-for="item in interviews" :key="item.id">
                        <td class="time-cell">{{ formatDateTime(item.completedAt) }}</td>
                        <td>{{ item.subjectName || '-' }}</td>
                        <td>{{ difficultyLabel(item.difficulty) }}</td>
                        <td>{{ item.questionCount }}</td>
                        <td>{{ formatScore(item.overallScore) }}</td>
                      </tr>
                    </template>
                  </tbody>
                </table>
              </div>
              <div class="interview-pagination">
                <div class="pagination-info">
                  共 {{ interviewTotal }} 条记录，第 {{ interviewPage }}/{{ interviewTotalPages }} 页
                </div>
                <div class="pagination-btns">
                  <button
                    class="page-btn"
                    type="button"
                    :disabled="interviewLoading || interviewPage <= 1"
                    @click="interviewGoPage(interviewPage - 1)"
                  >
                    ‹
                  </button>
                  <button
                    class="page-btn"
                    type="button"
                    :disabled="interviewLoading || interviewPage >= interviewTotalPages"
                    @click="interviewGoPage(interviewPage + 1)"
                  >
                    ›
                  </button>
                  <PaginationJump
                    :current-page="interviewPage"
                    :total-pages="interviewTotalPages"
                    @jump="interviewGoPage"
                  />
                </div>
              </div>
            </div>
          </template>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" @click="closeDetail">关闭</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.students-page {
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
  width: 220px;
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
  gap: 8px;
  flex-wrap: wrap;
}

/* 按钮 */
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
  font-family: inherit;
}

.btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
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
  flex-wrap: wrap;
}

.batch-actions .selected-count {
  font-weight: 600;
  color: #409eff;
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
  min-width: 1080px;
  border-collapse: collapse;
}

.table th,
.table td {
  padding: 14px 8px;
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

.student-cell {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 12px;
  cursor: pointer;
}

.student-cell:hover .student-info h4 {
  color: #409eff;
}

.student-avatar {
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

.student-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.student-info h4 {
  font-size: 14px;
  font-weight: 500;
  margin-bottom: 2px;
  transition: color 0.2s;
}

.time-cell {
  font-size: 13px;
  color: #606266;
}

.stat-cell {
  font-size: 13px;
  color: #606266;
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
  background: rgba(144, 147, 153, 0.12);
  color: #909399;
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

/* 分页 */
.pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.pagination-info {
  font-size: 14px;
  color: #909399;
}

.pagination-selected {
  color: #409eff;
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
  max-width: 820px;
  max-height: 90vh;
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

.modal-close:hover {
  background: #f5f7fa;
  color: #303133;
}

.modal-body {
  padding: 24px;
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
}

.detail-state {
  text-align: center;
  padding: 50px 20px;
  color: #909399;
  font-size: 14px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.detail-state.is-error {
  color: #f56c6c;
}

.detail-grid {
  display: grid;
  grid-template-columns: 260px 1fr;
  gap: 24px;
}

.detail-profile {
  text-align: center;
  padding-right: 24px;
  border-right: 1px solid #f0f2f5;
}

.detail-avatar {
  width: 64px;
  height: 64px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-weight: 600;
  font-size: 24px;
  margin: 0 auto 12px;
  overflow: hidden;
}

.detail-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.detail-profile h3 {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 8px;
  word-break: break-all;
}

.detail-status {
  margin-bottom: 16px;
}

.detail-info {
  list-style: none;
  padding: 0;
  margin: 0;
  text-align: left;
}

.detail-info li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid #f5f7fa;
  font-size: 13px;
}

.detail-info .label {
  color: #909399;
  flex: none;
}

.detail-info .value {
  color: #303133;
  font-weight: 500;
  word-break: break-all;
  text-align: right;
}

.detail-section h4 {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 12px;
  color: #303133;
}

.stats-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 24px;
}

.stats-row .stat-item {
  text-align: center;
  padding: 12px 6px;
  background: #f5f7fa;
  border-radius: 8px;
}

.stats-row .num {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.3;
}

.stats-row .num.blue {
  color: #409eff;
}

.stats-row .num.green {
  color: #67c23a;
}

.stats-row .num.orange {
  color: #e6a23c;
}

.stats-row .num.purple {
  color: #9b59b6;
}

.stats-row .desc {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

.interview-count-box {
  text-align: center;
  padding: 16px;
  background: #f5f7fa;
  border-radius: 8px;
}

.interview-count-number {
  font-size: 28px;
  font-weight: 700;
  color: #409eff;
  line-height: 1.2;
}

.interview-count-label {
  font-size: 13px;
  color: #909399;
  margin-top: 4px;
}

.interview-detail-section {
  margin-top: 24px;
}

.interview-table-wrapper {
  padding: 0;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
}

.interview-table {
  min-width: 0;
}

.interview-table th,
.interview-table td {
  padding: 10px;
  font-size: 13px;
}

.interview-empty {
  text-align: center;
  padding: 24px 0;
  color: #909399;
  font-size: 13px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.interview-empty.is-error {
  color: #f56c6c;
}

.interview-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

@media (max-width: 900px) {
  .detail-grid {
    grid-template-columns: 1fr;
  }

  .detail-profile {
    padding-right: 0;
    padding-bottom: 20px;
    border-right: none;
    border-bottom: 1px solid #f0f2f5;
  }

  .stats-row {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .card-header {
    align-items: stretch;
  }

  .search-bar {
    flex-direction: column;
    align-items: stretch;
  }

  .search-input {
    width: 100%;
  }
}
</style>
