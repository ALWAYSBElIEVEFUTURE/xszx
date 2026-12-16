<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useUserStore } from '@/store/user'
import {
  PortalData,
  findCatalogById,
  getCatalogsBySubjectId,
  getQuestionsByCatalogId,
  getSubjectById,
  isPublishedQuestionStatus
} from '@/store/portalData'

type QuestionType = 'single' | 'multiple' | 'judge' | 'short'
type QuestionDifficulty = 'easy' | 'medium' | 'hard'
interface QuestionItem {
  id: number
  subject: string
  type: QuestionType
  difficulty: QuestionDifficulty
  catalogId: string
  catalogName: string
  tags: string[]
  options: Array<{ id: string; content: string; correct: boolean }>
  analysis: string
  status: string
  doneCount: number
  accuracy: number
}

interface CatalogItem {
  id: string
  name: string
  count: number
  icon: string
}

interface SubjectItem {
  id: string
  name: string
  icon: string
  description?: string
  sort?: number
  catalogs?: CatalogItem[]
}

const PAGE_SIZE = 8

const TYPE_LABEL: Record<QuestionType, string> = {
  single: '单选',
  multiple: '多选',
  judge: '判断',
  short: '简答'
}

const DIFFICULTY_LABEL: Record<QuestionDifficulty, string> = {
  easy: '简单',
  medium: '中等',
  hard: '困难'
}

const DIFFICULTY_CLASS: Record<QuestionDifficulty, string> = {
  easy: 'difficulty-easy',
  medium: 'difficulty-medium',
  hard: 'difficulty-hard'
}

const typeOptions: Array<{ value: 'all' | QuestionType; label: string }> = [
  { value: 'all', label: '全部' },
  { value: 'single', label: '单选' },
  { value: 'multiple', label: '多选' },
  { value: 'judge', label: '判断' },
  { value: 'short', label: '简答' }
]

const difficultyOptions: Array<{ value: QuestionDifficulty; label: string }> = [
  { value: 'easy', label: '简单' },
  { value: 'medium', label: '中等' },
  { value: 'hard', label: '困难' }
]

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const allSubjects = PortalData.subjects as unknown as SubjectItem[]
const sortedSubjects = allSubjects.slice().sort((a, b) => (a.sort || 0) - (b.sort || 0))

function findSubject(id: string): SubjectItem | null {
  return (getSubjectById(id) as unknown as SubjectItem | null) || null
}

function findCatalog(catalogId: string): { catalog: CatalogItem; subject: SubjectItem } | null {
  return (findCatalogById(catalogId) as unknown as { catalog: CatalogItem; subject: SubjectItem } | null) || null
}

function getQueryString(value: unknown): string {
  if (Array.isArray(value)) return typeof value[0] === 'string' ? value[0] : ''
  return typeof value === 'string' ? value : ''
}

// 支持从首页热门阶段等入口携带 ?catalog= / ?subject= 进入对应视图
const initialCatalogQuery = getQueryString(route.query.catalog)
const initialCatalog = initialCatalogQuery ? findCatalog(initialCatalogQuery) : null
const initialSubjectQuery = getQueryString(route.query.subject)
const initialSubject = initialSubjectQuery ? findSubject(initialSubjectQuery) : null
const defaultSubjectId = sortedSubjects[0]?.id || ''

const currentSubjectId = ref(
  initialCatalog ? initialCatalog.subject.id : (initialSubject ? initialSubject.id : defaultSubjectId)
)
const currentCatalogId = ref<string | null>(initialCatalog ? initialCatalog.catalog.id : null)
const currentView = ref<'stage' | 'question'>(initialCatalog ? 'question' : 'stage')

const activeType = ref<'all' | QuestionType>('all')
const activeDifficulty = ref<'' | QuestionDifficulty>('')
const keyword = ref('')
const page = ref(1)

const currentSubject = computed<SubjectItem | null>(() => findSubject(currentSubjectId.value))

const catalogs = computed<CatalogItem[]>(() => {
  return (getCatalogsBySubjectId(currentSubjectId.value) as unknown as CatalogItem[]) || []
})

const catalogInfo = computed(() => {
  return currentCatalogId.value ? findCatalog(currentCatalogId.value) : null
})

const catalogQuestions = computed<QuestionItem[]>(() => {
  if (!currentCatalogId.value) return []
  // 学员端题库仅展示审核通过并已上架的题目
  return getQuestionsByCatalogId(currentCatalogId.value).filter(question =>
    isPublishedQuestionStatus(question.status)
  )
})

const filteredQuestions = computed<QuestionItem[]>(() => {
  const kw = keyword.value.trim().toLowerCase()
  return catalogQuestions.value.filter(question => {
    if (activeType.value !== 'all' && question.type !== activeType.value) return false
    if (activeDifficulty.value && question.difficulty !== activeDifficulty.value) return false
    if (kw) {
      const haystack = [question.subject, question.catalogName, ...question.tags].join(' ').toLowerCase()
      if (!haystack.includes(kw)) return false
    }
    return true
  })
})

const totalPages = computed(() => Math.max(1, Math.ceil(filteredQuestions.value.length / PAGE_SIZE)))

const paginatedQuestions = computed<QuestionItem[]>(() => {
  const start = (page.value - 1) * PAGE_SIZE
  return filteredQuestions.value.slice(start, start + PAGE_SIZE)
})

type PagerItem = number | 'prev-ellipsis' | 'next-ellipsis'

function buildPager(current: number, total: number): PagerItem[] {
  if (total <= 7) {
    return Array.from({ length: total }, (_, index) => index + 1)
  }
  const pages: PagerItem[] = [1]
  if (current > 4) pages.push('prev-ellipsis')
  const start = Math.max(2, current - 1)
  const end = Math.min(total - 1, current + 1)
  for (let index = start; index <= end; index++) pages.push(index)
  if (current < total - 3) pages.push('next-ellipsis')
  pages.push(total)
  return pages
}

const pagerItems = computed<PagerItem[]>(() => buildPager(page.value, totalPages.value))

watch([activeType, activeDifficulty, keyword], () => {
  page.value = 1
})

watch(totalPages, total => {
  if (page.value > total) page.value = total
})

// 同一页面内路由参数变化（如重复跳转到 ?catalog=xxx）时同步视图
watch(
  () => route.query.catalog,
  value => {
    const catalogId = getQueryString(value)
    if (!catalogId) return
    const found = findCatalog(catalogId)
    if (!found) return
    currentSubjectId.value = found.subject.id
    currentCatalogId.value = found.catalog.id
    activeType.value = 'all'
    activeDifficulty.value = ''
    keyword.value = ''
    page.value = 1
    currentView.value = 'question'
  }
)

watch(
  () => route.query.subject,
  value => {
    if (route.query.catalog) return
    const subjectId = getQueryString(value)
    if (!subjectId) return
    if (findSubject(subjectId)) selectSubject(subjectId)
  }
)

function resetFilters() {
  activeType.value = 'all'
  activeDifficulty.value = ''
  keyword.value = ''
  page.value = 1
}

function showView(view: 'stage' | 'question') {
  currentView.value = view
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function selectSubject(subjectId: string) {
  currentSubjectId.value = subjectId
  currentCatalogId.value = null
  resetFilters()
  showView('stage')
}

function viewCatalogQuestions(catalogId: string) {
  currentCatalogId.value = catalogId
  resetFilters()
  showView('question')
}

function backToStages() {
  currentCatalogId.value = null
  showView('stage')
}

function toggleDifficulty(difficulty: QuestionDifficulty) {
  activeDifficulty.value = activeDifficulty.value === difficulty ? '' : difficulty
}

function goPage(target: number) {
  if (target < 1 || target > totalPages.value || target === page.value) return
  page.value = target
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function typeLabel(type: QuestionType): string {
  return TYPE_LABEL[type] || type
}

function difficultyLabel(difficulty: QuestionDifficulty): string {
  return DIFFICULTY_LABEL[difficulty] || difficulty
}

function difficultyClass(difficulty: QuestionDifficulty): string {
  return DIFFICULTY_CLASS[difficulty] || ''
}

function escapeHtml(value: string): string {
  const map: Record<string, string> = {
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  }
  return String(value).replace(/[&<>"']/g, char => map[char] || char)
}

function requireLogin(message: string, redirectPath: string) {
  ElMessageBox.confirm(message, '请先登录', {
    confirmButtonText: '去登录',
    cancelButtonText: '暂不登录',
    type: 'info'
  })
    .then(() => {
      router.push({ path: '/login', query: { redirect: redirectPath } })
    })
    .catch(() => {})
}

// 查看题目解析：登录用户可查看答案与解析，游客提示先登录
function viewQuestion(question: QuestionItem) {
  if (!userStore.isLoggedIn) {
    requireLogin('登录后即可查看题目答案与解析，是否前往登录？', route.fullPath)
    return
  }

  const correctAnswers = question.options
    .filter(option => option.correct)
    .map(option => `${String(option.id).toUpperCase()}. ${escapeHtml(option.content)}`)

  const parts: string[] = []
  if (correctAnswers.length > 0) {
    parts.push(`<p style="margin-bottom: 10px;"><strong>正确答案：</strong>${correctAnswers.join('；')}</p>`)
  }
  parts.push(`<p style="margin-bottom: 0;"><strong>解析：</strong>${escapeHtml(question.analysis || '暂无解析')}</p>`)

  const html = `<div style="line-height: 1.8; font-size: 14px; color: #606266;">
    <p style="margin-bottom: 12px; color: #303133; font-weight: 600;">${escapeHtml(question.subject)}</p>
    ${parts.join('')}
  </div>`

  ElMessageBox.alert(html, '题目解析', {
    confirmButtonText: '我知道了',
    dangerouslyUseHTMLString: true
  }).catch(() => {})
}

// 开始练习：携带阶段参数进入练习页（与原型 startPractice 一致）
function startPractice(catalogId: string) {
  const targetPath = `/practice?catalog=${encodeURIComponent(catalogId)}`
  if (!userStore.isLoggedIn) {
    requireLogin('登录后即可开始练习，是否前往登录？', targetPath)
    return
  }
  router.push({ path: '/practice', query: { catalog: catalogId } })
}

// 练习单题：携带题目参数进入练习页（与原型 practiceQuestion 一致）
function practiceQuestion(question: QuestionItem) {
  const targetPath = `/practice?q=${question.id}`
  if (!userStore.isLoggedIn) {
    requireLogin('登录后即可开始练习，是否前往登录？', targetPath)
    return
  }
  router.push({ path: '/practice', query: { q: String(question.id) } })
}
</script>

<template>
  <div class="questions-page">
    <!-- 页面标题 -->
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">题库中心</h1>
            <p class="page-subtitle">海量精选面试题，助你轻松备战</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>题库</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 内容区域 -->
    <div class="container">
      <div class="layout-sidebar">
        <!-- 侧边栏：学科菜单 -->
        <aside class="sidebar">
          <div class="sidebar-card">
            <h3 class="sidebar-title">学科</h3>
            <div class="sidebar-menu">
              <div
                v-for="subject in sortedSubjects"
                :key="subject.id"
                class="sidebar-menu-item"
                :class="{ active: subject.id === currentSubjectId }"
                @click="selectSubject(subject.id)"
              >
                <span class="icon">{{ subject.icon }}</span>
                <span>{{ subject.name }}</span>
                <span class="count">{{ (subject.catalogs || []).length }}</span>
              </div>
            </div>
          </div>
        </aside>

        <!-- 主区域 -->
        <div class="main-area">
          <!-- 视图一：学科下的阶段列表 -->
          <div v-show="currentView === 'stage'">
            <div class="view-header">
              <div class="view-head-left">
                <span class="view-icon">{{ currentSubject?.icon || '' }}</span>
                <div>
                  <div class="view-title">{{ currentSubject?.name || '' }}</div>
                  <div class="view-subtitle">{{ currentSubject?.description || '' }}</div>
                </div>
              </div>
              <span class="view-count">共 {{ catalogs.length }} 个阶段</span>
            </div>

            <div class="stage-list">
              <div v-if="catalogs.length === 0" class="empty-state">
                <div class="empty-icon">📭</div>
                <div class="empty-text">该学科暂无阶段，题目正在录入中</div>
              </div>
              <template v-else>
                <div v-for="cat in catalogs" :key="cat.id" class="stage-item">
                  <div class="stage-info">
                    <span class="stage-icon">{{ cat.icon }}</span>
                    <div>
                      <div class="stage-name">{{ cat.name }}</div>
                      <div class="stage-count">共 {{ cat.count }} 题</div>
                    </div>
                  </div>
                  <div class="stage-actions">
                    <button class="btn btn-secondary btn-sm" type="button" @click="viewCatalogQuestions(cat.id)">
                      查看题目
                    </button>
                    <button class="btn btn-primary btn-sm" type="button" @click="startPractice(cat.id)">
                      开始练习
                    </button>
                  </div>
                </div>
              </template>
            </div>
          </div>

          <!-- 视图二：阶段下的题目列表 -->
          <div v-show="currentView === 'question'">
            <div class="catalog-bar">
              <button class="back-btn" type="button" @click="backToStages">‹ 返回阶段列表</button>
              <span class="catalog-path">
                {{ catalogInfo?.subject.name || '' }} / <strong>{{ catalogInfo?.catalog.name || '' }}</strong>
              </span>
            </div>

            <!-- 工具栏 -->
            <div class="toolbar">
              <div class="toolbar-left">
                <div class="filter-group">
                  <button
                    v-for="option in typeOptions"
                    :key="option.value"
                    class="filter-btn"
                    :class="{ active: activeType === option.value }"
                    type="button"
                    @click="activeType = option.value"
                  >
                    {{ option.label }}
                  </button>
                </div>
              </div>
              <div class="toolbar-right">
                <div class="filter-group">
                  <button
                    v-for="option in difficultyOptions"
                    :key="option.value"
                    class="filter-btn"
                    :class="{ active: activeDifficulty === option.value }"
                    type="button"
                    @click="toggleDifficulty(option.value)"
                  >
                    {{ option.label }}
                  </button>
                </div>
                <div class="search-box">
                  <span class="search-icon">🔍</span>
                  <input v-model="keyword" type="text" placeholder="搜索题目关键词..." />
                </div>
              </div>
            </div>

            <!-- 题目列表 -->
            <div class="question-list">
              <div v-if="filteredQuestions.length === 0" class="empty-state">
                <div class="empty-icon">{{ catalogQuestions.length === 0 ? '📝' : '🔍' }}</div>
                <div class="empty-text">
                  {{
                    catalogQuestions.length === 0
                      ? '该阶段暂无题目，题目正在录入中'
                      : '没有找到符合条件的题目，试试调整筛选条件或搜索关键词'
                  }}
                </div>
              </div>
              <template v-else>
                <div v-for="(q, index) in paginatedQuestions" :key="q.id" class="question-card">
                  <div class="question-header">
                    <div>
                      <div class="question-number">第 {{ (page - 1) * PAGE_SIZE + index + 1 }} 题</div>
                      <div class="question-subject">{{ q.subject }}</div>
                    </div>
                    <div class="question-badges">
                      <span class="badge badge-primary">{{ typeLabel(q.type) }}</span>
                      <span class="badge" :class="difficultyClass(q.difficulty)">{{ difficultyLabel(q.difficulty) }}</span>
                    </div>
                  </div>
                  <div class="question-meta">
                    <div class="meta-item">
                      <span class="icon">📁</span>
                      <span>{{ q.catalogName }}</span>
                    </div>
                    <div class="meta-item">
                      <span class="icon">👥</span>
                      <span>{{ q.doneCount }}人做过</span>
                    </div>
                    <div class="meta-item">
                      <span class="icon">✓</span>
                      <span>正确率 {{ q.accuracy }}%</span>
                    </div>
                    <div class="question-tags">
                      <span v-for="tag in q.tags" :key="tag" class="tag">{{ tag }}</span>
                    </div>
                  </div>
                  <div class="question-actions">
                    <button class="btn btn-secondary btn-sm" type="button" @click="viewQuestion(q)">查看解析</button>
                    <button class="btn btn-primary btn-sm" type="button" @click="practiceQuestion(q)">开始练习</button>
                  </div>
                </div>
              </template>
            </div>

            <!-- 分页 -->
            <div class="pagination-wrapper">
              <div class="pagination-info">
                共 <span>{{ filteredQuestions.length }}</span> 道题目
              </div>
              <div class="pagination">
                <div
                  class="pagination-item"
                  :class="{ disabled: page <= 1 }"
                  @click="goPage(page - 1)"
                >‹</div>
                <template v-for="(item, index) in pagerItems" :key="index">
                  <span v-if="typeof item === 'string'" class="pagination-ellipsis">…</span>
                  <div
                    v-else
                    class="pagination-item"
                    :class="{ active: item === page }"
                    @click="goPage(item)"
                  >{{ item }}</div>
                </template>
                <div
                  class="pagination-item"
                  :class="{ disabled: page >= totalPages }"
                  @click="goPage(page + 1)"
                >›</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
/* 学科信息头 */
.view-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 20px 24px;
  margin-bottom: 16px;
}

.view-head-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.view-icon {
  width: 48px;
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  flex-shrink: 0;
}

.view-title {
  font-size: 17px;
  font-weight: 600;
  color: var(--text-primary);
}

.view-subtitle {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 4px;
  line-height: 1.5;
}

.view-count {
  font-size: 13px;
  color: var(--text-secondary);
  flex-shrink: 0;
}

/* 阶段列表 */
.stage-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.stage-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 18px 24px;
  transition: var(--transition);
}

.stage-item:hover {
  box-shadow: var(--shadow-md);
}

.stage-info {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.stage-icon {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  flex-shrink: 0;
}

.stage-name {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-primary);
}

.stage-count {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 4px;
}

.stage-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

/* 空态 */
.empty-state {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 64px 24px;
  text-align: center;
}

.empty-icon {
  font-size: 40px;
  margin-bottom: 12px;
}

.empty-text {
  font-size: 14px;
  color: var(--text-secondary);
}

/* 题目视图返回条 */
.catalog-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.back-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 8px 14px;
  font-size: 14px;
  color: var(--text-regular);
  background: white;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-sm);
  cursor: pointer;
  transition: var(--transition);
}

.back-btn:hover {
  color: var(--primary-color);
  border-color: var(--primary-color);
}

.catalog-path {
  font-size: 14px;
  color: var(--text-secondary);
}

.catalog-path strong {
  color: var(--text-primary);
  font-weight: 500;
}

/* 题目列表 */
.question-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.question-card {
  background: white;
  border-radius: var(--radius-lg);
  padding: 24px;
  box-shadow: var(--shadow-sm);
  transition: var(--transition);
  cursor: pointer;
}

.question-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

.question-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.question-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 12px;
}

.question-number {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 8px;
}

.question-subject {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-primary);
  line-height: 1.6;
}

.question-badges {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
  margin-left: 16px;
}

.question-meta {
  display: flex;
  align-items: center;
  gap: 20px;
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid var(--border-light);
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-secondary);
}

.meta-item .icon {
  font-size: 16px;
}

.question-tags {
  display: flex;
  gap: 8px;
  margin-left: auto;
}

.tag {
  padding: 4px 10px;
  background: var(--bg-color);
  border-radius: var(--radius-round);
  font-size: 12px;
  color: var(--text-secondary);
}

/* 分页 */
.pagination-wrapper {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 24px;
}

.pagination-info {
  font-size: 14px;
  color: var(--text-secondary);
}

.pagination-item.disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.pagination-item.disabled:hover {
  color: inherit;
  border-color: var(--border-color);
}

.pagination-ellipsis {
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 24px;
  height: 36px;
  color: var(--text-secondary);
}

/* 工具栏搜索框在小屏下的适配 */
@media (max-width: 1024px) {
  .toolbar-right {
    flex-wrap: wrap;
  }
}

@media (max-width: 768px) {
  .view-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .stage-item {
    flex-direction: column;
    align-items: stretch;
  }

  .stage-actions {
    justify-content: flex-end;
  }

  .search-box input {
    width: 100%;
  }

  .question-meta {
    flex-wrap: wrap;
    gap: 12px;
  }

  .question-tags {
    margin-left: 0;
    flex-wrap: wrap;
  }

  .pagination-wrapper {
    flex-direction: column;
    gap: 12px;
    align-items: flex-start;
  }
}
</style>
