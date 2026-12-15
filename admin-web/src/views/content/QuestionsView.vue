<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  questionsApi,
  type QuestionDetail,
  type QuestionDifficulty,
  type QuestionImportPreview,
  type QuestionListItem,
  type QuestionOptionInput,
  type QuestionStageGroup,
  type QuestionStatus,
  type QuestionType,
  type SaveQuestionPayload
} from '@/api/questions'
import { usePermissionStore } from '@/store/permission'
import { useUserStore } from '@/store/user'
import type { FileErrorItem } from '@/types/api'
import PaginationJump from '@/components/PaginationJump.vue'

const PAGE_SIZE = 10
const MAX_IMPORT_FILE_SIZE = 5 * 1024 * 1024

const userStore = useUserStore()
const permissionStore = usePermissionStore()

function hasPermission(code: string): boolean {
  if (userStore.profile?.roleCode === 'super_admin') return true
  return permissionStore.hasPermission(code)
}

const canAdd = computed(() => hasPermission('question:add'))
const canEdit = computed(() => hasPermission('question:edit'))
const canDelete = computed(() => hasPermission('question:delete'))
const canAudit = computed(() => hasPermission('question:audit'))
const canImport = computed(() => hasPermission('question:import'))
const canExport = computed(() => hasPermission('question:export'))

const typeOptions: Array<{ value: QuestionType; label: string }> = [
  { value: 1, label: '单选题' },
  { value: 2, label: '多选题' },
  { value: 3, label: '判断题' },
  { value: 4, label: '简答题' }
]
const difficultyOptions: Array<{ value: QuestionDifficulty; label: string }> = [
  { value: 1, label: '简单' },
  { value: 2, label: '中等' },
  { value: 3, label: '困难' }
]
const statusFilterOptions: Array<{ value: QuestionStatus; label: string }> = [
  { value: 1, label: '已上架' },
  { value: 2, label: '已下架' },
  { value: 3, label: '待审核' },
  { value: 5, label: '已驳回' }
]

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
}

// ============================
// 统计与列表
// ============================
const loading = ref(false)
const loadError = ref('')
const questions = ref<QuestionListItem[]>([])
const total = ref(0)
const currentPage = ref(1)
const stages = ref<QuestionStageGroup[]>([])
const stats = reactive({
  totalCount: 0,
  publishedCount: 0,
  pendingCount: 0,
  singleCount: 0,
  multipleCount: 0,
  judgeCount: 0,
  shortCount: 0
})

const filters = reactive<{
  keyword: string
  stageId: number | ''
  type: QuestionType | ''
  difficulty: QuestionDifficulty | ''
  status: QuestionStatus | ''
}>({
  keyword: '',
  stageId: '',
  type: '',
  difficulty: '',
  status: ''
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

const statCards = computed(() => [
  { key: 'total', icon: '📚', tone: 'blue', value: stats.totalCount, label: '题目总数' },
  { key: 'published', icon: '✅', tone: 'green', value: stats.publishedCount, label: '已上架' },
  { key: 'pending', icon: '⏳', tone: 'orange', value: stats.pendingCount, label: '待审核' },
  { key: 'single', icon: '🔘', tone: 'blue', value: stats.singleCount, label: '单选题' },
  { key: 'multiple', icon: '☑️', tone: 'orange', value: stats.multipleCount, label: '多选题' },
  { key: 'judge', icon: '⚖️', tone: 'green', value: stats.judgeCount, label: '判断题' },
  { key: 'short', icon: '✍️', tone: 'purple', value: stats.shortCount, label: '简答题' }
])

let listRequestId = 0

async function loadQuestions() {
  const requestId = ++listRequestId
  loading.value = true
  loadError.value = ''
  try {
    const result = await questionsApi.list({
      keyword: filters.keyword.trim() || undefined,
      stageId: filters.stageId === '' ? undefined : filters.stageId,
      type: filters.type === '' ? undefined : filters.type,
      difficulty: filters.difficulty === '' ? undefined : filters.difficulty,
      status: filters.status === '' ? undefined : filters.status,
      page: currentPage.value,
      pageSize: PAGE_SIZE
    })
    if (requestId !== listRequestId) return
    questions.value = result.list || []
    total.value = result.total || 0
    // 选中项仅保留当前页，避免批量操作作用到不可见数据
    const pageIds = new Set(questions.value.map((item) => item.id))
    const nextSelected = new Set<number>()
    selectedIds.value.forEach((id) => {
      if (pageIds.has(id)) nextSelected.add(id)
    })
    selectedIds.value = nextSelected
    const maxPage = Math.max(1, Math.ceil(total.value / PAGE_SIZE))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadQuestions()
    }
  } catch (error) {
    if (requestId !== listRequestId) return
    questions.value = []
    total.value = 0
    loadError.value = errorMessage(error, '题目列表加载失败，请稍后重试')
  } finally {
    if (requestId === listRequestId) loading.value = false
  }
}

async function loadStats() {
  try {
    const result = await questionsApi.stats()
    stats.totalCount = result.totalCount ?? 0
    stats.publishedCount = result.publishedCount ?? 0
    stats.pendingCount = result.pendingCount ?? 0
    stats.singleCount = result.singleCount ?? 0
    stats.multipleCount = result.multipleCount ?? 0
    stats.judgeCount = result.judgeCount ?? 0
    stats.shortCount = result.shortCount ?? 0
    stages.value = result.stages || []
  } catch {
    // 统计加载失败时保留已有数据
  }
}

async function loadAll(silent = false) {
  if (!silent) loading.value = true
  await Promise.all([loadStats(), loadQuestions()])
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
  clearSelection()
  currentPage.value = 1
  loadQuestions()
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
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
// 选择与批量操作
// ============================
const selectedIds = ref<Set<number>>(new Set())
const batchOperating = ref(false)

const selectedCount = computed(() => selectedIds.value.size)
const allPageSelected = computed(
  () => questions.value.length > 0 && questions.value.every((item) => selectedIds.value.has(item.id))
)

function toggleRowSelection(id: number, checked: boolean) {
  const next = new Set(selectedIds.value)
  if (checked) next.add(id)
  else next.delete(id)
  selectedIds.value = next
}

function toggleSelectAll(checked: boolean) {
  const next = new Set(selectedIds.value)
  for (const item of questions.value) {
    if (checked) next.add(item.id)
    else next.delete(item.id)
  }
  selectedIds.value = next
}

function clearSelection() {
  selectedIds.value = new Set()
}

async function handleBatchStatus(action: 'on' | 'off') {
  if (batchOperating.value || selectedIds.value.size === 0) return
  const ids = Array.from(selectedIds.value)
  const label = action === 'on' ? '上架' : '下架'
  try {
    await ElMessageBox.confirm(
      `确定要${label}选中的 ${ids.length} 道题目吗？`,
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
    await questionsApi.batchStatus(ids, action)
    ElMessage.success(`批量${label}成功`)
    clearSelection()
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理，保留选择便于重试
  } finally {
    batchOperating.value = false
  }
}

async function handleBatchDelete() {
  if (batchOperating.value || selectedIds.value.size === 0) return
  const ids = Array.from(selectedIds.value)
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${ids.length} 道题目吗？此操作不可恢复。`,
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
    await questionsApi.batchDelete(ids)
    ElMessage.success('批量删除成功')
    clearSelection()
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    batchOperating.value = false
  }
}

// ============================
// 展示辅助
// ============================
function typeLabel(type: number | null | undefined): string {
  switch (type) {
    case 1:
      return '单选题'
    case 2:
      return '多选题'
    case 3:
      return '判断题'
    case 4:
      return '简答题'
    default:
      return '-'
  }
}

function typeShortLabel(type: number | null | undefined): string {
  switch (type) {
    case 1:
      return '单选'
    case 2:
      return '多选'
    case 3:
      return '判断'
    case 4:
      return '简答'
    default:
      return '-'
  }
}

function typeClass(type: number | null | undefined): string {
  switch (type) {
    case 1:
      return 'single'
    case 2:
      return 'multiple'
    case 3:
      return 'judge'
    case 4:
      return 'short'
    default:
      return ''
  }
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

function difficultyClass(difficulty: number | null | undefined): string {
  switch (difficulty) {
    case 1:
      return 'easy'
    case 2:
      return 'medium'
    case 3:
      return 'hard'
    default:
      return ''
  }
}

function statusLabel(status: number | null | undefined): string {
  switch (status) {
    case 1:
      return '已上架'
    case 2:
      return '已下架'
    case 3:
      return '待审核'
    case 4:
      return '草稿'
    case 5:
      return '已驳回'
    default:
      return '-'
  }
}

function statusClass(status: number | null | undefined): string {
  switch (status) {
    case 1:
      return 'published'
    case 2:
      return 'unpublished'
    case 3:
      return 'pending'
    case 5:
      return 'rejected'
    default:
      return 'draft'
  }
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

// ============================
// 题目详情弹窗
// ============================
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref<QuestionDetail | null>(null)
const detailTargetId = ref<number | null>(null)

async function openDetail(id: number) {
  detailVisible.value = true
  detailTargetId.value = id
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  try {
    detail.value = await questionsApi.detail(id)
  } catch (error) {
    detailError.value = errorMessage(error, '题目详情加载失败，请稍后重试')
  } finally {
    detailLoading.value = false
  }
}

function retryDetail() {
  if (detailTargetId.value !== null) {
    void openDetail(detailTargetId.value)
  }
}

function closeDetail() {
  detailVisible.value = false
  detailTargetId.value = null
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
}

function editFromDetail() {
  const current = detail.value
  if (!current) return
  closeDetail()
  openEditWithDetail(current)
}

function detailApprove() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleApprove(current)
}

function detailReject() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleReject(current)
}

function detailDelete() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleDeleteQuestion(current)
}

function detailTakeDown() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleTakeDown(current)
}

function detailRepublish() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleRepublish(current)
}

function detailResubmit() {
  const current = detail.value
  if (!current) return
  closeDetail()
  void handleResubmit(current)
}

// ============================
// 行操作：审核 / 上下架 / 重新提交 / 删除
// ============================
async function handleApprove(question: { id: number; content: string }) {
  try {
    await ElMessageBox.confirm('审核通过该题目并上架？', '审核通过', {
      confirmButtonText: '确定通过',
      cancelButtonText: '取消',
      type: 'success'
    })
  } catch {
    return
  }
  try {
    await questionsApi.audit(question.id, true)
    ElMessage.success('审核通过，题目已上架')
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleReject(question: { id: number; content: string }) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('请输入驳回原因（1-255 个字符）', '审核不通过', {
      confirmButtonText: '确认驳回',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：题干表述不清，请修正后重新提交',
      inputValidator: (value: string) => {
        const trimmed = (value || '').trim()
        if (!trimmed) return '请填写驳回原因'
        if (trimmed.length > 255) return '驳回原因不能超过255个字符'
        return true
      }
    })
    reason = (result.value || '').trim()
  } catch {
    return
  }
  try {
    await questionsApi.audit(question.id, false, reason)
    ElMessage.warning('审核不通过，题目已驳回')
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleTakeDown(question: { id: number }) {
  try {
    await ElMessageBox.confirm('确定要下架该题目？下架后可重新编辑或上架。', '下架题目', {
      confirmButtonText: '确定下架',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await questionsApi.changeStatus(question.id, 'off')
    ElMessage.success('题目已下架')
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleRepublish(question: { id: number }) {
  try {
    await ElMessageBox.confirm('确定要重新上架该题目吗？提交后需等待审核通过。', '上架题目', {
      confirmButtonText: '确定上架',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await questionsApi.changeStatus(question.id, 'on')
    ElMessage.success('已提交审核，审核通过后上架')
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleResubmit(question: { id: number }) {
  try {
    await ElMessageBox.confirm('确定要重新提交审核？', '重新提交', {
      confirmButtonText: '确定提交',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await questionsApi.resubmit(question.id)
    ElMessage.success('已重新提交审核')
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleDeleteQuestion(question: { id: number; content: string }) {
  try {
    await ElMessageBox.confirm('确定要删除这个题目吗？此操作不可恢复。', '删除题目', {
      confirmButtonText: '确定删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await questionsApi.remove(question.id)
    ElMessage.success('题目已删除')
    const next = new Set(selectedIds.value)
    next.delete(question.id)
    selectedIds.value = next
    await loadAll(true)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

// ============================
// 新增 / 编辑题目弹窗
// ============================
const formVisible = ref(false)
const editingId = ref<number | null>(null)
const editingStatus = ref<QuestionStatus | null>(null)
const editOpening = ref(false)
const formSubmitting = ref(false)
const formError = ref('')
const formErrors = reactive<Record<string, string>>({})

const questionForm = reactive({
  content: '',
  stageId: '' as number | '',
  type: '' as QuestionType | '',
  difficulty: '' as QuestionDifficulty | '',
  tags: '',
  analysis: '',
  judgeAnswer: '',
  shortAnswer: ''
})
const formOptions = ref<Array<{ content: string; correct: boolean }>>([])

const isEditMode = computed(() => editingId.value !== null)
const isChoiceType = computed(() => questionForm.type === 1 || questionForm.type === 2)

function optionLetter(index: number): string {
  return String.fromCharCode(65 + index)
}

function clearFormErrors() {
  Object.keys(formErrors).forEach((key) => delete formErrors[key])
}

function clearFieldError(field: string) {
  if (formErrors[field]) delete formErrors[field]
}

function resetQuestionForm() {
  questionForm.content = ''
  questionForm.stageId = ''
  questionForm.type = ''
  questionForm.difficulty = ''
  questionForm.tags = ''
  questionForm.analysis = ''
  questionForm.judgeAnswer = ''
  questionForm.shortAnswer = ''
  formOptions.value = []
}

function defaultOptions(): Array<{ content: string; correct: boolean }> {
  return [
    { content: '', correct: false },
    { content: '', correct: false },
    { content: '', correct: false },
    { content: '', correct: false }
  ]
}

function openCreateModal() {
  if (!canAdd.value) return
  editingId.value = null
  editingStatus.value = null
  resetQuestionForm()
  clearFormErrors()
  formError.value = ''
  formVisible.value = true
}

function fillFormFromDetail(data: QuestionDetail) {
  editingId.value = data.id
  editingStatus.value = data.status
  questionForm.content = data.content
  questionForm.stageId = data.stageId
  questionForm.type = data.type
  questionForm.difficulty = data.difficulty
  questionForm.tags = data.tags || ''
  questionForm.analysis = data.analysis || ''
  questionForm.judgeAnswer = data.type === 3 ? data.answer || '' : ''
  questionForm.shortAnswer = data.type === 4 ? data.answer || '' : ''
  if (data.type === 1 || data.type === 2) {
    const opts = (data.options || [])
      .slice()
      .sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0))
      .map((option) => ({ content: option.content, correct: Boolean(option.correct) }))
    formOptions.value = opts.length >= 2 ? opts : defaultOptions()
  } else {
    formOptions.value = []
  }
  clearFormErrors()
  formError.value = ''
  formVisible.value = true
}

function openEditWithDetail(data: QuestionDetail) {
  if (!canEdit.value) return
  fillFormFromDetail(data)
}

async function openEditModal(question: QuestionListItem) {
  if (!canEdit.value || editOpening.value) return
  editOpening.value = true
  try {
    const data = await questionsApi.detail(question.id)
    fillFormFromDetail(data)
  } catch (error) {
    ElMessage.error(errorMessage(error, '加载题目信息失败，请稍后重试'))
  } finally {
    editOpening.value = false
  }
}

function closeFormModal() {
  if (formSubmitting.value) return
  formVisible.value = false
}

function handleTypeChange() {
  clearFieldError('type')
  clearFieldError('options')
  clearFieldError('answer')
  const type = questionForm.type
  if (type === 1 || type === 2) {
    if (formOptions.value.length < 2) {
      formOptions.value = defaultOptions()
    }
    if (type === 1) {
      let foundCorrect = false
      for (const option of formOptions.value) {
        if (option.correct) {
          if (foundCorrect) option.correct = false
          else foundCorrect = true
        }
      }
    }
  }
}

function addOption() {
  if (formOptions.value.length >= 6) return
  formOptions.value = [...formOptions.value, { content: '', correct: false }]
  clearFieldError('options')
}

function removeOption(index: number) {
  if (formOptions.value.length <= 2) return
  const next = formOptions.value.slice()
  next.splice(index, 1)
  formOptions.value = next
  clearFieldError('options')
}

function handleOptionCorrectChange(index: number, checked: boolean) {
  clearFieldError('options')
  if (questionForm.type === 1) {
    formOptions.value = formOptions.value.map((option, i) => ({
      ...option,
      correct: checked ? i === index : option.correct
    }))
  } else {
    const next = formOptions.value.slice()
    next[index] = { ...next[index], correct: checked }
    formOptions.value = next
  }
}

function validateQuestionForm(): boolean {
  clearFormErrors()
  const errors: Record<string, string> = {}
  const content = questionForm.content.trim()
  if (!content) {
    errors.content = '请输入题目内容'
  } else if (content.length > 2000) {
    errors.content = '题目内容不能超过2000个字符'
  }
  if (questionForm.stageId === '') {
    errors.stageId = '请选择阶段'
  }
  if (questionForm.type === '') {
    errors.type = '请选择题型'
  }
  if (questionForm.difficulty === '') {
    errors.difficulty = '请选择难度'
  }
  if (isChoiceType.value) {
    if (formOptions.value.length < 2 || formOptions.value.length > 6) {
      errors.options = '选项数量需为2-6项'
    } else if (formOptions.value.some((option) => !option.content.trim())) {
      errors.options = '选项内容不能为空'
    } else if (formOptions.value.some((option) => option.content.trim().length > 500)) {
      errors.options = '选项内容不能超过500个字符'
    } else {
      const correctCount = formOptions.value.filter((option) => option.correct).length
      if (questionForm.type === 1 && correctCount !== 1) {
        errors.options = '单选题必须且只能设置1个正确答案'
      } else if (questionForm.type === 2 && correctCount < 1) {
        errors.options = '多选题至少设置1个正确答案'
      }
    }
  }
  if (questionForm.type === 3) {
    if (questionForm.judgeAnswer !== '正确' && questionForm.judgeAnswer !== '错误') {
      errors.answer = '请选择判断题正确答案'
    }
  }
  if (questionForm.tags.trim().length > 255) {
    errors.tags = '标签不能超过255个字符'
  }
  if (questionForm.analysis.trim().length > 10000) {
    errors.analysis = '解析不能超过10000个字符'
  }
  Object.assign(formErrors, errors)
  return Object.keys(errors).length === 0
}

function applyServerFieldErrors(error: unknown) {
  if (!(error instanceof ApiError) || !error.fieldErrors) return
  for (const item of error.fieldErrors) {
    if (
      item.field === 'content' ||
      item.field === 'stageId' ||
      item.field === 'type' ||
      item.field === 'difficulty' ||
      item.field === 'tags' ||
      item.field === 'answer' ||
      item.field === 'analysis'
    ) {
      if (!formErrors[item.field]) formErrors[item.field] = item.reason
    }
  }
}

async function submitQuestionForm() {
  if (formSubmitting.value) return
  formError.value = ''
  if (!validateQuestionForm()) return
  const type = questionForm.type as QuestionType
  let options: QuestionOptionInput[] = []
  let answer: string | null = null
  if (type === 1 || type === 2) {
    options = formOptions.value.map((option) => ({
      content: option.content.trim(),
      correct: option.correct
    }))
    answer = null
  } else if (type === 3) {
    options = []
    answer = questionForm.judgeAnswer
  } else {
    options = []
    answer = questionForm.shortAnswer.trim() || null
  }
  const payload: SaveQuestionPayload = {
    stageId: questionForm.stageId as number,
    type,
    difficulty: questionForm.difficulty as QuestionDifficulty,
    content: questionForm.content.trim(),
    tags: questionForm.tags.trim() || null,
    answer,
    analysis: questionForm.analysis.trim() || null,
    options
  }
  formSubmitting.value = true
  try {
    if (editingId.value !== null) {
      const wasRejected = editingStatus.value === 5
      await questionsApi.update(editingId.value, payload)
      ElMessage.success(wasRejected ? '保存成功，题目已重新进入待审核' : '保存成功')
    } else {
      await questionsApi.create(payload)
      ElMessage.success('新增成功，题目已进入待审核')
      currentPage.value = 1
    }
    formSubmitting.value = false
    formVisible.value = false
    await loadAll(true)
  } catch (error) {
    applyServerFieldErrors(error)
    formError.value = errorMessage(error, '保存失败，请稍后重试')
  } finally {
    formSubmitting.value = false
  }
}

// ============================
// Excel 导入
// ============================
const importVisible = ref(false)
const importFile = ref<File | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const previewLoading = ref(false)
const previewError = ref('')
const importFileErrors = ref<FileErrorItem[]>([])
const importPreview = ref<QuestionImportPreview | null>(null)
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
  if (!canImport.value) return
  resetImportState()
  importVisible.value = true
}

function closeImportModal() {
  if (previewLoading.value || confirmingImport.value) return
  importVisible.value = false
  resetImportState()
}

function triggerImportFilePicker() {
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

function formatFileSize(size: number): string {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

async function downloadQuestionTemplate() {
  if (downloadingTemplate.value) return
  downloadingTemplate.value = true
  try {
    await questionsApi.downloadTemplate()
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
    importPreview.value = await questionsApi.importPreview(importFile.value)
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
    const result = await questionsApi.importConfirm(importPreview.value.previewToken)
    ElMessage.success(`导入成功，共导入 ${result.totalCount} 道题目`)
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

// ============================
// 导出 Excel
// ============================
const exporting = ref(false)

async function handleExport() {
  if (exporting.value) return
  exporting.value = true
  try {
    await questionsApi.exportExcel({
      keyword: filters.keyword.trim() || undefined,
      stageId: filters.stageId === '' ? undefined : filters.stageId,
      type: filters.type === '' ? undefined : filters.type,
      difficulty: filters.difficulty === '' ? undefined : filters.difficulty,
      status: filters.status === '' ? undefined : filters.status
    })
    ElMessage.success('题目导出成功')
  } catch (error) {
    ElMessage.error(errorMessage(error, '导出失败，请稍后重试'))
  } finally {
    exporting.value = false
  }
}

onMounted(() => {
  loadAll()
})

onBeforeUnmount(() => {
  if (keywordTimer) clearTimeout(keywordTimer)
})
</script>

<template>
  <div class="questions-page">
    <!-- 统计卡片 -->
    <div class="question-stats-bar">
      <div v-for="card in statCards" :key="card.key" class="question-stat-card">
        <div class="question-stat-icon" :class="card.tone">{{ card.icon }}</div>
        <div class="question-stat-info">
          <h3>{{ card.value }}</h3>
          <p>{{ card.label }}</p>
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
            placeholder="搜索题目关键词..."
            @input="handleKeywordInput"
            @keyup.enter="handleKeywordEnter"
          />
          <select v-model="filters.stageId" class="filter-select" @change="applyFilters">
            <option value="">全部阶段</option>
            <optgroup
              v-for="group in stages"
              :key="group.subjectId"
              :label="group.subjectName"
            >
              <option v-for="stage in group.stages" :key="stage.id" :value="stage.id">
                {{ stage.name }}
              </option>
            </optgroup>
          </select>
          <select v-model="filters.type" class="filter-select" @change="applyFilters">
            <option value="">全部类型</option>
            <option v-for="item in typeOptions" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
          <select v-model="filters.difficulty" class="filter-select" @change="applyFilters">
            <option value="">全部难度</option>
            <option v-for="item in difficultyOptions" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
          <select v-model="filters.status" class="filter-select" @change="applyFilters">
            <option value="">全部状态</option>
            <option v-for="item in statusFilterOptions" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
        </div>
        <div class="header-actions">
          <button
            v-if="canImport"
            class="btn btn-secondary"
            type="button"
            @click="openImportModal"
          >
            📥 导入Excel
          </button>
          <button
            v-if="canExport"
            class="btn btn-secondary"
            type="button"
            :disabled="exporting"
            @click="handleExport"
          >
            {{ exporting ? '⏳ 导出中...' : '📤 导出Excel' }}
          </button>
          <button v-if="canAdd" class="btn btn-primary" type="button" @click="openCreateModal">
            ➕ 新增题目
          </button>
        </div>
      </div>

      <!-- 批量操作栏 -->
      <div v-if="selectedCount > 0" class="batch-bar">
        <span class="selected-count-text">
          已选择 <strong>{{ selectedCount }}</strong> 项
        </span>
        <button
          v-if="canEdit"
          class="btn btn-secondary btn-sm"
          type="button"
          :disabled="batchOperating"
          @click="handleBatchStatus('on')"
        >
          ⬆️ 批量上架
        </button>
        <button
          v-if="canEdit"
          class="btn btn-secondary btn-sm"
          type="button"
          :disabled="batchOperating"
          @click="handleBatchStatus('off')"
        >
          ⬇️ 批量下架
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
        <button class="btn btn-secondary btn-sm" type="button" @click="clearSelection">
          ✕ 取消选择
        </button>
      </div>

      <div v-if="loadError" class="table-error">
        <span>{{ loadError }}</span>
        <button class="btn btn-secondary btn-sm" type="button" @click="loadAll()">🔄 重新加载</button>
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
                  :disabled="loading || questions.length === 0"
                  @change="toggleSelectAll(($event.target as HTMLInputElement).checked)"
                />
              </th>
              <th style="width: 64px">ID</th>
              <th style="min-width: 240px">题目</th>
              <th style="width: 120px">阶段</th>
              <th style="width: 80px">类型</th>
              <th style="width: 74px">难度</th>
              <th style="width: 84px">状态</th>
              <th style="width: 112px">创建时间</th>
              <th style="width: 380px">操作</th>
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
            <tr v-else-if="questions.length === 0">
              <td colspan="9">
                <div class="empty-state">
                  <div class="empty-icon">📭</div>
                  <p>暂无匹配的题目，试试调整筛选条件</p>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="question in questions" :key="question.id">
                <td class="col-checkbox">
                  <input
                    type="checkbox"
                    class="row-checkbox"
                    :checked="selectedIds.has(question.id)"
                    @change="toggleRowSelection(question.id, ($event.target as HTMLInputElement).checked)"
                  />
                </td>
                <td class="id-cell">{{ question.id }}</td>
                <td>
                  <div
                    class="question-content-cell"
                    :title="question.content"
                    @click="openDetail(question.id)"
                  >
                    {{ question.content }}
                  </div>
                </td>
                <td>
                  <span :title="`${question.subjectName || ''} / ${question.stageName || ''}`">
                    {{ question.stageName || '-' }}
                  </span>
                </td>
                <td>
                  <span class="type-tag" :class="typeClass(question.type)">
                    {{ typeShortLabel(question.type) }}
                  </span>
                </td>
                <td>
                  <span class="difficulty-tag" :class="difficultyClass(question.difficulty)">
                    {{ difficultyLabel(question.difficulty) }}
                  </span>
                </td>
                <td>
                  <span
                    class="status-tag"
                    :class="statusClass(question.status)"
                    :title="question.status === 5 ? question.rejectReason || '' : ''"
                  >
                    {{ statusLabel(question.status) }}
                  </span>
                </td>
                <td class="time-cell">{{ formatDateTime(question.createdAt) }}</td>
                <td class="col-ops">
                  <div class="operation-btns">
                    <button
                      class="btn btn-secondary btn-sm"
                      type="button"
                      @click="openDetail(question.id)"
                    >
                      👁️ 查看
                    </button>
                    <template v-if="question.status === 3">
                      <button
                        v-if="canAudit"
                        class="btn btn-secondary btn-sm btn-approve"
                        type="button"
                        @click="handleApprove(question)"
                      >
                        ✅ 通过
                      </button>
                      <button
                        v-if="canAudit"
                        class="btn btn-secondary btn-sm btn-reject"
                        type="button"
                        @click="handleReject(question)"
                      >
                        ❌ 不通过
                      </button>
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm"
                        type="button"
                        :disabled="editOpening"
                        @click="openEditModal(question)"
                      >
                        ✏️ 编辑
                      </button>
                      <button
                        v-if="canDelete"
                        class="btn btn-secondary btn-sm btn-delete"
                        type="button"
                        @click="handleDeleteQuestion(question)"
                      >
                        🗑️ 删除
                      </button>
                    </template>
                    <template v-else-if="question.status === 1">
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm btn-takedown"
                        type="button"
                        @click="handleTakeDown(question)"
                      >
                        ⬇️ 下架
                      </button>
                    </template>
                    <template v-else-if="question.status === 2">
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm btn-approve"
                        type="button"
                        @click="handleRepublish(question)"
                      >
                        ⬆️ 上架
                      </button>
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm"
                        type="button"
                        :disabled="editOpening"
                        @click="openEditModal(question)"
                      >
                        ✏️ 编辑
                      </button>
                      <button
                        v-if="canDelete"
                        class="btn btn-secondary btn-sm btn-delete"
                        type="button"
                        @click="handleDeleteQuestion(question)"
                      >
                        🗑️ 删除
                      </button>
                    </template>
                    <template v-else-if="question.status === 5">
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm btn-resubmit"
                        type="button"
                        @click="handleResubmit(question)"
                      >
                        🔄 重新提交
                      </button>
                      <button
                        v-if="canEdit"
                        class="btn btn-secondary btn-sm"
                        type="button"
                        :disabled="editOpening"
                        @click="openEditModal(question)"
                      >
                        ✏️ 编辑
                      </button>
                      <button
                        v-if="canDelete"
                        class="btn btn-secondary btn-sm btn-delete"
                        type="button"
                        @click="handleDeleteQuestion(question)"
                      >
                        🗑️ 删除
                      </button>
                    </template>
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
            <button class="btn btn-secondary btn-sm" type="button" @click="retryDetail">
              🔄 重试
            </button>
          </div>
          <template v-else-if="detail">
            <div class="detail-section">
              <div class="section-title">题目信息</div>
              <div class="detail-meta-row">
                <span class="meta-chip">📂 {{ detail.subjectName || '-' }} / {{ detail.stageName || '-' }}</span>
                <span class="meta-chip">📝 {{ typeLabel(detail.type) }}</span>
                <span class="meta-chip">🏷️ {{ difficultyLabel(detail.difficulty) }}</span>
                <span class="status-tag" :class="statusClass(detail.status)">
                  {{ statusLabel(detail.status) }}
                </span>
              </div>
              <div class="detail-question-content">{{ detail.content }}</div>
              <div v-if="detail.status === 5 && detail.rejectReason" class="reject-reason-box">
                <strong>驳回原因：</strong>{{ detail.rejectReason }}
              </div>
            </div>

            <div v-if="detail.type === 1 || detail.type === 2" class="detail-section">
              <div class="section-title">📋 选项</div>
              <div
                v-for="option in detail.options"
                :key="option.optionKey"
                class="detail-option"
                :class="{ correct: option.correct }"
              >
                <span class="option-label">{{ option.optionKey }}</span>
                <span class="option-content">{{ option.content }}</span>
                <span v-if="option.correct" class="correct-badge">✓ 正确答案</span>
              </div>
            </div>

            <div v-if="detail.type === 3" class="detail-section">
              <div class="section-title">🎯 正确答案</div>
              <div class="detail-answer-box">{{ detail.answer || '-' }}</div>
            </div>

            <div v-if="detail.type === 4" class="detail-section">
              <div class="section-title">📝 参考答案</div>
              <div class="detail-answer-box is-pre">{{ detail.answer || '未填写参考答案' }}</div>
            </div>

            <div v-if="detail.tags" class="detail-section">
              <div class="section-title">🏷️ 标签</div>
              <div class="detail-tags">
                <span v-for="tag in splitTags(detail.tags)" :key="tag" class="detail-tag">
                  {{ tag }}
                </span>
              </div>
            </div>

            <div v-if="detail.analysis" class="detail-section">
              <div class="section-title">📖 解析</div>
              <div class="detail-analysis">{{ detail.analysis }}</div>
            </div>

            <div class="detail-section">
              <div class="section-title">📊 答题统计</div>
              <div class="detail-stats">
                <div class="detail-stat-item">
                  <div class="stat-value blue">{{ detail.doneCount }}</div>
                  <div class="stat-label">答题次数</div>
                </div>
                <div class="detail-stat-item">
                  <div class="stat-value green">{{ detail.correctCount }}</div>
                  <div class="stat-label">正确次数</div>
                </div>
                <div class="detail-stat-item">
                  <div class="stat-value orange">{{ detail.accuracyRate }}%</div>
                  <div class="stat-label">正确率</div>
                </div>
              </div>
            </div>
          </template>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" type="button" @click="closeDetail">关闭</button>
          <template v-if="detail">
            <template v-if="detail.status === 3">
              <button
                v-if="canAudit"
                class="btn btn-success"
                type="button"
                @click="detailApprove"
              >
                ✅ 审核通过
              </button>
              <button
                v-if="canAudit"
                class="btn btn-danger"
                type="button"
                @click="detailReject"
              >
                ❌ 审核不通过
              </button>
              <button v-if="canEdit" class="btn btn-secondary" type="button" @click="editFromDetail">
                ✏️ 编辑
              </button>
              <button
                v-if="canDelete"
                class="btn btn-secondary btn-delete"
                type="button"
                @click="detailDelete"
              >
                🗑️ 删除
              </button>
            </template>
            <template v-else-if="detail.status === 1">
              <button
                v-if="canEdit"
                class="btn btn-warning"
                type="button"
                @click="detailTakeDown"
              >
                ⬇️ 下架
              </button>
            </template>
            <template v-else-if="detail.status === 2">
              <button
                v-if="canEdit"
                class="btn btn-success"
                type="button"
                @click="detailRepublish"
              >
                ⬆️ 上架
              </button>
              <button v-if="canEdit" class="btn btn-secondary" type="button" @click="editFromDetail">
                ✏️ 编辑
              </button>
              <button
                v-if="canDelete"
                class="btn btn-secondary btn-delete"
                type="button"
                @click="detailDelete"
              >
                🗑️ 删除
              </button>
            </template>
            <template v-else-if="detail.status === 5">
              <button
                v-if="canEdit"
                class="btn btn-primary"
                type="button"
                @click="detailResubmit"
              >
                🔄 重新提交
              </button>
              <button v-if="canEdit" class="btn btn-secondary" type="button" @click="editFromDetail">
                ✏️ 编辑
              </button>
              <button
                v-if="canDelete"
                class="btn btn-secondary btn-delete"
                type="button"
                @click="detailDelete"
              >
                🗑️ 删除
              </button>
            </template>
          </template>
        </div>
      </div>
    </div>

    <!-- ==================== 新增 / 编辑题目弹窗 ==================== -->
    <div v-if="formVisible" class="modal-overlay" @click.self="closeFormModal">
      <div class="modal form-modal">
        <div class="modal-header">
          <h3 class="modal-title">{{ isEditMode ? '编辑题目' : '新增题目' }}</h3>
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
            <label for="questionContent">题目内容 <span class="required">*</span></label>
            <textarea
              id="questionContent"
              v-model="questionForm.content"
              class="form-control"
              :class="{ invalid: formErrors.content }"
              rows="3"
              placeholder="请输入题目内容"
              maxlength="2000"
              @input="clearFieldError('content')"
            ></textarea>
            <div v-if="formErrors.content" class="field-error">{{ formErrors.content }}</div>
          </div>

          <div class="form-row">
            <div class="form-group">
              <label for="questionStage">阶段 <span class="required">*</span></label>
              <select
                id="questionStage"
                v-model="questionForm.stageId"
                class="form-control"
                :class="{ invalid: formErrors.stageId }"
                @change="clearFieldError('stageId')"
              >
                <option value="">请选择阶段</option>
                <optgroup
                  v-for="group in stages"
                  :key="group.subjectId"
                  :label="group.subjectName"
                >
                  <option v-for="stage in group.stages" :key="stage.id" :value="stage.id">
                    {{ stage.name }}
                  </option>
                </optgroup>
              </select>
              <div v-if="formErrors.stageId" class="field-error">{{ formErrors.stageId }}</div>
            </div>
            <div class="form-group">
              <label for="questionType">类型 <span class="required">*</span></label>
              <select
                id="questionType"
                v-model.number="questionForm.type"
                class="form-control"
                :class="{ invalid: formErrors.type }"
                @change="handleTypeChange"
              >
                <option value="">请选择类型</option>
                <option v-for="item in typeOptions" :key="item.value" :value="item.value">
                  {{ item.label }}
                </option>
              </select>
              <div v-if="formErrors.type" class="field-error">{{ formErrors.type }}</div>
            </div>
          </div>

          <div class="form-row">
            <div class="form-group">
              <label for="questionDifficulty">难度 <span class="required">*</span></label>
              <select
                id="questionDifficulty"
                v-model.number="questionForm.difficulty"
                class="form-control"
                :class="{ invalid: formErrors.difficulty }"
                @change="clearFieldError('difficulty')"
              >
                <option value="">请选择难度</option>
                <option v-for="item in difficultyOptions" :key="item.value" :value="item.value">
                  {{ item.label }}
                </option>
              </select>
              <div v-if="formErrors.difficulty" class="field-error">
                {{ formErrors.difficulty }}
              </div>
            </div>
            <div class="form-group">
              <label for="questionTags">标签</label>
              <input
                id="questionTags"
                v-model="questionForm.tags"
                type="text"
                class="form-control"
                :class="{ invalid: formErrors.tags }"
                placeholder="多个标签用逗号分隔，例如：Java基础,集合框架"
                maxlength="255"
                autocomplete="off"
                @input="clearFieldError('tags')"
              />
              <div v-if="formErrors.tags" class="field-error">{{ formErrors.tags }}</div>
            </div>
          </div>

          <!-- 单选 / 多选选项管理 -->
          <div v-if="isChoiceType" class="form-group">
            <label>选项管理 <span class="required">*</span></label>
            <div class="options-container">
              <div v-for="(option, index) in formOptions" :key="index" class="option-row">
                <span class="option-idx">{{ optionLetter(index) }}</span>
                <input
                  v-model="option.content"
                  type="text"
                  class="form-control option-input"
                  :placeholder="`选项 ${optionLetter(index)}`"
                  maxlength="500"
                  @input="clearFieldError('options')"
                />
                <label
                  class="option-correct-label"
                  :title="questionForm.type === 1 ? '设为正确答案' : '设为正确答案（可多选）'"
                >
                  <input
                    :type="questionForm.type === 1 ? 'radio' : 'checkbox'"
                    :name="questionForm.type === 1 ? 'correct-option' : undefined"
                    :checked="option.correct"
                    @change="handleOptionCorrectChange(index, ($event.target as HTMLInputElement).checked)"
                  />
                  <span>{{ questionForm.type === 1 ? '正确' : '多选' }}</span>
                </label>
                <button
                  class="option-remove"
                  type="button"
                  title="移除选项"
                  :disabled="formOptions.length <= 2"
                  @click="removeOption(index)"
                >
                  ✕
                </button>
              </div>
              <button
                type="button"
                class="option-add-btn"
                :disabled="formOptions.length >= 6"
                @click="addOption"
              >
                ➕ 添加选项（{{ formOptions.length }}/6）
              </button>
            </div>
            <div v-if="formErrors.options" class="field-error">{{ formErrors.options }}</div>
            <div v-else class="form-hint">选项数量 2~6 项；单选恰 1 个正确答案，多选至少 1 个正确答案</div>
          </div>

          <!-- 判断题正确答案 -->
          <div v-if="questionForm.type === 3" class="form-group">
            <label>正确答案 <span class="required">*</span></label>
            <div class="judge-answer-row">
              <label class="judge-radio">
                <input
                  v-model="questionForm.judgeAnswer"
                  type="radio"
                  value="正确"
                  @change="clearFieldError('answer')"
                />
                <span>正确</span>
              </label>
              <label class="judge-radio">
                <input
                  v-model="questionForm.judgeAnswer"
                  type="radio"
                  value="错误"
                  @change="clearFieldError('answer')"
                />
                <span>错误</span>
              </label>
            </div>
            <div v-if="formErrors.answer" class="field-error">{{ formErrors.answer }}</div>
          </div>

          <!-- 简答题参考答案 -->
          <div v-if="questionForm.type === 4" class="form-group">
            <label for="shortAnswer">参考答案</label>
            <textarea
              id="shortAnswer"
              v-model="questionForm.shortAnswer"
              class="form-control"
              rows="4"
              placeholder="请输入参考答案（可留空）"
              @input="clearFieldError('answer')"
            ></textarea>
            <div class="form-hint">简答题参考答案可留空，支持多行文本</div>
          </div>

          <div class="form-group">
            <label for="questionAnalysis">解析</label>
            <textarea
              id="questionAnalysis"
              v-model="questionForm.analysis"
              class="form-control"
              :class="{ invalid: formErrors.analysis }"
              rows="3"
              placeholder="请输入题目解析"
              maxlength="10000"
              @input="clearFieldError('analysis')"
            ></textarea>
            <div v-if="formErrors.analysis" class="field-error">{{ formErrors.analysis }}</div>
          </div>

          <div class="form-group">
            <label>状态</label>
            <div class="readonly-status-row">
              <span v-if="isEditMode && editingStatus" class="status-tag" :class="statusClass(editingStatus)">
                {{ statusLabel(editingStatus) }}
              </span>
              <span v-else class="status-tag pending">待审核</span>
              <span class="readonly-hint">状态由审核与上架/下架按钮流转，此处不可修改</span>
            </div>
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
            @click="submitQuestionForm"
          >
            {{ formSubmitting ? '⏳ 保存中...' : '💾 保存' }}
          </button>
        </div>
      </div>
    </div>

    <!-- ==================== 导入 Excel 弹窗 ==================== -->
    <div v-if="importVisible" class="modal-overlay" @click.self="closeImportModal">
      <div class="modal import-modal">
        <div class="modal-header">
          <h3 class="modal-title">导入题目</h3>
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
              支持 <strong>.xlsx / .xls</strong> 文件，单次最多 <strong>500</strong> 道题目，文件大小
              ≤ <strong>5MB</strong>；仅取首个工作表，按表头名识别列，列顺序可变。
            </div>
            <div class="format-line">
              表头：<code>题干｜学科｜阶段｜题型｜难度｜选项A~选项F｜正确答案｜解析｜标签</code>
            </div>
            <div class="format-line">
              单张工作表可混排 <strong>单选 / 多选 / 判断 / 简答</strong> 四种题型；判断/简答行选项列留空。
              题型填 单选/多选/判断/简答；难度填 简单/中等/困难（或 1/2/3）；标签用逗号/顿号/分号分隔。
            </div>
            <div class="format-actions">
              <button
                class="btn btn-secondary btn-sm"
                type="button"
                :disabled="downloadingTemplate || previewLoading || confirmingImport"
                @click="downloadQuestionTemplate"
              >
                {{ downloadingTemplate ? '⏳ 下载中...' : '📥 下载导入模板' }}
              </button>
            </div>
          </div>

          <div class="import-upload-area" @click="triggerImportFilePicker">
            <input
              ref="fileInputRef"
              type="file"
              class="hidden-file-input"
              accept=".xlsx,.xls"
              @change="handleImportFileChange"
            />
            <div class="upload-icon">📥</div>
            <div class="upload-title">{{ importFile ? '重新选择文件' : '点击上传文件' }}</div>
            <div class="upload-hint">支持 .xlsx、.xls 格式，≤ 5MB</div>
            <div v-if="importFile" class="selected-file">
              ✅ {{ importFile.name }}（{{ formatFileSize(importFile.size) }}）
            </div>
          </div>

          <div v-if="previewError" class="form-error-banner">{{ previewError }}</div>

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

          <template v-if="importPreview">
            <div class="preview-summary">
              共解析 <strong>{{ importPreview.totalCount }}</strong> 道题目，有效
              <strong class="text-success">{{ importPreview.validCount }}</strong> 道，警告
              <strong class="text-warning">{{ importPreview.warningCount }}</strong> 道
              <span class="summary-note">（警告行仍会照常导入，题目统一进入待审核）</span>
            </div>
            <div v-if="importPreview.warnings.length > 0" class="preview-warning-panel">
              <div class="preview-warning-title">⚠️ 警告明细</div>
              <table class="preview-table">
                <thead>
                  <tr>
                    <th style="width: 80px">行号</th>
                    <th>警告原因</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="item in importPreview.warnings" :key="item.row">
                    <td>第 {{ item.row }} 行</td>
                    <td class="warning-reason">{{ item.reason }}</td>
                  </tr>
                </tbody>
              </table>
              <div
                v-if="importPreview.warningCount > importPreview.warnings.length"
                class="preview-limit"
              >
                仅展示前 {{ importPreview.warnings.length }} 行，共 {{ importPreview.warningCount }} 行警告
              </div>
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
  </div>
</template>

<style scoped>
.questions-page {
  color: #303133;
}

/* 统计卡片 */
.question-stats-bar {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 20px;
}

.question-stat-card {
  background: white;
  border-radius: 12px;
  padding: 14px 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  min-width: 0;
}

.question-stat-icon {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex: none;
}

.question-stat-icon.blue {
  background: rgba(64, 158, 255, 0.1);
}

.question-stat-icon.green {
  background: rgba(103, 194, 58, 0.1);
}

.question-stat-icon.orange {
  background: rgba(230, 162, 60, 0.1);
}

.question-stat-icon.purple {
  background: rgba(114, 69, 209, 0.1);
}

.question-stat-info {
  min-width: 0;
}

.question-stat-info h3 {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  line-height: 1.2;
}

.question-stat-info p {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
  white-space: nowrap;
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
  gap: 10px;
  flex-wrap: wrap;
}

.search-input {
  width: 210px;
  padding: 9px 14px;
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
  padding: 9px 32px 9px 14px;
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
  max-width: 190px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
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

.btn-warning {
  background: linear-gradient(135deg, #e6a23c 0%, #cf9236 100%);
  color: white;
}

.btn-danger {
  background: linear-gradient(135deg, #f56c6c 0%, #e45656 100%);
  color: white;
}

.btn-sm {
  padding: 5px 9px;
  font-size: 12px;
  border-radius: 6px;
}

/* 批量操作栏 */
.batch-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 24px;
  background: rgba(64, 158, 255, 0.05);
  border-bottom: 1px solid rgba(64, 158, 255, 0.15);
  flex-wrap: wrap;
}

.selected-count-text {
  font-size: 14px;
  color: #606266;
  margin-right: 4px;
}

.selected-count-text strong {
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
  min-width: 1320px;
  border-collapse: collapse;
}

.table th,
.table td {
  padding: 13px 8px;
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

.col-checkbox {
  width: 40px;
  text-align: center !important;
}

.table td.col-ops {
  text-align: left;
}

.row-checkbox {
  width: 16px;
  height: 16px;
  cursor: pointer;
  accent-color: #409eff;
  vertical-align: middle;
}

.id-cell {
  font-size: 12px;
  color: #909399;
}

.question-content-cell {
  max-width: 360px;
  margin: 0 auto;
  color: #409eff;
  font-weight: 500;
  line-height: 1.5;
  cursor: pointer;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  text-align: left;
  transition: color 0.2s;
}

.question-content-cell:hover {
  color: #337ecc;
  text-decoration: underline;
}

.type-tag,
.difficulty-tag,
.status-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 12px;
  font-size: 12px;
  line-height: 1.5;
  white-space: nowrap;
}

.type-tag.single {
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.type-tag.multiple {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.type-tag.judge {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.type-tag.short {
  background: rgba(144, 147, 153, 0.12);
  color: #909399;
}

.difficulty-tag.easy {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.difficulty-tag.medium {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.difficulty-tag.hard {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.status-tag.published {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.status-tag.pending {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.status-tag.unpublished,
.status-tag.rejected {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.status-tag.draft {
  background: rgba(144, 147, 153, 0.12);
  color: #909399;
}

.time-cell {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.operation-btns {
  display: flex;
  gap: 6px;
  align-items: center;
  justify-content: flex-start;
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

.operation-btns .btn-approve {
  color: #529b2e !important;
  background: rgba(103, 194, 58, 0.1);
  border-color: rgba(103, 194, 58, 0.28);
}

.operation-btns .btn-reject,
.operation-btns .btn-delete {
  color: #e45656 !important;
  background: rgba(245, 108, 108, 0.08);
  border-color: rgba(245, 108, 108, 0.25);
}

.operation-btns .btn-takedown {
  color: #cf9236 !important;
  background: rgba(230, 162, 60, 0.1);
  border-color: rgba(230, 162, 60, 0.28);
}

.operation-btns .btn-resubmit {
  color: #337ecc !important;
  background: rgba(64, 158, 255, 0.08);
  border-color: rgba(64, 158, 255, 0.28);
}

.operation-btns .btn-approve:hover:not(:disabled) {
  color: #3f7d20 !important;
  background: rgba(103, 194, 58, 0.16);
  border-color: #67c23a;
}

.operation-btns .btn-reject:hover:not(:disabled),
.operation-btns .btn-delete:hover:not(:disabled) {
  color: #d94b4b !important;
  background: rgba(245, 108, 108, 0.14);
  border-color: #f56c6c;
}

.operation-btns .btn-takedown:hover:not(:disabled) {
  color: #b07a22 !important;
  background: rgba(230, 162, 60, 0.16);
  border-color: #e6a23c;
}

.operation-btns .btn-resubmit:hover:not(:disabled) {
  color: #2b6db8 !important;
  background: rgba(64, 158, 255, 0.14);
  border-color: #409eff;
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
  flex-wrap: wrap;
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
  max-width: 560px;
  max-height: 90vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.15);
}

.detail-modal {
  max-width: 760px;
}

.form-modal {
  max-width: 800px;
}

.import-modal {
  max-width: 760px;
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
  padding: 22px 24px;
  overflow-y: auto;
  flex: 1;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex: none;
  flex-wrap: wrap;
}

/* 详情 */
.state-inline {
  text-align: center;
  padding: 40px 0;
  color: #909399;
  font-size: 14px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.state-inline.is-error {
  color: #f56c6c;
}

.detail-section {
  margin-bottom: 18px;
}

.detail-section:last-child {
  margin-bottom: 0;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
  padding-bottom: 6px;
  border-bottom: 1px solid #e4e7ed;
}

.detail-meta-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}

.meta-chip {
  font-size: 12px;
  color: #606266;
  background: #f5f7fa;
  padding: 3px 10px;
  border-radius: 10px;
}

.detail-question-content {
  font-size: 15px;
  color: #303133;
  line-height: 1.8;
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
  white-space: pre-wrap;
  word-break: break-word;
}

.reject-reason-box {
  margin-top: 10px;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.08);
  border: 1px solid rgba(245, 108, 108, 0.25);
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.6;
}

.detail-option {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 14px;
  margin-bottom: 8px;
  border-radius: 8px;
  border: 1px solid #e4e7ed;
  transition: all 0.2s;
}

.detail-option:last-child {
  margin-bottom: 0;
}

.detail-option.correct {
  border-color: #67c23a;
  background: rgba(103, 194, 58, 0.05);
}

.detail-option .option-label {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #f5f7fa;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: #606266;
  flex-shrink: 0;
}

.detail-option.correct .option-label {
  background: #67c23a;
  color: white;
}

.detail-option .option-content {
  flex: 1;
  font-size: 14px;
  color: #303133;
  word-break: break-word;
}

.correct-badge {
  font-size: 12px;
  color: #67c23a;
  font-weight: 500;
  flex: none;
}

.detail-answer-box {
  padding: 10px 14px;
  background: #f0f9eb;
  border: 1px solid rgba(103, 194, 58, 0.25);
  border-radius: 8px;
  font-size: 14px;
  color: #303133;
  line-height: 1.8;
  word-break: break-word;
}

.detail-answer-box.is-pre {
  white-space: pre-wrap;
}

.detail-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.detail-tag {
  padding: 4px 12px;
  border-radius: 12px;
  font-size: 12px;
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.detail-analysis {
  padding: 12px 16px;
  background: rgba(230, 162, 60, 0.05);
  border: 1px solid rgba(230, 162, 60, 0.2);
  border-radius: 8px;
  font-size: 14px;
  color: #606266;
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}

.detail-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.detail-stat-item {
  text-align: center;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 8px;
}

.detail-stat-item .stat-value {
  font-size: 24px;
  font-weight: 700;
  color: #303133;
}

.detail-stat-item .stat-value.green {
  color: #67c23a;
}

.detail-stat-item .stat-value.blue {
  color: #409eff;
}

.detail-stat-item .stat-value.orange {
  color: #e6a23c;
}

.detail-stat-item .stat-label {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

/* 表单 */
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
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
  min-height: 70px;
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

.options-container {
  margin-top: 4px;
}

.option-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.option-row .option-idx {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #f5f7fa;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: #606266;
  flex-shrink: 0;
}

.option-row .option-input {
  flex: 1;
  min-width: 0;
  padding: 8px 12px;
}

.option-correct-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #606266;
  cursor: pointer;
  flex-shrink: 0;
}

.option-correct-label input {
  width: 16px;
  height: 16px;
  cursor: pointer;
  accent-color: #409eff;
}

.option-row .option-remove {
  width: 28px;
  height: 28px;
  border: none;
  background: transparent;
  color: #f56c6c;
  cursor: pointer;
  font-size: 16px;
  border-radius: 4px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  transition: background 0.2s;
}

.option-row .option-remove:hover:not(:disabled) {
  background: rgba(245, 108, 108, 0.1);
}

.option-row .option-remove:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.option-add-btn {
  padding: 6px 14px;
  border: 1px dashed #dcdfe6;
  border-radius: 6px;
  background: white;
  color: #606266;
  cursor: pointer;
  font-size: 13px;
  transition: all 0.2s;
  font-family: inherit;
}

.option-add-btn:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.option-add-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.judge-answer-row {
  display: flex;
  gap: 24px;
  align-items: center;
  padding: 8px 0;
}

.judge-radio {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  font-size: 14px;
  color: #606266;
}

.judge-radio input {
  width: 16px;
  height: 16px;
  accent-color: #409eff;
  cursor: pointer;
}

.readonly-status-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.readonly-hint {
  font-size: 12px;
  color: #909399;
}

/* 导入 */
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

.import-upload-area {
  border: 2px dashed #dcdfe6;
  border-radius: 12px;
  padding: 26px 20px;
  text-align: center;
  background: #fafafa;
  cursor: pointer;
  transition: all 0.2s;
  margin-bottom: 16px;
}

.import-upload-area:hover {
  border-color: #409eff;
  background: rgba(64, 158, 255, 0.03);
}

.hidden-file-input {
  display: none;
}

.upload-icon {
  font-size: 34px;
  margin-bottom: 8px;
  line-height: 1;
}

.upload-title {
  font-size: 15px;
  font-weight: 500;
  color: #409eff;
}

.upload-hint {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

.selected-file {
  margin-top: 8px;
  font-size: 13px;
  color: #67c23a;
  word-break: break-all;
}

.import-loading {
  text-align: center;
  padding: 28px 0;
  color: #909399;
  font-size: 14px;
}

.import-error-panel {
  border: 1px solid rgba(245, 108, 108, 0.35);
  background: rgba(245, 108, 108, 0.04);
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 14px;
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

.preview-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.preview-table th {
  padding: 7px 10px;
  background: #f5f7fa;
  color: #606266;
  font-weight: 600;
  border-bottom: 1px solid #e4e7ed;
  text-align: left;
  white-space: nowrap;
}

.preview-table td {
  padding: 7px 10px;
  border-bottom: 1px solid #f0f2f5;
  color: #303133;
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
  margin-bottom: 12px;
  line-height: 1.6;
}

.summary-note {
  font-size: 12px;
  color: #909399;
}

.text-success {
  color: #67c23a;
}

.text-warning {
  color: #b88230;
}

.preview-warning-panel {
  border: 1px solid rgba(230, 162, 60, 0.3);
  background: rgba(230, 162, 60, 0.05);
  border-radius: 8px;
  padding: 10px 12px;
  max-height: 220px;
  overflow-y: auto;
  margin-bottom: 12px;
}

.preview-warning-title {
  font-size: 13px;
  font-weight: 600;
  color: #b88230;
  margin-bottom: 6px;
}

.warning-reason {
  color: #b88230;
}

.preview-limit {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
}

.import-submit-error {
  margin-bottom: 0;
  margin-top: 10px;
}

@media (max-width: 1500px) {
  .question-stats-bar {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

@media (max-width: 1100px) {
  .question-stats-bar {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }

  .toolbar {
    flex-direction: column;
    align-items: stretch;
  }

  .search-input,
  .filter-select {
    width: 100%;
    max-width: none;
  }
}
</style>
