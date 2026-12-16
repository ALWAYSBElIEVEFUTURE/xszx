<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  interviewBankApi,
  type InterviewDifficulty,
  type InterviewImportPreview,
  type InterviewQuestionDetail,
  type InterviewQuestionListItem,
  type SaveInterviewQuestionPayload
} from '@/api/interviewBank'
import { subjectsApi, type SubjectCardItem } from '@/api/subjects'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'
import type { FileErrorItem } from '@/types/api'
import PaginationJump from '@/components/PaginationJump.vue'

const MAX_IMPORT_FILE_SIZE = 5 * 1024 * 1024

const userStore = useUserStore()
const permissionStore = usePermissionStore()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canEdit = computed(() => hasPermission('interviewbank:edit'))
const canDelete = computed(() => hasPermission('interviewbank:delete'))

const difficultyOptions: Array<{ value: InterviewDifficulty; label: string }> = [
  { value: 1, label: '简单' },
  { value: 2, label: '中等' },
  { value: 3, label: '困难' }
]

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

function difficultyLabel(value: number | null | undefined): string {
  const hit = difficultyOptions.find((item) => item.value === value)
  return hit ? hit.label : '未知'
}

function difficultyClass(value: number | null | undefined): string {
  if (value === 1) return 'badge-success'
  if (value === 2) return 'badge-warning'
  if (value === 3) return 'badge-danger'
  return 'badge-info'
}

function splitTags(tags: string | null | undefined): string[] {
  if (!tags) return []
  return tags
    .split(/[,，、;；]/)
    .map((tag) => tag.trim())
    .filter((tag) => tag.length > 0)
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

function formatFileSize(bytes: number): string {
  if (!bytes) return '0KB'
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))}KB`
  return `${(bytes / 1024 / 1024).toFixed(1)}MB`
}

// ============================
// 学科字典与列表筛选
// ============================
const subjects = ref<SubjectCardItem[]>([])

async function loadSubjects() {
  try {
    subjects.value = await subjectsApi.list()
  } catch {
    // 仅持 interviewbank 权限的角色可能无权访问 A-S02，页面主体仍可用（D4-22 已知代价）
    subjects.value = []
  }
}

const filters = reactive<{
  keyword: string
  subjectId: number | ''
  topic: string
  difficulty: InterviewDifficulty | ''
  untagged: boolean
}>({
  keyword: '',
  subjectId: '',
  topic: '',
  difficulty: '',
  untagged: false
})

const loading = ref(false)
const loadError = ref('')
const questions = ref<InterviewQuestionListItem[]>([])
const total = ref(0)
const currentPage = ref(1)
const pageSize = ref(10)

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))

let listRequestId = 0

async function loadQuestions() {
  const requestId = ++listRequestId
  loading.value = true
  loadError.value = ''
  try {
    const result = await interviewBankApi.list({
      keyword: filters.keyword.trim() || undefined,
      subjectId: filters.subjectId === '' ? undefined : filters.subjectId,
      topic: filters.untagged ? undefined : filters.topic.trim() || undefined,
      difficulty: filters.difficulty === '' ? undefined : filters.difficulty,
      unclassified: filters.untagged ? true : undefined,
      page: currentPage.value,
      pageSize: pageSize.value
    })
    if (requestId !== listRequestId) return
    questions.value = result.list || []
    total.value = result.total || 0
    const maxPage = Math.max(1, Math.ceil(total.value / pageSize.value))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadQuestions()
    }
  } catch (error) {
    if (requestId !== listRequestId) return
    questions.value = []
    total.value = 0
    loadError.value = errorMessage(error, '列表加载失败，请稍后重试')
  } finally {
    if (requestId === listRequestId) loading.value = false
  }
}

function applyFilters() {
  currentPage.value = 1
  loadQuestions()
}

function resetFilters() {
  filters.keyword = ''
  filters.subjectId = ''
  filters.topic = ''
  filters.difficulty = ''
  filters.untagged = false
  applyFilters()
  ElMessage.info('已重置筛选条件')
}

function handleTopicInput() {
  if (filters.topic.trim()) {
    filters.untagged = false
  }
}

function handleUntaggedChange() {
  if (filters.untagged) {
    filters.topic = ''
  }
  applyFilters()
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
  loadQuestions()
}

function changePageSize() {
  currentPage.value = 1
  loadQuestions()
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
// 详情
// ============================
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref<InterviewQuestionDetail | null>(null)
let detailRequestId = 0

async function openDetail(id: number) {
  lastDetailId.value = id
  const requestId = ++detailRequestId
  detailVisible.value = true
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  try {
    const result = await interviewBankApi.detail(id)
    if (requestId !== detailRequestId) return
    detail.value = result
  } catch (error) {
    if (requestId !== detailRequestId) return
    detailError.value = errorMessage(error, '加载详情失败，请稍后重试')
  } finally {
    if (requestId === detailRequestId) detailLoading.value = false
  }
}

function retryDetail() {
  if (lastDetailId.value !== null) openDetail(lastDetailId.value)
}

const lastDetailId = ref<number | null>(null)

function closeDetail() {
  detailVisible.value = false
  detailRequestId++
}

function getNoAnswerText(question: InterviewQuestionDetail): string {
  if (question.sourceType === 2) return '（录入时没有填参考答案）'
  return '（导入时这道题的「参考答案」列是空的）'
}

function getSourceText(question: InterviewQuestionDetail): string {
  if (question.sourceType === 2) {
    return '✍️ 手工录入（无来源文档，也没有源文件行号）'
  }
  return `${question.subjectName || '—'} / ${question.sourceDocName || '—'} 第 ${question.sourceSeq ?? '—'} 题`
}

function editFromDetail() {
  if (!detail.value) return
  const current = detail.value
  detailVisible.value = false
  openFormWithDetail(current)
}

// ============================
// 录入 / 编辑题目
// ============================
const formVisible = ref(false)
const editingId = ref<number | null>(null)
const formSubmitting = ref(false)
const formError = ref('')
const formErrors = reactive<Record<string, string>>({})
const editOpening = ref(false)

const questionForm = reactive<{
  subjectId: number | ''
  content: string
  referenceAnswer: string
  topic: string
  difficulty: InterviewDifficulty
  tags: string
}>({
  subjectId: '',
  content: '',
  referenceAnswer: '',
  topic: '',
  difficulty: 2,
  tags: ''
})

function clearFormErrors() {
  Object.keys(formErrors).forEach((key) => delete formErrors[key])
}

function clearFieldError(field: string) {
  if (formErrors[field]) delete formErrors[field]
  if (formError.value) formError.value = ''
}

function fillForm(detailData: InterviewQuestionDetail | null) {
  clearFormErrors()
  formError.value = ''
  if (detailData) {
    editingId.value = detailData.id
    questionForm.subjectId = detailData.subjectId ?? ''
    questionForm.content = detailData.content
    questionForm.referenceAnswer = detailData.referenceAnswer || ''
    questionForm.topic = detailData.topic || ''
    questionForm.difficulty = detailData.difficulty
    questionForm.tags = detailData.tags || ''
  } else {
    editingId.value = null
    questionForm.subjectId = ''
    questionForm.content = ''
    questionForm.referenceAnswer = ''
    questionForm.topic = ''
    questionForm.difficulty = 2
    questionForm.tags = ''
  }
}

function openCreateModal() {
  if (!canEdit.value) return
  fillForm(null)
  formVisible.value = true
}

function openFormWithDetail(detailData: InterviewQuestionDetail) {
  fillForm(detailData)
  formVisible.value = true
}

async function openEditModal(item: InterviewQuestionListItem) {
  if (!canEdit.value || editOpening.value) return
  editOpening.value = true
  try {
    const result = await interviewBankApi.detail(item.id)
    openFormWithDetail(result)
  } catch (error) {
    ElMessage.error(errorMessage(error, '加载题目详情失败，请稍后重试'))
  } finally {
    editOpening.value = false
  }
}

function closeFormModal() {
  if (formSubmitting.value) return
  formVisible.value = false
}

function applyServerFieldErrors(error: unknown) {
  if (!(error instanceof ApiError) || !error.fieldErrors) return
  const knownFields = ['subjectId', 'content', 'referenceAnswer', 'topic', 'difficulty', 'tags']
  for (const item of error.fieldErrors) {
    if (knownFields.includes(item.field)) {
      formErrors[item.field] = item.reason
    }
  }
}

async function submitQuestionForm() {
  if (formSubmitting.value) return
  clearFormErrors()
  formError.value = ''
  const subjectId = questionForm.subjectId
  const content = questionForm.content.trim()
  const topicValue = questionForm.topic.trim()
  const referenceAnswer = questionForm.referenceAnswer.trim()

  if (subjectId === '') {
    formErrors.subjectId = '请选择所属学科'
  }
  if (!content) {
    formErrors.content = '题干不能为空'
  }
  if (topicValue.length > 50) {
    formErrors.topic = '主题不能超过50个字符'
  }
  if (Object.keys(formErrors).length > 0) return

  const payload: SaveInterviewQuestionPayload = {
    subjectId: subjectId as number,
    content,
    referenceAnswer: referenceAnswer || null,
    topic: topicValue || null,
    difficulty: questionForm.difficulty,
    tags: questionForm.tags.trim() || null
  }
  formSubmitting.value = true
  try {
    if (editingId.value !== null) {
      await interviewBankApi.update(editingId.value, payload)
      ElMessage.success('保存成功')
    } else {
      await interviewBankApi.create(payload)
      ElMessage.success('已录入题目')
      currentPage.value = 1
    }
    formSubmitting.value = false
    formVisible.value = false
    await loadQuestions()
  } catch (error) {
    applyServerFieldErrors(error)
    formError.value = errorMessage(error, '保存失败，请稍后重试')
  } finally {
    formSubmitting.value = false
  }
}

// ============================
// 删除
// ============================
async function handleDelete(item: InterviewQuestionListItem) {
  if (!canDelete.value) return
  const tip =
    item.sourceType === 2
      ? '确定要删除这道题吗？这是手工录入的题，系统里没有源文档，删掉就找不回来了。'
      : '确定要删除这道题吗？导入的 Excel 文件系统不留存，删掉之后没法按原表回滚，只能再整理一次重新导入。'
  try {
    await ElMessageBox.confirm(tip, '删除确认', {
      type: 'warning',
      confirmButtonText: '确定删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await interviewBankApi.remove(item.id)
    ElMessage.success('删除成功')
    await loadQuestions()
  } catch (error) {
    ElMessage.error(errorMessage(error, '删除失败，请稍后重试'))
  }
}

// ============================
// 导入 Excel
// ============================
const importVisible = ref(false)
const importFile = ref<File | null>(null)
const previewLoading = ref(false)
const previewError = ref('')
const importFileErrors = ref<FileErrorItem[]>([])
const importPreview = ref<InterviewImportPreview | null>(null)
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
  if (!canEdit.value) return
  resetImportState()
  importVisible.value = true
}

function closeImportModal() {
  if (previewLoading.value || confirmingImport.value) return
  importVisible.value = false
  resetImportState()
}

function handleImportFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  const lowerName = file.name.toLowerCase()
  if (!lowerName.endsWith('.xlsx') && !lowerName.endsWith('.xls')) {
    input.value = ''
    ElMessage.warning('只支持 Excel（.xlsx / .xls）文件')
    return
  }
  if (file.size > MAX_IMPORT_FILE_SIZE) {
    input.value = ''
    ElMessage.warning('文件超过 5MB，请拆分后再导入')
    return
  }
  importFile.value = file
  importPreview.value = null
  importFileErrors.value = []
  previewError.value = ''
  importSubmitError.value = ''
}

async function downloadQuestionTemplate() {
  if (downloadingTemplate.value) return
  downloadingTemplate.value = true
  try {
    await interviewBankApi.downloadTemplate()
    ElMessage.success('导入模板已下载')
  } catch (error) {
    ElMessage.error(errorMessage(error, '模板下载失败，请稍后重试'))
  } finally {
    downloadingTemplate.value = false
  }
}

async function runImportPreview() {
  if (!importFile.value || previewLoading.value || confirmingImport.value) return
  currentPage.value = 1
  previewLoading.value = true
  importPreview.value = null
  importFileErrors.value = []
  previewError.value = ''
  importSubmitError.value = ''
  try {
    importPreview.value = await interviewBankApi.importPreview(importFile.value)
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

function isDifficultyBlankRow(row: number): boolean {
  if (!importPreview.value) return false
  return importPreview.value.warnings.some(
    (item) => item.row === row && item.reason.includes('难度留空')
  )
}

async function confirmImport() {
  if (!importPreview.value || confirmingImport.value) return
  importSubmitError.value = ''
  confirmingImport.value = true
  try {
    const result = await interviewBankApi.importConfirm(importPreview.value.previewToken)
    ElMessage.success(`导入成功，共 ${result.totalCount} 道题`)
    confirmingImport.value = false
    importVisible.value = false
    resetImportState()
    currentPage.value = 1
    await loadQuestions()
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
  loadSubjects()
  loadQuestions()
})
</script>

<template>
  <div class="interview-bank-page">
    <div class="card">
      <div class="card-header">
        <div class="toolbar">
          <input
            v-model="filters.keyword"
            type="text"
            class="search-input"
            placeholder="搜索题干..."
            @keyup.enter="applyFilters"
          />
          <select v-model="filters.subjectId" class="filter-select" @change="applyFilters">
            <option value="">全部学科</option>
            <option v-for="subject in subjects" :key="subject.id" :value="subject.id">
              {{ subject.name }}
            </option>
          </select>
          <input
            v-model="filters.topic"
            type="text"
            class="filter-topic-input"
            placeholder="主题（模糊匹配）"
            :disabled="filters.untagged"
            @input="handleTopicInput"
            @keyup.enter="applyFilters"
          />
          <select v-model="filters.difficulty" class="filter-select" @change="applyFilters">
            <option value="">全部难度</option>
            <option v-for="item in difficultyOptions" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
          <label
            class="untagged-check"
            :class="{ disabled: filters.topic.trim().length > 0 }"
          >
            <input
              v-model="filters.untagged"
              type="checkbox"
              :disabled="filters.topic.trim().length > 0"
              @change="handleUntaggedChange"
            />
            <span>只看未分类</span>
          </label>
        </div>
        <div class="header-actions">
          <button class="btn btn-primary" type="button" @click="applyFilters">查询</button>
          <button class="btn btn-secondary" type="button" @click="resetFilters">重置</button>
          <button
            v-if="canEdit"
            class="btn btn-secondary"
            type="button"
            @click="openImportModal"
          >
            📥 导入 Excel
          </button>
          <button v-if="canEdit" class="btn btn-primary" type="button" @click="openCreateModal">
            + 录入题目
          </button>
        </div>
      </div>

      <div v-if="loadError" class="table-error">
        <span>{{ loadError }}</span>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadQuestions">
          🔄 重新加载
        </button>
      </div>

      <div class="table-wrapper">
        <table class="table">
          <thead>
            <tr>
              <th>题目</th>
              <th style="width: 150px">学科</th>
              <th style="width: 200px">来源</th>
              <th style="width: 80px">难度</th>
              <th style="width: 130px">主题</th>
              <th style="width: 280px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading">
              <td colspan="6" class="qb-empty">加载中...</td>
            </tr>
            <tr v-else-if="questions.length === 0">
              <td colspan="6" class="qb-empty">
                <div class="qb-empty-icon" aria-hidden="true">📭</div>
                <div>
                  {{
                    filters.untagged
                      ? '没有未分类的题目 —— 题库里的题都标好主题了'
                      : '没有符合条件的题目'
                  }}
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="item in questions" :key="item.id">
                <td>
                  <div class="qb-question">
                    <div class="qb-question-head">
                      <span class="qb-seq">#{{ item.id }}</span>
                      <span v-if="item.sourceType === 2" class="qb-origin qb-origin-manual">
                        手工录入
                      </span>
                      <span class="qb-content">{{ item.content }}</span>
                    </div>
                    <div v-if="splitTags(item.tags).length > 0" class="qb-tags">
                      <span v-for="tag in splitTags(item.tags)" :key="tag" class="qb-tag">
                        {{ tag }}
                      </span>
                    </div>
                  </div>
                </td>
                <td class="cell-center">
                  <div class="qb-source">{{ item.subjectName || '—' }}</div>
                </td>
                <td>
                  <template v-if="item.sourceType === 2">
                    <div class="qb-source">✍️ 手工录入</div>
                    <div class="qb-source-sub">无来源文档</div>
                  </template>
                  <template v-else>
                    <div class="qb-source">{{ item.sourceDocName || '—' }}</div>
                    <div class="qb-source-sub">第 {{ item.sourceSeq ?? '—' }} 题</div>
                  </template>
                </td>
                <td class="cell-center">
                  <span class="badge" :class="difficultyClass(item.difficulty)">
                    {{ difficultyLabel(item.difficulty) }}
                  </span>
                </td>
                <td class="cell-center">
                  <span v-if="item.topic" class="badge badge-primary">{{ item.topic }}</span>
                  <span v-else class="badge badge-warning">未分类</span>
                </td>
                <td class="cell-center">
                  <div class="operation-btns">
                    <button
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openDetail(item.id)"
                    >
                      👁️ 详情
                    </button>
                    <button
                      v-if="canEdit"
                      class="btn btn-secondary btn-sm"
                      type="button"
                      :disabled="editOpening"
                      @click="openEditModal(item)"
                    >
                      ✏️ 编辑
                    </button>
                    <button
                      v-if="canDelete"
                      class="btn btn-secondary btn-sm btn-delete"
                      type="button"
                      @click="handleDelete(item)"
                    >
                      🗑️ 删除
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
          <span>共 <strong>{{ total }}</strong> 条记录</span>
          <select v-model.number="pageSize" class="qb-page-size" @change="changePageSize">
            <option :value="10">10 条/页</option>
            <option :value="20">20 条/页</option>
            <option :value="50">50 条/页</option>
          </select>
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
          <PaginationJump
            :current-page="currentPage"
            :total-pages="totalPages"
            @jump="goPage"
          />
        </div>
      </div>
    </div>

    <!-- ==================== 题目详情弹窗 ==================== -->
    <div v-if="detailVisible" class="modal-overlay" @click.self="closeDetail">
      <div class="modal detail-modal">
        <div class="modal-header">
          <h3 class="modal-title">题目详情</h3>
          <button class="modal-close" type="button" @click="closeDetail">×</button>
        </div>
        <div class="modal-body">
          <div v-if="detailLoading" class="state-inline">加载中...</div>
          <div v-else-if="detailError" class="state-inline is-error">
            <div>{{ detailError }}</div>
            <div class="state-actions">
              <button class="btn btn-secondary btn-sm" type="button" @click="retryDetail">
                🔄 重试
              </button>
              <button class="btn btn-secondary btn-sm" type="button" @click="closeDetail">
                关闭
              </button>
            </div>
          </div>
          <template v-else-if="detail">
            <div class="qb-detail-meta">
              <span v-if="detail.topic" class="badge badge-primary">{{ detail.topic }}</span>
              <span v-else class="badge badge-warning">未分类</span>
              <span class="badge" :class="difficultyClass(detail.difficulty)">
                {{ difficultyLabel(detail.difficulty) }}
              </span>
              <span v-for="tag in splitTags(detail.tags)" :key="tag" class="qb-tag">
                {{ tag }}
              </span>
            </div>
            <div class="qb-detail-section">
              <div class="qb-detail-title">题干</div>
              <div class="qb-detail-content">{{ detail.content }}</div>
            </div>
            <div class="qb-detail-section">
              <div class="qb-detail-title">参考答案</div>
              <div v-if="detail.referenceAnswer" class="qb-detail-content">
                {{ detail.referenceAnswer }}
              </div>
              <div v-else class="qb-detail-empty">{{ getNoAnswerText(detail) }}</div>
            </div>
            <div class="qb-detail-section">
              <div class="qb-detail-title">来源</div>
              <div class="qb-detail-content">{{ getSourceText(detail) }}</div>
            </div>
            <div class="qb-detail-section">
              <div class="qb-detail-title">
                创建于 {{ formatDateTime(detail.createdAt) }} · 最近修改于
                {{ formatDateTime(detail.updatedAt) }}
              </div>
            </div>
          </template>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" @click="closeDetail">关闭</button>
          <button
            v-if="detail && canEdit"
            class="btn btn-primary"
            type="button"
            @click="editFromDetail"
          >
            编辑
          </button>
        </div>
      </div>
    </div>

    <!-- ==================== 录入 / 编辑题目弹窗 ==================== -->
    <div v-if="formVisible" class="modal-overlay" @click.self="closeFormModal">
      <div class="modal form-modal">
        <div class="modal-header">
          <h3 class="modal-title">{{ editingId !== null ? '编辑题目' : '录入题目' }}</h3>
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
            <label class="form-label" for="interviewSubject">
              所属学科 <span class="qb-star">*</span>
            </label>
            <select
              id="interviewSubject"
              v-model="questionForm.subjectId"
              class="form-input"
              :class="{ invalid: formErrors.subjectId }"
              @change="clearFieldError('subjectId')"
            >
              <option value="">请选择学科</option>
              <option v-for="subject in subjects" :key="subject.id" :value="subject.id">
                {{ subject.name }}
              </option>
            </select>
            <div v-if="formErrors.subjectId" class="field-error">
              {{ formErrors.subjectId }}
            </div>
          </div>

          <div class="form-group">
            <label class="form-label" for="interviewContent">
              题干 <span class="qb-star">*</span>
            </label>
            <textarea
              id="interviewContent"
              v-model="questionForm.content"
              class="form-input"
              :class="{ invalid: formErrors.content }"
              rows="3"
              maxlength="2000"
              placeholder="题干会直接拿去提问与语音播报，别写「1.」这类题号前缀"
              @input="clearFieldError('content')"
            ></textarea>
            <div v-if="formErrors.content" class="field-error">{{ formErrors.content }}</div>
          </div>

          <div class="form-group">
            <label class="form-label" for="interviewAnswer">参考答案</label>
            <textarea
              id="interviewAnswer"
              v-model="questionForm.referenceAnswer"
              class="form-input"
              :class="{ invalid: formErrors.referenceAnswer }"
              rows="4"
              placeholder="参考答案是 AI 判定的唯一依据；可以留空，但留空后这道题的评语只会说「未作答」"
              @input="clearFieldError('referenceAnswer')"
            ></textarea>
            <div v-if="formErrors.referenceAnswer" class="field-error">
              {{ formErrors.referenceAnswer }}
            </div>
          </div>

          <div class="qb-form-row">
            <div class="form-group">
              <label class="form-label" for="interviewTopic">主题</label>
              <input
                id="interviewTopic"
                v-model="questionForm.topic"
                type="text"
                class="form-input"
                :class="{ invalid: formErrors.topic }"
                maxlength="50"
                placeholder="留空即未分类；直接输入主题"
                autocomplete="off"
                @input="clearFieldError('topic')"
              />
              <div v-if="formErrors.topic" class="field-error">{{ formErrors.topic }}</div>
            </div>
            <div class="form-group">
              <label class="form-label" for="interviewDifficulty">难度</label>
              <select
                id="interviewDifficulty"
                v-model.number="questionForm.difficulty"
                class="form-input"
                :class="{ invalid: formErrors.difficulty }"
                @change="clearFieldError('difficulty')"
              >
                <option v-for="item in difficultyOptions" :key="item.value" :value="item.value">
                  {{ item.label }}
                </option>
              </select>
              <div v-if="formErrors.difficulty" class="field-error">
                {{ formErrors.difficulty }}
              </div>
            </div>
          </div>

          <div class="form-group">
            <label class="form-label" for="interviewTags">标签</label>
            <input
              id="interviewTags"
              v-model="questionForm.tags"
              type="text"
              class="form-input"
              :class="{ invalid: formErrors.tags }"
              placeholder="多个标签用逗号分隔，可留空"
              maxlength="255"
              autocomplete="off"
              @input="clearFieldError('tags')"
            />
            <div v-if="formErrors.tags" class="field-error">{{ formErrors.tags }}</div>
          </div>

          <div class="qb-edit-tips">
            <template v-if="editingId !== null">
              主题直接手输，留空即「未分类」，最多 50 字。<br />
              所有字段都可改，校验与录入一致：学科与题干必填。<br />
              来源列只讲出处：编辑不会改变来源记录，Excel 来的题仍标原文件与行号，手工录入的仍标「✍️ 手工录入」。
            </template>
            <template v-else>
              手工录入的题没有源文档，列表的来源列会标「✍️ 手工录入」。<br />
              录进来之后随时可从列表「编辑」修改所有字段；来源列只讲出处，编辑不会改变来路。
            </template>
          </div>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="formSubmitting"
            @click="closeFormModal"
          >
            取消
          </button>
          <button
            class="btn btn-primary"
            type="button"
            :disabled="formSubmitting"
            @click="submitQuestionForm"
          >
            {{ formSubmitting ? '保存中...' : '保存' }}
          </button>
        </div>
      </div>
    </div>

    <!-- ==================== 导入 Excel 弹窗 ==================== -->
    <div v-if="importVisible" class="modal-overlay" @click.self="closeImportModal">
      <div class="modal import-modal">
        <div class="modal-header">
          <h3 class="modal-title">
            {{ importPreview ? '导入 Excel 题目 · 解析预览' : '导入 Excel 题目' }}
          </h3>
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
          <template v-if="!importPreview">
            <div class="qb-import-template">
              <span>
                按模板整理题目，表头 6 列：所属学科、题干、难度、主题、标签、参考答案，列顺序可以调。
              </span>
              <button
                class="qb-import-link-btn"
                type="button"
                :disabled="downloadingTemplate || previewLoading || confirmingImport"
                @click="downloadQuestionTemplate"
              >
                {{ downloadingTemplate ? '下载中...' : '⬇ 下载导入模板' }}
              </button>
            </div>
            <div class="form-group" style="margin-top: 16px">
              <label class="form-label" for="interviewImportFile">
                Excel 题库文件 <span class="qb-star">*</span>
              </label>
              <input
                id="interviewImportFile"
                type="file"
                class="qb-import-file"
                accept=".xlsx,.xls"
                :disabled="previewLoading || confirmingImport"
                @change="handleImportFileChange"
              />
            </div>
            <div class="qb-edit-tips">
              一行一道题。必填只有「所属学科」和「题干」：难度留空按中等入库，主题留空进「未分类」，标签与参考答案都可以空着。<br />
              「所属学科」按学科名匹配，一份文件可以填不同学科，导入后各归各的学科，所以这里不再选学科。<br />
              学科名在系统里找不到，整份文件会被拒绝；难度留空只提醒，按「中等」入库。<br />
              支持 <strong>.xlsx / .xls</strong>，单个文件不超过 5MB、最多 500 行，只读第一个工作表，表头按列名识别。<br />
              上传的文件系统不留存，入库之后只保留文件名与所在行号。
            </div>
          </template>

          <div v-if="previewError" class="form-error-banner">{{ previewError }}</div>

          <div v-if="importFileErrors.length > 0" class="import-error-panel">
            <div class="import-error-title">
              ❌ 发现 {{ importFileErrors.length }} 处错误，整份文件未导入，请修正后重新上传：
            </div>
            <div class="import-error-list">
              <table class="qb-import-table">
                <thead>
                  <tr>
                    <th style="width: 76px">行号</th>
                    <th style="width: 120px">字段</th>
                    <th>原因</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="(item, index) in importFileErrors"
                    :key="`${item.row}-${item.field}-${index}`"
                  >
                    <td>第 {{ item.row }} 行</td>
                    <td>{{ item.field }}</td>
                    <td class="error-reason">{{ item.reason }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <div v-if="importSubmitError" class="form-error-banner import-submit-error">
            {{ importSubmitError }}
          </div>

          <div v-if="previewLoading" class="import-loading">
            ⏳ 正在解析并校验 Excel，请稍候...
          </div>

          <template v-if="importPreview">
            <div class="qb-import-preview">
              <div>
                文件：<strong>{{ importPreview.fileName }}</strong>（{{
                  formatFileSize(importPreview.fileSize)
                }}）
              </div>
              <div>
                共 <strong>{{ importPreview.totalCount }}</strong> 道题，涉及
                <strong>{{ importPreview.subjectSummary.length }}</strong> 个学科：
              </div>
              <div class="qb-subject-chips">
                <span
                  v-for="summary in importPreview.subjectSummary"
                  :key="summary.subjectId"
                  class="qb-subject-chip"
                >
                  {{ summary.subjectName }} · {{ summary.count }} 道
                </span>
              </div>
            </div>

            <div v-if="importPreview.warnings.length > 0" class="qb-import-warn">
              <strong>有 {{ importPreview.warningCount }} 条提醒</strong>
              （不影响导入，这些行照常入库）：<br />
              <template v-for="(warning, index) in importPreview.warnings" :key="`${warning.row}-${index}`">
                <span v-if="index > 0"><br /></span>
                第 {{ warning.row }} 行：{{ warning.reason }}
              </template>
              <div
                v-if="importPreview.warningCount > importPreview.warnings.length"
                class="preview-limit"
              >
                仅展示前 {{ importPreview.warnings.length }} 行，共
                {{ importPreview.warningCount }} 行提醒
              </div>
            </div>

            <div class="import-rows-scroll">
              <table class="qb-import-table">
                <thead>
                  <tr>
                    <th style="width: 46px">行号</th>
                    <th style="width: 120px">所属学科</th>
                    <th>题干</th>
                    <th style="width: 100px">难度</th>
                    <th style="width: 100px">主题</th>
                    <th style="width: 120px">标签</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in importPreview.rows" :key="row.row">
                    <td class="qb-import-row-no">{{ row.row }}</td>
                    <td>{{ row.subjectName }}</td>
                    <td>{{ row.content }}</td>
                    <td>
                      {{ difficultyLabel(row.difficulty)
                      }}{{ isDifficultyBlankRow(row.row) ? '（留空取默认）' : '' }}
                    </td>
                    <td>{{ row.topic || '未分类' }}</td>
                    <td>{{ row.tags || '—' }}</td>
                  </tr>
                </tbody>
              </table>
              <div
                v-if="importPreview.totalCount > importPreview.rows.length"
                class="qb-import-more"
              >
                仅展示前 {{ importPreview.rows.length }} 行，共 {{ importPreview.totalCount }} 道题
              </div>
            </div>

            <div class="qb-edit-tips">
              主题、难度、标签逐行按文件里的值入库，不再整份统一指定；导入后仍可以在列表里逐题改主题与难度。<br />
              这 {{ importPreview.totalCount }} 道题会直接入库，来源只记文件名「{{
                importPreview.fileName
              }}」与所在行号。<br />
              只要有一行校验不通过（比如学科名对不上），整份文件都不会入库，改好再传一次即可。
            </div>
          </template>
        </div>
        <div class="modal-footer">
          <button
            class="btn btn-secondary"
            type="button"
            :disabled="previewLoading || confirmingImport"
            @click="closeImportModal"
          >
            取消
          </button>
          <button
            v-if="!importPreview"
            class="btn btn-primary"
            type="button"
            :disabled="!importFile || previewLoading || confirmingImport"
            @click="runImportPreview"
          >
            {{ previewLoading ? '解析中...' : '解析预览' }}
          </button>
          <button
            v-else
            class="btn btn-primary"
            type="button"
            :disabled="confirmingImport || previewLoading"
            @click="confirmImport"
          >
            {{ confirmingImport ? '导入中...' : '开始导入' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.interview-bank-page {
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
  gap: 12px;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1 1 auto;
  min-width: 0;
  flex-wrap: wrap;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  flex: none;
  flex-wrap: nowrap;
}

.header-actions .btn {
  padding: 9px 13px;
}

.search-input,
.filter-topic-input {
  width: 180px;
  padding: 9px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
  transition: border-color 0.2s;
  background: white;
  color: #303133;
  font-family: inherit;
}

.filter-topic-input {
  width: 160px;
}

.search-input:focus,
.filter-topic-input:focus,
.filter-select:focus,
.form-input:focus {
  border-color: #409eff;
}

.filter-topic-input:disabled {
  background-color: #f5f7fa;
  color: #c0c4cc;
  cursor: not-allowed;
}

.filter-select {
  padding: 9px 28px 9px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  background-color: white;
  color: #606266;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%23909399' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 10px center;
  cursor: pointer;
  max-width: 160px;
}

.untagged-check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: #606266;
  cursor: pointer;
  user-select: none;
}

.untagged-check input {
  cursor: pointer;
  accent-color: #409eff;
}

.untagged-check.disabled {
  color: #c0c4cc;
  cursor: not-allowed;
}

.untagged-check.disabled input {
  cursor: not-allowed;
}

/* 按钮 */
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 9px 16px;
  font-size: 14px;
  font-weight: 500;
  border-radius: 8px;
  border: none;
  cursor: pointer;
  transition: all 0.2s;
  gap: 5px;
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
  padding: 5px 9px;
  font-size: 12px;
  border-radius: 6px;
}

/* 表格操作按钮（与题库管理操作列风格一致） */
.operation-btns {
  display: flex;
  gap: 6px;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
}

.operation-btns .btn-sm {
  padding: 5px 9px;
  font-size: 12px;
  gap: 4px;
  flex: none;
  border-radius: 6px;
  line-height: 1.4;
}

.operation-btns .btn-secondary {
  background: #f8fafc;
}

.operation-btns .btn-delete {
  color: #e45656 !important;
  background: rgba(245, 108, 108, 0.08);
  border-color: rgba(245, 108, 108, 0.25);
}

.operation-btns .btn-delete:hover:not(:disabled) {
  color: #d94b4b !important;
  background: rgba(245, 108, 108, 0.14);
  border-color: #f56c6c;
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
  min-width: 1120px;
  border-collapse: collapse;
}

.table th,
.table td {
  padding: 13px 10px;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
  text-align: left;
  vertical-align: top;
}

.table th {
  font-weight: 600;
  color: #909399;
  white-space: nowrap;
  text-align: center;
}

.table tbody tr:hover {
  background: #f5f7fa;
}

.table td.cell-center {
  text-align: center;
}

.qb-empty {
  text-align: center !important;
  padding: 60px 0 !important;
  color: #909399;
  font-size: 14px;
}

.qb-empty-icon {
  font-size: 36px;
  line-height: 1;
  margin-bottom: 10px;
  opacity: 0.85;
}

/* 题目列 */
.qb-question {
  max-width: 460px;
}

.qb-question-head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.qb-seq {
  flex: none;
  font-size: 12px;
  color: #909399;
  font-family: Consolas, Monaco, monospace;
  padding-top: 2px;
}

.qb-content {
  font-size: 14px;
  color: #303133;
  line-height: 1.6;
  word-break: break-word;
}

.qb-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
  padding-left: 40px;
}

.qb-tag {
  font-size: 12px;
  padding: 1px 8px;
  border-radius: 4px;
  background: #f4f4f5;
  color: #909399;
  border: 1px solid #e9e9eb;
  white-space: nowrap;
}

.qb-origin {
  flex: none;
  font-size: 12px;
  line-height: 18px;
  padding: 0 6px;
  border-radius: 4px;
  border: 1px solid #e9e9eb;
  background: #f4f4f5;
  color: #909399;
  white-space: nowrap;
}

.qb-origin-manual {
  border-color: rgba(103, 194, 58, 0.3);
  background: rgba(103, 194, 58, 0.08);
  color: #67c23a;
}

/* 来源列 */
.qb-source {
  font-size: 13px;
  color: #606266;
  line-height: 1.6;
  word-break: break-word;
}

.qb-source-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}

/* 徽标 */
.badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.6;
  white-space: nowrap;
  border: 1px solid transparent;
}

.badge-success {
  background: rgba(103, 194, 58, 0.1);
  border-color: rgba(103, 194, 58, 0.3);
  color: #67c23a;
}

.badge-warning {
  background: rgba(230, 162, 60, 0.1);
  border-color: rgba(230, 162, 60, 0.3);
  color: #b88230;
}

.badge-danger {
  background: rgba(245, 108, 108, 0.1);
  border-color: rgba(245, 108, 108, 0.3);
  color: #f56c6c;
}

.badge-primary {
  background: #ecf5ff;
  border-color: #d9ecff;
  color: #409eff;
}

.badge-info {
  background: #f4f4f5;
  border-color: #e9e9eb;
  color: #909399;
}

.action-btns {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}


/* 分页 */
.pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  gap: 12px;
  flex-wrap: wrap;
}

.pagination-info {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 14px;
  color: #909399;
}

.pagination-info strong {
  color: #303133;
}

.qb-page-size {
  padding: 6px 28px 6px 10px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  font-size: 13px;
  color: #606266;
  background-color: white;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%23909399' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 10px center;
  cursor: pointer;
}

.pagination-btns {
  display: flex;
  gap: 8px;
  align-items: center;
}

.page-btn {
  min-width: 36px;
  height: 36px;
  padding: 0 10px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: white;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  font-size: 14px;
  color: #606266;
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
  opacity: 0.5;
  cursor: not-allowed;
}

.page-ellipsis {
  color: #909399;
  padding: 0 2px;
}

/* 弹窗 */
.modal-overlay {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
  padding: 24px;
}

.modal {
  background: white;
  border-radius: 12px;
  width: 600px;
  max-width: 100%;
  max-height: 88vh;
  display: flex;
  flex-direction: column;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.2);
}

.detail-modal {
  width: 720px;
}

.import-modal {
  width: 860px;
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 24px;
  border-bottom: 1px solid #e4e7ed;
}

.modal-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}

.modal-close {
  border: none;
  background: transparent;
  font-size: 22px;
  line-height: 1;
  color: #909399;
  cursor: pointer;
  padding: 2px 6px;
  border-radius: 4px;
}

.modal-close:hover:not(:disabled) {
  background: #f5f7fa;
  color: #303133;
}

.modal-body {
  padding: 20px 24px;
  overflow-y: auto;
}

.modal-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  padding: 14px 24px;
  border-top: 1px solid #e4e7ed;
}

.state-inline {
  text-align: center;
  padding: 40px 0;
  color: #909399;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.state-inline.is-error {
  color: #f56c6c;
}

/* 详情 */
.qb-detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 20px;
  align-items: center;
}

.qb-detail-section + .qb-detail-section {
  margin-top: 20px;
}

.qb-detail-title {
  font-size: 13px;
  color: #909399;
  margin-bottom: 6px;
}

.qb-detail-content {
  font-size: 14px;
  color: #303133;
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}

.qb-detail-empty {
  font-size: 14px;
  color: #c0c4cc;
}

/* 表单 */
.form-group {
  margin-bottom: 16px;
}

.form-label {
  display: block;
  margin-bottom: 6px;
  font-size: 14px;
  color: #606266;
  font-weight: 500;
}

.qb-form-row {
  display: flex;
  gap: 16px;
}

.qb-form-row .form-group {
  flex: 1;
  min-width: 0;
}

.qb-star {
  color: #f56c6c;
}

.form-input {
  width: 100%;
  padding: 9px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  color: #303133;
  background: white;
  outline: none;
  transition: border-color 0.2s;
  font-family: inherit;
  resize: vertical;
}

.form-input.invalid {
  border-color: #f56c6c;
}

.field-error {
  margin-top: 4px;
  font-size: 12px;
  color: #f56c6c;
}

.form-error-banner {
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.08);
  border: 1px solid rgba(245, 108, 108, 0.2);
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.6;
}

.qb-edit-tips {
  margin-top: 4px;
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
  font-size: 12px;
  color: #909399;
  line-height: 1.8;
}

/* 导入 */
.qb-import-template {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  background: #f0f7ff;
  border: 1px solid #d6e9ff;
  border-radius: 8px;
  font-size: 13px;
  color: #606266;
}

.qb-import-link-btn {
  border: none;
  background: transparent;
  color: #409eff;
  cursor: pointer;
  text-decoration: underline;
  white-space: nowrap;
  font-size: 13px;
  font-family: inherit;
  padding: 0;
}

.qb-import-link-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.qb-import-file {
  width: 100%;
  padding: 10px 12px;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
  font-size: 13px;
  color: #606266;
  background: #fafafa;
  cursor: pointer;
}

.qb-import-preview {
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
  font-size: 13px;
  color: #606266;
  line-height: 1.9;
}

.qb-subject-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.qb-subject-chip {
  padding: 2px 10px;
  background: #ecf5ff;
  border: 1px solid #d9ecff;
  border-radius: 12px;
  font-size: 12px;
  color: #409eff;
}

.qb-import-warn {
  margin-top: 10px;
  padding: 10px 14px;
  background: #fdf6ec;
  border: 1px solid #faecd8;
  border-radius: 8px;
  font-size: 12px;
  color: #b88230;
  line-height: 1.8;
}

.import-rows-scroll {
  max-height: 220px;
  overflow: auto;
  margin-top: 10px;
}

.qb-import-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.qb-import-table th,
.qb-import-table td {
  padding: 6px 8px;
  border-bottom: 1px solid #e4e7ed;
  text-align: left;
  vertical-align: top;
  line-height: 1.6;
  word-break: break-word;
}

.qb-import-table th {
  color: #909399;
  font-weight: 500;
  background: #fafafa;
  white-space: nowrap;
}

.qb-import-row-no {
  color: #909399;
  white-space: nowrap;
}

.qb-import-more {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  text-align: center;
}

.import-error-panel {
  margin-bottom: 16px;
  border: 1px solid rgba(245, 108, 108, 0.25);
  border-radius: 8px;
  overflow: hidden;
}

.import-error-title {
  padding: 10px 14px;
  background: rgba(245, 108, 108, 0.08);
  color: #f56c6c;
  font-size: 13px;
}

.import-error-list {
  max-height: 200px;
  overflow: auto;
  padding: 0 12px 8px;
}

.error-reason {
  color: #f56c6c;
}

.import-loading {
  padding: 16px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}

.preview-limit {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
}

@media (max-width: 768px) {
  .search-input,
  .filter-topic-input {
    width: 100%;
  }

  .header-actions {
    width: 100%;
    margin-left: 0;
    flex-wrap: wrap;
  }

  .pagination {
    flex-direction: column;
    align-items: flex-start;
  }

  .qb-form-row {
    flex-direction: column;
    gap: 0;
  }
}
</style>
