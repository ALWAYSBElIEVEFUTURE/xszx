<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { portalApi } from '@/api/portal'
import { PortalData, refreshPortalUserData } from '@/store/portalData'

type WrongStatus = 1 | 2
type WrongLevel = 'high' | 'medium' | 'low'
type FilterStatus = 'all' | WrongStatus
type RetryMode = 'browse' | 'retry'
type DateFilter = 'all' | 'week' | 'month'
type SortBy = 'time' | 'count'

interface RawWrongQuestion {
  id: string
  questionId: string
  subject: string
  catalogName: string
  wrongCount: number
  correctedCount?: number
  lastWrongTime: string
  yourAnswer: string
  correctAnswer: string
  status: string | number
}

interface QuestionOption {
  id: string
  content: string
  correct: boolean
}

interface MockQuestion {
  id: number
  subject: string
  type: string
  options?: QuestionOption[]
  analysis?: string
}

interface MockSubject {
  name: string
  catalogs?: Array<{ name: string }>
}

interface WrongItem {
  id: string
  questionId: string
  questionNumber: number | null
  subject: string
  catalogName: string
  subjectName: string
  wrongCount: number
  correctedCount: number
  lastWrongTime: string
  yourAnswer: string
  correctAnswer: string
  analysis: string
  type: string
  options: QuestionOption[]
  status: WrongStatus
}

interface StatusOption {
  value: FilterStatus
  label: string
}

const LETTERS = ['A', 'B', 'C', 'D', 'E', 'F']
const PAGE_SIZE = 4

const router = useRouter()

const subjectList = (PortalData.subjects || []) as unknown as MockSubject[]

function resolveSubjectName(catalogName: string): string {
  const matched = subjectList.find(subject =>
    (subject.catalogs || []).some(catalog => catalog.name === catalogName)
  )
  return matched ? matched.name : '综合学科'
}

function parseQuestionNumber(questionId: string): number | null {
  const match = /^q0*(\d+)$/i.exec(questionId)
  if (match) return Number(match[1])
  const numeric = Number(questionId)
  return Number.isFinite(numeric) ? numeric : null
}

function normalizeStatus(status: unknown): WrongStatus {
  return status === 2 || status === '2' || status === 'mastered' ? 2 : 1
}

// 将错题与题库题目关联，补全题目类型、选项和解析
function buildWrongItems(): WrongItem[] {
  const rawList = (PortalData.wrongQuestions || []) as unknown as RawWrongQuestion[]
  const questionList = (PortalData.questions || []) as unknown as MockQuestion[]

  return rawList.map(raw => {
    const questionNumber = parseQuestionNumber(String(raw.questionId))
    const original = (questionNumber !== null
      ? questionList.find(question => question.id === questionNumber)
      : undefined) || questionList.find(question => question.subject === raw.subject)

    return {
      id: raw.id,
      questionId: String(raw.questionId),
      questionNumber,
      subject: raw.subject,
      catalogName: raw.catalogName,
      subjectName: resolveSubjectName(raw.catalogName),
      wrongCount: raw.wrongCount,
      correctedCount: typeof raw.correctedCount === 'number' ? raw.correctedCount : 0,
      lastWrongTime: raw.lastWrongTime,
      yourAnswer: raw.yourAnswer,
      correctAnswer: raw.correctAnswer,
      analysis: original?.analysis || '',
      type: original?.type || 'short',
      options: original?.options ? original.options.map(option => ({ ...option })) : [],
      status: normalizeStatus(raw.status)
    }
  })
}

const wrongQuestions = ref<WrongItem[]>(buildWrongItems())

const mode = ref<RetryMode>('browse')
const statusFilter = ref<FilterStatus>('all')
const subjectFilter = ref('全部')
const categoryFilter = ref('全部')
const dateFilter = ref<DateFilter>('all')
const sortBy = ref<SortBy>('time')
const keyword = ref('')
const currentPage = ref(1)
const selectedIds = ref<string[]>([])

const statusOptions: StatusOption[] = [
  { value: 'all', label: '全部' },
  { value: 1, label: '待复习' },
  { value: 2, label: '已掌握' }
]

const stats = computed(() => {
  const total = wrongQuestions.value.length
  const pending = wrongQuestions.value.filter(item => item.status === 1).length
  const mastered = wrongQuestions.value.filter(item => item.status === 2).length
  const rate = total > 0 ? Math.round((mastered / total) * 100) : 0
  return { total, pending, mastered, rate }
})

const topHits = computed(() =>
  wrongQuestions.value
    .filter(item => item.status === 1)
    .slice()
    .sort((a, b) => b.wrongCount - a.wrongCount)
    .slice(0, 3)
)

const subjectOptions = computed(() => {
  const names: string[] = []
  wrongQuestions.value.forEach(item => {
    if (!names.includes(item.subjectName)) names.push(item.subjectName)
  })
  return names
})

const categoryOptions = computed(() => {
  const names: string[] = []
  wrongQuestions.value.forEach(item => {
    if (!names.includes(item.catalogName)) names.push(item.catalogName)
  })
  return names
})

const filteredQuestions = computed(() => {
  let list = wrongQuestions.value.slice()

  if (statusFilter.value !== 'all') {
    list = list.filter(item => item.status === statusFilter.value)
  }
  if (subjectFilter.value !== '全部') {
    list = list.filter(item => item.subjectName === subjectFilter.value)
  }
  if (categoryFilter.value !== '全部') {
    list = list.filter(item => item.catalogName === categoryFilter.value)
  }
  if (dateFilter.value !== 'all') {
    const days = dateFilter.value === 'week' ? 7 : 30
    const cutoff = Date.now() - days * 24 * 60 * 60 * 1000
    list = list.filter(item => new Date(item.lastWrongTime).getTime() >= cutoff)
  }

  const query = keyword.value.trim().toLowerCase()
  if (query) {
    list = list.filter(item =>
      item.subject.toLowerCase().includes(query) ||
      item.catalogName.toLowerCase().includes(query)
    )
  }

  if (sortBy.value === 'time') {
    list.sort((a, b) => new Date(b.lastWrongTime).getTime() - new Date(a.lastWrongTime).getTime())
  } else {
    list.sort((a, b) => b.wrongCount - a.wrongCount)
  }

  return list
})

const totalPages = computed(() => Math.max(1, Math.ceil(filteredQuestions.value.length / PAGE_SIZE)))

const pagedQuestions = computed(() => {
  const start = (currentPage.value - 1) * PAGE_SIZE
  return filteredQuestions.value.slice(start, start + PAGE_SIZE)
})

const pageNumbers = computed(() =>
  Array.from({ length: totalPages.value }, (_, index) => index + 1)
)

watch([statusFilter, subjectFilter, categoryFilter, dateFilter, sortBy, keyword], () => {
  currentPage.value = 1
})

watch(totalPages, total => {
  if (currentPage.value > total) currentPage.value = total
})

watch(subjectOptions, options => {
  if (subjectFilter.value !== '全部' && !options.includes(subjectFilter.value)) {
    subjectFilter.value = '全部'
  }
})

watch(categoryOptions, options => {
  if (categoryFilter.value !== '全部' && !options.includes(categoryFilter.value)) {
    categoryFilter.value = '全部'
  }
})

function setStatusFilter(value: FilterStatus) {
  statusFilter.value = value
}

function goToPage(page: number) {
  if (page < 1 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
}

function getLevel(wrongCount: number): WrongLevel {
  if (wrongCount >= 3) return 'high'
  if (wrongCount >= 2) return 'medium'
  return 'low'
}

function getWrongBadgeClass(wrongCount: number): string {
  return `badge-${getLevel(wrongCount)}`
}

function getWrongLabel(wrongCount: number): string {
  const level = getLevel(wrongCount)
  if (level === 'high') return '高频易错'
  if (level === 'medium') return '多次错误'
  return '偶尔错误'
}

function getCardClass(item: WrongItem): string {
  if (item.status === 2) return 'wrong-card mastered-card'
  return `wrong-card level-${getLevel(item.wrongCount)}`
}

function getCorrectedCount(item: WrongItem): number {
  return Math.min(item.correctedCount, 3)
}

function getProgressPercent(item: WrongItem): number {
  return (getCorrectedCount(item) / 3) * 100
}

function getProgressFillClass(item: WrongItem): string {
  const count = getCorrectedCount(item)
  if (count >= 3) return 'fill-high'
  if (count >= 2) return 'fill-medium'
  return 'fill-low'
}

function truncateText(text: string, maxLength: number): string {
  return text.length > maxLength ? `${text.slice(0, maxLength)}...` : text
}

function isSelected(id: string): boolean {
  return selectedIds.value.includes(id)
}

function handleCheckboxChange(id: string, event: Event) {
  const checked = (event.target as HTMLInputElement).checked
  if (checked) {
    if (!selectedIds.value.includes(id)) selectedIds.value.push(id)
  } else {
    selectedIds.value = selectedIds.value.filter(selectedId => selectedId !== id)
  }
}

function clearSelection() {
  selectedIds.value = []
}

async function confirmAction(message: string): Promise<boolean> {
  try {
    await ElMessageBox.confirm(message, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    return true
  } catch {
    return false
  }
}

// 跳转刷题页执行错题重做
function redoQuestion(item: WrongItem) {
  const query: Record<string, string> = {
    mode: 'wrong',
    wrongId: item.id,
    questionId: item.questionId,
    ids: item.id
  }
  if (item.questionNumber !== null) query.questionNo = String(item.questionNumber)
  router.push({ path: '/practice', query })
}

async function markMastered(item: WrongItem) {
  if (item.status === 2) return
  try {
    await portalApi.markWrongMastered(item.id)
    item.status = 2
    ElMessage.success('已标记为掌握')
    await refreshPortalUserData().catch(() => undefined)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function removeWrong(item: WrongItem) {
  const confirmed = await confirmAction('确定要移除此错题吗？')
  if (!confirmed) return
  try {
    await portalApi.removeWrongBook(item.id)
    wrongQuestions.value = wrongQuestions.value.filter(question => question.id !== item.id)
    selectedIds.value = selectedIds.value.filter(id => id !== item.id)
    ElMessage.success('已移除')
    await refreshPortalUserData().catch(() => undefined)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function batchMarkMastered() {
  const count = selectedIds.value.length
  if (count === 0) return
  const confirmed = await confirmAction(`确定要将选中的 ${count} 道错题标记为已掌握吗？`)
  if (!confirmed) return
  const selected = new Set(selectedIds.value)
  const targets = wrongQuestions.value.filter(item => selected.has(item.id) && item.status === 1)
  try {
    await Promise.all(targets.map(item => portalApi.markWrongMastered(item.id)))
    targets.forEach(item => { item.status = 2 })
    clearSelection()
    ElMessage.success(`已标记 ${count} 道错题为已掌握`)
    await refreshPortalUserData().catch(() => undefined)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function batchRemove() {
  const count = selectedIds.value.length
  if (count === 0) return
  const confirmed = await confirmAction(`确定要移除选中的 ${count} 道错题吗？`)
  if (!confirmed) return
  const selected = new Set(selectedIds.value)
  const targets = wrongQuestions.value.filter(item => selected.has(item.id))
  try {
    await Promise.all(targets.map(item => portalApi.removeWrongBook(item.id)))
    wrongQuestions.value = wrongQuestions.value.filter(item => !selected.has(item.id))
    clearSelection()
    ElMessage.success(`已移除 ${count} 道错题`)
    await refreshPortalUserData().catch(() => undefined)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

// ============================
// 重做模式
// ============================
const retryIds = ref<string[]>([])
const currentRetryIndex = ref(0)
const retrySubmitted = ref(false)
const retrySelectedOptions = ref<string[]>([])
const retryIsCorrect = ref<boolean | null>(null)

const retrySessionQuestions = computed<WrongItem[]>(() =>
  retryIds.value
    .map(id => wrongQuestions.value.find(item => item.id === id))
    .filter((item): item is WrongItem => Boolean(item))
)

const currentRetryItem = computed<WrongItem | null>(
  () => retrySessionQuestions.value[currentRetryIndex.value] || null
)

const hasRetryOptions = computed(
  () => (currentRetryItem.value?.options.length || 0) > 0
)

function resetRetryAnswerState() {
  retrySubmitted.value = false
  retrySelectedOptions.value = []
  retryIsCorrect.value = null
}

function startRetrySession() {
  retryIds.value = wrongQuestions.value
    .filter(item => item.status === 1)
    .map(item => item.id)
  currentRetryIndex.value = 0
  resetRetryAnswerState()
}

function switchMode(nextMode: RetryMode) {
  if (nextMode === mode.value) {
    if (nextMode === 'retry') startRetrySession()
    return
  }
  mode.value = nextMode
  clearSelection()
  if (nextMode === 'retry') startRetrySession()
}

function getRetryOptionClass(option: QuestionOption): Record<string, boolean> {
  const item = currentRetryItem.value
  if (!item) return {}
  const selected = retrySelectedOptions.value.includes(option.id)
  if (!retrySubmitted.value) return { selected }

  const correctIds = item.options.filter(opt => opt.correct).map(opt => opt.id)
  if (correctIds.includes(option.id)) return { correct: true }
  if (selected) return { wrong: true }
  return {}
}

function getRetryOptionIcon(option: QuestionOption): string {
  if (!retrySubmitted.value) return ''
  const item = currentRetryItem.value
  if (!item) return ''
  const correctIds = item.options.filter(opt => opt.correct).map(opt => opt.id)
  if (correctIds.includes(option.id)) return '✓'
  if (retrySelectedOptions.value.includes(option.id)) return '✗'
  return ''
}

function selectRetryOption(option: QuestionOption) {
  if (retrySubmitted.value) return
  const item = currentRetryItem.value
  if (!item) return
  const isSingle = item.type === 'single' || item.type === 'judge'
  if (isSingle) {
    retrySelectedOptions.value = [option.id]
    return
  }
  if (retrySelectedOptions.value.includes(option.id)) {
    retrySelectedOptions.value = retrySelectedOptions.value.filter(id => id !== option.id)
  } else {
    retrySelectedOptions.value = [...retrySelectedOptions.value, option.id]
  }
}

function submitRetryAnswer() {
  if (retrySubmitted.value) return
  const item = currentRetryItem.value
  if (!item || item.options.length === 0) return
  if (retrySelectedOptions.value.length === 0) {
    ElMessage.warning('请先选择一个答案')
    return
  }

  const correctIds = item.options.filter(option => option.correct).map(option => option.id)
  const isCorrect = correctIds.length === retrySelectedOptions.value.length &&
    correctIds.every(id => retrySelectedOptions.value.includes(id))

  retrySubmitted.value = true
  retryIsCorrect.value = isCorrect
  if (!isCorrect) return

  item.correctedCount = Math.min(item.correctedCount + 1, 3)
  if (item.correctedCount >= 3) {
    item.status = 2
    portalApi.markWrongMastered(item.id).catch(() => undefined)
    ElMessage.success('已掌握此题目！')
  }
}

function navigateRetry(direction: number) {
  const list = retrySessionQuestions.value
  if (list.length === 0) return
  const nextIndex = currentRetryIndex.value + direction
  if (nextIndex < 0 || nextIndex >= list.length) {
    ElMessage.info(direction < 0 ? '已是第一题' : '已是最后一题')
    return
  }
  currentRetryIndex.value = nextIndex
  resetRetryAnswerState()
}
</script>

<template>
  <div class="wrong-book-page">
    <!-- 页面标题 -->
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">我的错题本</h1>
            <p class="page-subtitle">记录错题，针对性复习，攻克薄弱点</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>错题本</span>
          </div>
        </div>
      </div>
    </div>

    <div class="container wrong-book-container">
      <!-- 统计卡 + 高频错题 Top3 -->
      <div class="stats-row">
        <div class="stat-card">
          <div class="stat-number stat-total">{{ stats.total }}</div>
          <div class="stat-label">错题总数</div>
        </div>
        <div class="stat-card">
          <div class="stat-number stat-pending">{{ stats.pending }}</div>
          <div class="stat-label">待复习</div>
        </div>
        <div class="stat-card">
          <div class="stat-number stat-mastered">{{ stats.mastered }}</div>
          <div class="stat-label">已掌握</div>
        </div>
        <div class="stat-card">
          <div class="stat-number stat-rate">{{ stats.rate }}%</div>
          <div class="stat-label">掌握率</div>
        </div>
        <div class="stat-card top-hits">
          <div class="stat-label">🔥 高频错题 Top3</div>
          <div v-if="topHits.length === 0" class="top-hit-item">
            <span class="hit-subject" style="color: var(--text-placeholder);">暂无高频错题</span>
          </div>
          <template v-else>
            <div
              v-for="(item, index) in topHits"
              :key="item.id"
              class="top-hit-item top-hit-clickable"
              :title="item.subject"
              @click="redoQuestion(item)"
            >
              <span class="hit-subject">{{ index + 1 }}. {{ truncateText(item.subject, 28) }}</span>
              <span class="hit-count">{{ item.wrongCount }}次</span>
            </div>
          </template>
        </div>
      </div>

      <!-- 模式切换 -->
      <div class="mode-switch-row">
        <div class="segmented-control">
          <button
            type="button"
            class="seg-option"
            :class="{ active: mode === 'browse' }"
            @click="switchMode('browse')"
          >
            浏览模式
          </button>
          <button
            type="button"
            class="seg-option"
            :class="{ active: mode === 'retry' }"
            @click="switchMode('retry')"
          >
            重做模式
          </button>
        </div>
      </div>

      <!-- 浏览模式内容 -->
      <div class="browse-content" :class="{ hidden: mode === 'retry' }">
        <!-- 筛选栏 -->
        <div class="filter-bar">
          <div class="filter-group">
            <button
              v-for="option in statusOptions"
              :key="String(option.value)"
              type="button"
              class="filter-btn"
              :class="{ active: statusFilter === option.value }"
              @click="setStatusFilter(option.value)"
            >
              {{ option.label }}
            </button>
          </div>
          <div class="filter-group filter-controls">
            <select v-model="subjectFilter" class="filter-select" aria-label="学科筛选">
              <option value="全部">全部学科</option>
              <option v-for="subject in subjectOptions" :key="subject" :value="subject">
                {{ subject }}
              </option>
            </select>
            <select v-model="categoryFilter" class="filter-select" aria-label="分类筛选">
              <option value="全部">全部分类</option>
              <option v-for="category in categoryOptions" :key="category" :value="category">
                {{ category }}
              </option>
            </select>
            <select v-model="dateFilter" class="filter-select" aria-label="时间筛选">
              <option value="all">全部时间</option>
              <option value="week">近7天</option>
              <option value="month">近30天</option>
            </select>
            <select v-model="sortBy" class="filter-select" aria-label="排序方式">
              <option value="time">最近答错优先</option>
              <option value="count">错误次数优先</option>
            </select>
            <div class="search-box">
              <span class="search-icon">🔍</span>
              <input v-model="keyword" type="text" placeholder="搜索题目..." />
            </div>
          </div>
        </div>

        <!-- 错题列表 -->
        <div class="wrong-list">
          <div v-if="filteredQuestions.length === 0" class="empty-state">
            <div class="empty-icon">🎉</div>
            <p class="empty-title">暂无错题</p>
            <p class="empty-desc">继续加油，目前没有符合条件的错题记录</p>
          </div>
          <template v-else>
            <div
              v-for="item in pagedQuestions"
              :key="item.id"
              :class="getCardClass(item)"
            >
            <div class="checkbox-wrapper">
              <input
                type="checkbox"
                class="card-checkbox"
                :checked="isSelected(item.id)"
                @change="handleCheckboxChange(item.id, $event)"
              />
            </div>
            <div class="card-body">
              <!-- 进度指示器 -->
              <div class="progress-indicator">
                <span class="wrong-count-badge" :class="getWrongBadgeClass(item.wrongCount)">
                  ❌ {{ item.wrongCount }}次 · {{ getWrongLabel(item.wrongCount) }}
                </span>
                <div class="progress-bar-track">
                  <div
                    class="progress-bar-fill"
                    :class="getProgressFillClass(item)"
                    :style="{ width: `${getProgressPercent(item)}%` }"
                  ></div>
                </div>
                <span class="progress-text">已纠正 {{ getCorrectedCount(item) }}/3 次</span>
              </div>

              <div class="wrong-header">
                <div class="wrong-question">
                  {{ item.status === 2 ? '✅ ' : '' }}{{ item.subject }}
                </div>
                <div class="wrong-meta">
                  <span>📁 {{ item.catalogName }}</span>
                  <span>📅 {{ item.lastWrongTime }}</span>
                  <span class="wrong-count-badge" :class="getWrongBadgeClass(item.wrongCount)">
                    ❌ {{ item.wrongCount }}次
                  </span>
                  <span class="wrong-count-badge badge-success">
                    ✅ 答对 {{ getCorrectedCount(item) }} 次
                  </span>
                </div>
              </div>

              <div class="wrong-answer">
                <div class="answer-label">你的答案</div>
                <div class="answer-content your-answer">{{ item.yourAnswer }}</div>
              </div>
              <div class="wrong-answer">
                <div class="answer-label">正确答案</div>
                <div class="answer-content correct-answer">{{ item.correctAnswer }}</div>
              </div>
              <div v-if="item.analysis" class="wrong-answer analysis-answer">
                <div class="answer-label">解析</div>
                <div class="answer-content analysis-content">💡 {{ item.analysis }}</div>
              </div>

              <div class="wrong-actions">
                <button type="button" class="btn btn-primary btn-sm" @click="redoQuestion(item)">
                  重新做题
                </button>
                <button
                  v-if="item.status !== 2"
                  type="button"
                  class="btn btn-secondary btn-sm"
                  @click="markMastered(item)"
                >
                  标记已掌握
                </button>
                <button
                  type="button"
                  class="btn btn-secondary btn-sm"
                  @click="removeWrong(item)"
                >
                  移除错题
                </button>
              </div>
            </div>
            </div>
          </template>
        </div>

        <!-- 分页 -->
        <div v-if="filteredQuestions.length > 0" class="pagination wrong-pagination">
          <div
            class="pagination-item"
            :class="{ disabled: currentPage === 1 }"
            @click="goToPage(currentPage - 1)"
          >
            ‹
          </div>
          <div
            v-for="page in pageNumbers"
            :key="page"
            class="pagination-item"
            :class="{ active: page === currentPage }"
            @click="goToPage(page)"
          >
            {{ page }}
          </div>
          <div
            class="pagination-item"
            :class="{ disabled: currentPage === totalPages }"
            @click="goToPage(currentPage + 1)"
          >
            ›
          </div>
        </div>
      </div>

      <!-- 重做模式内容 -->
      <div class="retry-content" :class="{ active: mode === 'retry' }">
        <div class="retry-panel active">
          <!-- 没有待复习错题 -->
          <div v-if="retrySessionQuestions.length === 0" class="empty-state retry-empty">
            <div class="empty-icon">🎉</div>
            <p class="empty-title">没有待复习的错题</p>
            <p class="empty-desc">所有错题都已完成复习，真棒！</p>
            <button type="button" class="btn btn-primary mt-20" @click="switchMode('browse')">
              返回浏览
            </button>
          </div>

          <template v-else-if="currentRetryItem">
            <div class="retry-progress-header">
              <div class="retry-progress-label">错题重做练习</div>
              <div class="retry-counter">
                第 {{ currentRetryIndex + 1 }}/{{ retrySessionQuestions.length }} 题
              </div>
            </div>

            <div class="retry-question-subject">{{ currentRetryItem.subject }}</div>

            <!-- 有选项的选择题 -->
            <div v-if="hasRetryOptions" class="retry-options">
              <div
                v-for="(option, index) in currentRetryItem.options"
                :key="option.id"
                class="retry-option"
                :class="getRetryOptionClass(option)"
                @click="selectRetryOption(option)"
              >
                <div class="option-marker">{{ LETTERS[index] || index + 1 }}</div>
                <div class="option-content">{{ option.content }}</div>
                <div class="option-feedback-icon">{{ getRetryOptionIcon(option) }}</div>
              </div>
            </div>

            <!-- 无选项的简答题 -->
            <div v-else class="retry-no-options">
              <p class="retry-no-options-tip">此题暂无可选的答题选项，请自行复习</p>
              <div class="retry-no-options-answer">
                <div class="retry-no-options-label">正确答案：</div>
                <div class="retry-no-options-text">{{ currentRetryItem.correctAnswer }}</div>
              </div>
            </div>

            <!-- 提交后反馈 -->
            <div
              v-if="retrySubmitted && hasRetryOptions"
              class="retry-feedback show"
              :class="retryIsCorrect ? 'feedback-correct' : 'feedback-wrong'"
            >
              <template v-if="retryIsCorrect">
                <div class="feedback-title">✅ 回答正确！</div>
                <div>太棒了，继续加油！</div>
              </template>
              <template v-else>
                <div class="feedback-title">❌ 回答错误</div>
                <div>正确答案：{{ currentRetryItem.correctAnswer }}</div>
              </template>
              <div v-if="currentRetryItem.analysis" class="feedback-analysis">
                💡 {{ currentRetryItem.analysis }}
              </div>
            </div>

            <div class="retry-navigation">
              <button type="button" class="retry-exit-btn" @click="switchMode('browse')">
                退出练习
              </button>
              <div class="retry-nav-buttons">
                <button
                  type="button"
                  class="btn btn-secondary"
                  :disabled="currentRetryIndex <= 0"
                  :style="{ opacity: currentRetryIndex <= 0 ? 0.5 : 1 }"
                  @click="navigateRetry(-1)"
                >
                  上一题
                </button>
                <button
                  v-if="hasRetryOptions && !retrySubmitted"
                  type="button"
                  class="btn btn-primary"
                  @click="submitRetryAnswer"
                >
                  提交答案
                </button>
                <button
                  type="button"
                  class="btn btn-primary"
                  :disabled="currentRetryIndex >= retrySessionQuestions.length - 1"
                  :style="{ opacity: currentRetryIndex >= retrySessionQuestions.length - 1 ? 0.5 : 1 }"
                  @click="navigateRetry(1)"
                >
                  下一题
                </button>
              </div>
            </div>
          </template>
        </div>
      </div>
    </div>

    <!-- 批量操作栏 -->
    <div class="batch-bar" :class="{ show: mode === 'browse' && selectedIds.length > 0 }">
      <div class="batch-info">
        已选择 <span class="batch-count">{{ selectedIds.length }}</span> 项
      </div>
      <div class="batch-actions">
        <button type="button" class="btn btn-success btn-sm" @click="batchMarkMastered">
          批量标记已掌握
        </button>
        <button type="button" class="btn btn-danger btn-sm" @click="batchRemove">
          批量移除
        </button>
        <button type="button" class="btn btn-secondary btn-sm" @click="clearSelection">
          取消选择
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.wrong-book-container {
  padding: 40px 20px;
}

/* ============================
   增强统计数据行
   ============================ */
.stats-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
  margin-bottom: 24px;
}

.stat-card {
  display: block;
  background: white;
  border-radius: var(--radius-lg);
  padding: 20px 16px;
  text-align: center;
  box-shadow: var(--shadow-sm);
  transition: var(--transition);
}

.stat-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

.stat-card .stat-number {
  font-size: 30px;
  font-weight: 700;
  margin-bottom: 4px;
  line-height: 1.2;
}

.stat-card .stat-number.small {
  font-size: 22px;
}

.stat-card .stat-number.stat-total {
  color: var(--primary-color);
}

.stat-card .stat-number.stat-pending {
  color: var(--warning-color);
}

.stat-card .stat-number.stat-mastered {
  color: var(--success-color);
}

.stat-card .stat-number.stat-rate {
  color: #764ba2;
}

.stat-card .stat-label {
  font-size: 13px;
  color: var(--text-secondary);
}

.stat-card.top-hits {
  grid-column: span 1;
  text-align: left;
  padding: 20px;
}

.stat-card.top-hits .stat-number {
  font-size: 15px;
  margin-bottom: 0;
  text-align: left;
}

.stat-card.top-hits .stat-label {
  margin-bottom: 10px;
  font-weight: 600;
  font-size: 13px;
  color: var(--text-primary);
}

.top-hit-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 0;
  font-size: 12px;
  border-bottom: 1px solid var(--border-light);
}

.top-hit-item:last-child {
  border-bottom: none;
}

.top-hit-clickable {
  cursor: pointer;
  border-radius: 4px;
  transition: var(--transition);
}

.top-hit-clickable:hover .hit-subject {
  color: var(--primary-color);
}

.top-hit-item .hit-subject {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-regular);
  margin-right: 8px;
}

.top-hit-item .hit-count {
  flex-shrink: 0;
  background: var(--bg-color);
  padding: 2px 8px;
  border-radius: 10px;
  font-size: 11px;
  color: var(--danger-color);
  font-weight: 600;
}

.mode-switch-row {
  margin-bottom: 24px;
}

/* ============================
   筛选栏增强
   ============================ */
.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
  flex-wrap: wrap;
  gap: 12px;
}

.filter-bar .filter-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.filter-bar .filter-controls {
  justify-content: flex-end;
}

.filter-select {
  padding: 7px 30px 7px 12px;
  font-size: 13px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-round);
  background: white;
  color: var(--text-regular);
  cursor: pointer;
  outline: none;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='6' viewBox='0 0 10 6'%3E%3Cpath fill='%23909399' d='M5 6L0 0h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 10px center;
  transition: var(--transition);
}

.filter-select:hover,
.filter-select:focus {
  border-color: var(--primary-color);
}

.filter-controls .search-box input {
  width: 180px;
  padding-top: 8px;
  padding-bottom: 8px;
  font-size: 13px;
}

/* 分段控制器 (模式切换) */
.segmented-control {
  display: inline-flex;
  background: var(--bg-color);
  border-radius: var(--radius-round);
  padding: 3px;
  border: 1px solid var(--border-color);
}

.segmented-control .seg-option {
  padding: 6px 18px;
  border-radius: var(--radius-round);
  cursor: pointer;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary);
  background: transparent;
  border: none;
  transition: var(--transition);
  white-space: nowrap;
}

.segmented-control .seg-option:hover {
  color: var(--primary-color);
}

.segmented-control .seg-option.active {
  background: white;
  color: var(--primary-color);
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.1);
}

/* ============================
   错题卡片增强
   ============================ */
.wrong-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.wrong-card {
  background: white;
  border-radius: var(--radius-lg);
  padding: 24px;
  box-shadow: var(--shadow-sm);
  border-left: 4px solid var(--danger-color);
  transition: var(--transition);
  position: relative;
}

.wrong-card:hover {
  box-shadow: var(--shadow-md);
}

/* 颜色编码 */
.wrong-card.level-high {
  border-left-color: var(--danger-color);
  background: linear-gradient(to right, rgba(245, 108, 108, 0.03), white 10%);
}

.wrong-card.level-medium {
  border-left-color: var(--warning-color);
  background: linear-gradient(to right, rgba(230, 162, 60, 0.03), white 10%);
}

.wrong-card.level-low {
  border-left-color: var(--success-color);
  background: linear-gradient(to right, rgba(103, 194, 58, 0.03), white 10%);
}

.wrong-card.mastered-card {
  border-left-color: var(--success-color);
  opacity: 0.65;
}

.wrong-card .checkbox-wrapper {
  position: absolute;
  top: 20px;
  left: 16px;
  z-index: 2;
}

.wrong-card .checkbox-wrapper input[type="checkbox"] {
  width: 18px;
  height: 18px;
  cursor: pointer;
  accent-color: var(--primary-color);
}

.wrong-card .card-body {
  padding-left: 30px;
}

.wrong-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 12px;
}

.wrong-question {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-primary);
  line-height: 1.6;
  flex: 1;
}

.wrong-meta {
  display: flex;
  gap: 12px;
  font-size: 13px;
  color: var(--text-secondary);
  flex-shrink: 0;
  margin-left: 16px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.wrong-meta span {
  white-space: nowrap;
}

.wrong-answer {
  padding: 14px 16px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  margin-bottom: 12px;
}

.answer-label {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 6px;
  font-weight: 500;
}

.answer-content {
  font-size: 14px;
  color: var(--text-primary);
  line-height: 1.5;
}

.answer-content.your-answer {
  color: var(--danger-color);
}

.answer-content.correct-answer {
  color: var(--success-color);
}

.analysis-content {
  color: var(--text-regular);
}

.wrong-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

/* 进度指示器 */
.progress-indicator {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
  padding: 10px 14px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  font-size: 13px;
}

.progress-indicator .progress-bar-track {
  flex: 1;
  height: 6px;
  background: var(--border-light);
  border-radius: 3px;
  overflow: hidden;
  max-width: 120px;
}

.progress-indicator .progress-bar-fill {
  height: 100%;
  border-radius: 3px;
  transition: width 0.4s ease;
}

.progress-indicator .progress-bar-fill.fill-low {
  background: var(--danger-color);
}

.progress-indicator .progress-bar-fill.fill-medium {
  background: var(--warning-color);
}

.progress-indicator .progress-bar-fill.fill-high {
  background: var(--success-color);
}

.progress-indicator .progress-text {
  color: var(--text-secondary);
  font-size: 12px;
  white-space: nowrap;
}

.wrong-count-badge {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 2px 8px;
  border-radius: 10px;
  font-size: 11px;
  font-weight: 600;
}

.wrong-count-badge.badge-high {
  background: rgba(245, 108, 108, 0.15);
  color: var(--danger-color);
}

.wrong-count-badge.badge-medium {
  background: rgba(230, 162, 60, 0.15);
  color: var(--warning-color);
}

.wrong-count-badge.badge-low {
  background: rgba(103, 194, 58, 0.15);
  color: var(--success-color);
}

.wrong-count-badge.badge-success {
  background: rgba(103, 194, 58, 0.15);
  color: var(--success-color);
}

/* 空态 */
.empty-state {
  text-align: center;
  padding: 60px 20px;
  color: var(--text-secondary);
}

.empty-icon {
  font-size: 48px;
  margin-bottom: 16px;
}

.empty-title {
  font-size: 16px;
  font-weight: 500;
  margin-bottom: 8px;
}

.empty-desc {
  font-size: 13px;
}

.retry-empty {
  padding: 40px 20px;
}

/* ============================
   重做模式面板
   ============================ */
.retry-panel {
  display: none;
  background: white;
  border-radius: var(--radius-lg);
  padding: 32px;
  box-shadow: var(--shadow-sm);
  margin-bottom: 24px;
}

.retry-panel.active {
  display: block;
  animation: fadeIn 0.3s ease;
}

.retry-progress-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border-light);
}

.retry-progress-header .retry-progress-label {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
}

.retry-progress-header .retry-counter {
  font-size: 13px;
  color: var(--text-secondary);
  background: var(--bg-color);
  padding: 4px 14px;
  border-radius: var(--radius-round);
}

.retry-question-subject {
  font-size: 17px;
  font-weight: 600;
  color: var(--text-primary);
  line-height: 1.7;
  margin-bottom: 24px;
  padding: 16px 20px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  border-left: 4px solid var(--primary-color);
}

.retry-options {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-bottom: 24px;
}

.retry-option {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 18px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  border: 2px solid transparent;
  cursor: pointer;
  transition: var(--transition);
}

.retry-option:hover {
  border-color: var(--primary-light);
  background: rgba(64, 158, 255, 0.04);
}

.retry-option.selected {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.06);
}

.retry-option.correct {
  border-color: var(--success-color);
  background: rgba(103, 194, 58, 0.08);
}

.retry-option.wrong {
  border-color: var(--danger-color);
  background: rgba(245, 108, 108, 0.08);
}

.retry-option .option-marker {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  border: 2px solid var(--border-color);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  flex-shrink: 0;
  transition: var(--transition);
}

.retry-option.selected .option-marker {
  border-color: var(--primary-color);
  background: var(--primary-color);
  color: white;
}

.retry-option.correct .option-marker {
  border-color: var(--success-color);
  background: var(--success-color);
  color: white;
}

.retry-option.wrong .option-marker {
  border-color: var(--danger-color);
  background: var(--danger-color);
  color: white;
}

.retry-option .option-content {
  flex: 1;
  font-size: 14px;
  color: var(--text-primary);
  line-height: 1.5;
}

.retry-option .option-feedback-icon {
  font-size: 16px;
  flex-shrink: 0;
}

.retry-option.correct .option-feedback-icon {
  color: var(--success-color);
}

.retry-option.wrong .option-feedback-icon {
  color: var(--danger-color);
}

.retry-no-options {
  text-align: center;
  padding: 20px;
  color: var(--text-secondary);
  margin-bottom: 24px;
}

.retry-no-options-tip {
  margin-bottom: 16px;
}

.retry-no-options-answer {
  background: var(--bg-color);
  padding: 16px;
  border-radius: var(--radius-md);
  text-align: left;
}

.retry-no-options-label {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 6px;
}

.retry-no-options-text {
  font-size: 14px;
  color: var(--success-color);
  font-weight: 500;
}

.retry-feedback {
  padding: 16px 20px;
  border-radius: var(--radius-md);
  margin-bottom: 20px;
  font-size: 14px;
  line-height: 1.5;
  display: none;
}

.retry-feedback.show {
  display: block;
  animation: fadeIn 0.3s ease;
}

.retry-feedback.feedback-correct {
  background: rgba(103, 194, 58, 0.1);
  border: 1px solid rgba(103, 194, 58, 0.3);
  color: #529b2e;
}

.retry-feedback.feedback-wrong {
  background: rgba(245, 108, 108, 0.1);
  border: 1px solid rgba(245, 108, 108, 0.3);
  color: #c45656;
}

.retry-feedback .feedback-title {
  font-weight: 600;
  margin-bottom: 6px;
}

.retry-feedback .feedback-analysis {
  margin-top: 6px;
  padding-top: 8px;
  border-top: 1px solid rgba(0, 0, 0, 0.06);
  font-size: 13px;
  color: var(--text-secondary);
}

.retry-navigation {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.retry-nav-buttons {
  display: flex;
  gap: 10px;
}

.retry-exit-btn {
  color: var(--text-secondary);
  background: transparent;
  border: 1px solid var(--border-color);
  padding: 8px 16px;
  font-size: 13px;
  border-radius: var(--radius-md);
  cursor: pointer;
  transition: var(--transition);
}

.retry-exit-btn:hover {
  color: var(--primary-color);
  border-color: var(--primary-color);
}

/* ============================
   批量操作栏
   ============================ */
.batch-bar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: white;
  box-shadow: 0 -4px 16px rgba(0, 0, 0, 0.12);
  padding: 16px 24px;
  display: none;
  align-items: center;
  justify-content: space-between;
  z-index: 999;
  transform: translateY(100%);
  transition: transform 0.3s ease;
}

.batch-bar.show {
  display: flex;
  transform: translateY(0);
  animation: slideUp 0.3s ease;
}

.batch-bar .batch-info {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 14px;
  color: var(--text-primary);
}

.batch-bar .batch-info .batch-count {
  font-weight: 600;
  color: var(--primary-color);
}

.batch-bar .batch-actions {
  display: flex;
  gap: 10px;
}

@keyframes fadeIn {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}

@keyframes slideUp {
  from { transform: translateY(100%); }
  to { transform: translateY(0); }
}

/* ============================
   浏览/重做模式内容切换
   ============================ */
.browse-content {
  display: block;
}

.browse-content.hidden {
  display: none;
}

.retry-content {
  display: none;
}

.retry-content.active {
  display: block;
  animation: fadeIn 0.3s ease;
}

.wrong-pagination {
  margin-top: 32px;
}

.pagination-item.disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.pagination-item.disabled:hover {
  color: inherit;
  border-color: var(--border-color);
}

/* ============================
   响应式
   ============================ */
@media (max-width: 1024px) {
  .stats-row {
    grid-template-columns: repeat(3, 1fr);
  }

  .stat-card.top-hits {
    grid-column: span 3;
  }
}

@media (max-width: 768px) {
  .stats-row {
    grid-template-columns: repeat(2, 1fr);
  }

  .stat-card.top-hits {
    grid-column: span 2;
  }

  .filter-bar {
    flex-direction: column;
    align-items: stretch;
  }

  .filter-bar .filter-group {
    justify-content: center;
  }

  .filter-bar .filter-controls {
    justify-content: center;
  }

  .filter-controls .search-box input {
    width: 100%;
  }

  .wrong-header {
    flex-direction: column;
    gap: 8px;
  }

  .wrong-meta {
    margin-left: 0;
    justify-content: flex-start;
  }

  .wrong-card {
    padding: 16px;
  }

  .wrong-card .card-body {
    padding-left: 0;
    margin-top: 10px;
  }

  .wrong-card .checkbox-wrapper {
    position: relative;
    top: auto;
    left: auto;
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 4px;
  }

  .retry-panel {
    padding: 20px 16px;
  }

  .retry-navigation {
    flex-direction: column;
    align-items: stretch;
  }

  .retry-nav-buttons {
    justify-content: center;
  }

  .batch-bar {
    flex-direction: column;
    gap: 12px;
    padding: 12px 16px;
  }

  .batch-bar .batch-actions {
    width: 100%;
    justify-content: stretch;
  }

  .batch-bar .batch-actions .btn {
    flex: 1;
  }
}

@media (max-width: 480px) {
  .stats-row {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }

  .stat-card {
    padding: 14px 10px;
  }

  .stat-card .stat-number {
    font-size: 24px;
  }

  .stat-card.top-hits {
    grid-column: span 2;
  }

  .retry-questions-progress {
    flex-direction: column;
    gap: 8px;
    text-align: center;
  }
}
</style>
