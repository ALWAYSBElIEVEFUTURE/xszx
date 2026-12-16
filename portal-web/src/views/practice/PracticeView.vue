<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { portalApi } from '@/api/portal'
import {
  PortalData,
  getSubjectById,
  getCatalogsBySubjectId,
  findCatalogById,
  getDifficultyLabel,
  getDifficultyClass,
  getTypeLabel,
  isPublishedQuestionStatus,
  refreshPortalUserData
} from '@/store/portalData'

type QuestionType = 'single' | 'multiple' | 'judge' | 'short'
type PracticeMode = 'sequential' | 'random'
type AnswerValue = number | number[] | string | null
type AnswerStatus = 'correct' | 'wrong' | null

interface PracticeOption {
  id?: string
  content: string
  correct: boolean
}

interface PracticeQuestion {
  id: string
  type: QuestionType
  typeLabel: string
  content: string
  difficulty: string
  catalogId: string
  catalogName: string
  options: PracticeOption[]
  analysis: string
}

interface AiGradingResult {
  score: number
  feedback: string
  keyPoints: string[]
  reference: string
  degraded?: boolean
}

interface PracticeResultItem {
  questionId: string
  type: QuestionType
  isCorrect: boolean
  score: number
  answer: string
  analysis: string
  aiFeedback?: AiGradingResult
  degraded?: boolean
}

interface PracticeSession {
  mode: PracticeMode
  currentIndex: number
  answers: AnswerValue[]
  status: AnswerStatus[]
  aiResults: Array<AiGradingResult | null>
  elapsedSeconds: number
  questions: string[]
  timestamp: number
}

interface RawQuestion {
  id: number | string
  subject?: string
  type?: string
  difficulty?: string | number
  catalogId?: string
  catalogName?: string
  options?: Array<{ id?: string; content?: string; correct?: boolean }>
  analysis?: string
  answer?: string
  status?: string | number
}

interface RawWrongQuestion {
  id: string
  questionId?: string | number
  subject: string
  catalogName?: string
  wrongCount?: number
  lastWrongTime?: string
  yourAnswer?: string
  correctAnswer?: string
  status?: string
  correctedCount?: number
}

interface WrongQuestionRecord {
  id: string
  questionId: string
  subject: string
  catalogName: string
  wrongCount: number
  lastWrongTime: string
  yourAnswer: string
  correctAnswer: string
  status: string
  correctedCount?: number
}

interface ReviewItem {
  question: PracticeQuestion
  userAnswer: AnswerValue
  status: 'correct' | 'wrong' | 'unanswered'
  statusText: string
  score: number
  isCorrect: boolean
  aiFeedback?: AiGradingResult
  analysis: string
}

const OPTION_LETTERS = ['A', 'B', 'C', 'D', 'E', 'F']
const SESSION_KEY = 'practice_session'
const DEFAULT_TITLE = 'AI应用基础练习'

const route = useRoute()
const router = useRouter()

const baseQuestionsList = ref<PracticeQuestion[]>([])

const practiceQuestions = ref<PracticeQuestion[]>([])
const practiceTitle = ref(DEFAULT_TITLE)
const practiceSource = ref('')
const practiceMode = ref<PracticeMode>('sequential')
const started = ref(false)
const showResult = ref(false)
const currentIndex = ref(0)

const answers = ref<AnswerValue[]>([])
const answerStatus = ref<AnswerStatus[]>([])
const aiResults = ref<Array<AiGradingResult | null>>([])
const grading = ref<boolean[]>([])
const practiceResults = ref<PracticeResultItem[]>([])

const elapsedSeconds = ref(0)
const shortAnswerDraft = ref('')

const modePickerVisible = ref(false)
const continueToastVisible = ref(false)
const showShortcuts = ref(false)
const showAnalysisCard = ref(false)

const shortcutsPanelRef = ref<HTMLDivElement | null>(null)
const keyboardHelpBtnRef = ref<HTMLButtonElement | null>(null)

let timerId: number | null = null
const gradingTimers = new Map<number, number>()

const currentQuestion = computed<PracticeQuestion | null>(() => {
  return practiceQuestions.value[currentIndex.value] ?? null
})

const currentOptions = computed<PracticeOption[]>(() => currentQuestion.value?.options ?? [])
const isCurrentShort = computed(() => currentQuestion.value?.type === 'short')
const isLastQuestion = computed(() => {
  if (!practiceQuestions.value.length) return false
  return currentIndex.value === practiceQuestions.value.length - 1
})
const isShortSubmitted = computed(() => {
  return isCurrentShort.value && answers.value[currentIndex.value] !== null
})
const currentAiResult = computed<AiGradingResult | null>(() => {
  return aiResults.value[currentIndex.value] ?? null
})
const isCurrentShortGrading = computed(() => {
  return isCurrentShort.value && grading.value[currentIndex.value] === true
})
const showAnalysisButtonVisible = computed(() => {
  return !isCurrentShort.value || isShortSubmitted.value
})

const progressText = computed(() => {
  const total = practiceQuestions.value.length
  if (!total) return '0/0'
  return `${currentIndex.value + 1}/${total}`
})
const progressPercent = computed(() => {
  const total = practiceQuestions.value.length
  if (!total) return 0
  return ((currentIndex.value + 1) / total) * 100
})

const timerText = computed(() => formatSeconds(elapsedSeconds.value))

const analysisState = computed(() => {
  const q = currentQuestion.value
  if (!q) {
    return { cls: 'wrong', icon: '—', text: '未作答', correctAnswer: '—', explanation: '' }
  }
  const ans = answers.value[currentIndex.value] ?? null
  const labels = getCorrectLabels(q).join('、') || '—'
  const hasAnswer = ans !== null && !(Array.isArray(ans) && ans.length === 0)
  if (!hasAnswer) {
    return { cls: 'wrong', icon: '—', text: '未作答', correctAnswer: labels, explanation: q.analysis || '暂无解析' }
  }
  const ok = isAnswerCorrect(q, ans)
  return {
    cls: ok ? 'correct' : 'wrong',
    icon: ok ? '✓' : '✕',
    text: ok ? '回答正确' : '回答错误',
    correctAnswer: labels,
    explanation: q.analysis || '暂无解析'
  }
})

const resultMetaText = computed(() => {
  const modeLabel = practiceMode.value === 'random' ? '随机练习' : '顺序练习'
  return `${practiceTitle.value} · ${modeLabel} · 用时 ${timerText.value}`
})

const resultStats = computed(() => {
  let correct = 0
  let wrong = 0
  let unanswered = 0
  let scoreSum = 0
  const total = practiceResults.value.length
  practiceResults.value.forEach((result, i) => {
    const q = practiceQuestions.value[i]
    const ans = answers.value[i] ?? null
    const isUnanswered = q !== undefined && q.type !== 'short' && (ans === null || (Array.isArray(ans) && ans.length === 0))
    scoreSum += result.score
    if (isUnanswered) {
      unanswered += 1
    } else if (result.isCorrect) {
      correct += 1
    } else {
      wrong += 1
    }
  })
  return {
    total,
    correct,
    wrong,
    unanswered,
    accuracy: total ? Math.round((correct / total) * 100) : 0,
    avgScore: total ? (scoreSum / total).toFixed(1) : '0.0'
  }
})

const reviewItems = computed<ReviewItem[]>(() => {
  return practiceQuestions.value.map((q, i) => {
    const result = practiceResults.value[i]
    const userAnswer = answers.value[i] ?? null
    const isUnanswered = q.type !== 'short' && (userAnswer === null || (Array.isArray(userAnswer) && userAnswer.length === 0))
    const isCorrect = result?.isCorrect ?? false
    const status: ReviewItem['status'] = isUnanswered ? 'unanswered' : isCorrect ? 'correct' : 'wrong'
    return {
      question: q,
      userAnswer,
      status,
      statusText: status === 'correct' ? '回答正确' : status === 'wrong' ? '回答错误' : '未作答',
      score: result?.score ?? 0,
      isCorrect,
      aiFeedback: result?.aiFeedback,
      analysis: result?.analysis ?? q.analysis
    }
  })
})

// ==============================
// 工具函数
// ==============================
function firstQueryValue(value: unknown): string {
  if (Array.isArray(value)) {
    const first = value.length ? value[0] : null
    return first === null || first === undefined ? '' : String(first)
  }
  return value === null || value === undefined ? '' : String(value)
}

function parseQueryMode(raw: unknown): PracticeMode | null {
  const value = firstQueryValue(raw)
  if (value === 'random' || value === '2') return 'random'
  if (value === 'sequential' || value === 'seq' || value === '1') return 'sequential'
  return null
}

function parseIdList(raw: unknown): string[] {
  if (Array.isArray(raw)) {
    const result: string[] = []
    raw.forEach(item => {
      result.push(...parseIdList(item))
    })
    return result
  }
  const value = firstQueryValue(raw)
  if (!value) return []
  return value.split(/[,，、\s]+/).map(item => item.trim()).filter(Boolean)
}

function normalizeQuestionType(value: unknown): QuestionType {
  return value === 'multiple' || value === 'judge' || value === 'short' ? value : 'single'
}

function optionLetter(index: number): string {
  return OPTION_LETTERS[index] || String(index + 1)
}

function practiceDifficultyLabel(value: string): string {
  if (value === '1') return '简单'
  if (value === '2') return '中等'
  if (value === '3') return '困难'
  return String(getDifficultyLabel(value) ?? value)
}

function practiceDifficultyClass(value: string): string {
  const mapped = value === '1' ? 'easy' : value === '2' ? 'medium' : value === '3' ? 'hard' : value
  return getDifficultyClass(mapped) || ''
}

function formatSeconds(seconds: number): string {
  const safe = Math.max(0, Math.floor(seconds))
  const hrs = String(Math.floor(safe / 3600)).padStart(2, '0')
  const mins = String(Math.floor((safe % 3600) / 60)).padStart(2, '0')
  const secs = String(safe % 60).padStart(2, '0')
  return `${hrs}:${mins}:${secs}`
}

function formatToday(): string {
  const d = new Date()
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function shuffleArray<T>(list: T[]): T[] {
  const arr = list.slice()
  for (let i = arr.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1))
    ;[arr[i], arr[j]] = [arr[j], arr[i]]
  }
  return arr
}

function toPracticeQuestion(raw: RawQuestion): PracticeQuestion {
  const type = normalizeQuestionType(raw.type)
  let options: PracticeOption[] = Array.isArray(raw.options)
    ? raw.options.map(opt => ({
        id: opt.id === undefined || opt.id === null ? undefined : String(opt.id),
        content: String(opt.content ?? ''),
        correct: Boolean(opt.correct)
      }))
    : []

  if (type === 'judge' && options.length === 0) {
    const answerText = String(raw.answer ?? '').trim()
    options = [
      { id: 'a', content: '正确', correct: answerText === '正确' },
      { id: 'b', content: '错误', correct: answerText === '错误' }
    ]
  }

  return {
    id: String(raw.id),
    type,
    typeLabel: `${getTypeLabel(type)}题`,
    content: String(raw.subject ?? ''),
    difficulty: raw.difficulty === undefined || raw.difficulty === null ? 'medium' : String(raw.difficulty),
    catalogId: raw.catalogId ? String(raw.catalogId) : '',
    catalogName: raw.catalogName ? String(raw.catalogName) : '',
    options,
    analysis: String(raw.analysis ?? '')
  }
}

function getCorrectIndices(q: PracticeQuestion): number[] {
  const indices: number[] = []
  q.options.forEach((opt, idx) => {
    if (opt.correct) indices.push(idx)
  })
  return indices
}

function getCorrectLabels(q: PracticeQuestion): string[] {
  return getCorrectIndices(q).map(optionLetter)
}

function isAnswerCorrect(q: PracticeQuestion, ans: AnswerValue): boolean {
  if (q.type === 'short') return false
  const correctIndices = getCorrectIndices(q)
  if (q.type === 'multiple') {
    if (!Array.isArray(ans)) return false
    const selected = Array.from(new Set(ans)).sort((a, b) => a - b)
    if (selected.length !== correctIndices.length) return false
    return correctIndices.every(idx => selected.includes(idx))
  }
  if (typeof ans !== 'number') return false
  return q.options[ans]?.correct === true
}

function isIndexSelected(q: PracticeQuestion, ans: AnswerValue, idx: number): boolean {
  if (ans === null || ans === undefined) return false
  if (q.type === 'multiple') {
    return Array.isArray(ans) && ans.includes(idx)
  }
  return ans === idx
}

function formatCorrectAnswerFull(q: PracticeQuestion): string {
  if (q.type === 'short') return q.analysis || '暂无参考答案'
  const indices = getCorrectIndices(q)
  if (!indices.length) return '—'
  return indices.map(idx => `${optionLetter(idx)}. ${q.options[idx]?.content ?? ''}`).join('；')
}

// P-P02 results[].answer 口径：单选标识 / 多选标识集合 / 判断与简答原文
function getResultAnswerValue(q: PracticeQuestion): string {
  if (q.type === 'short') return q.analysis || '暂无参考答案'
  if (q.type === 'judge') {
    const correctIdx = getCorrectIndices(q)[0]
    return correctIdx === undefined ? '' : String(q.options[correctIdx]?.content ?? '')
  }
  return getCorrectLabels(q).join(',')
}

function formatUserAnswer(q: PracticeQuestion, ans: AnswerValue): string {
  if (ans === null || ans === undefined) return '未作答'
  if (q.type === 'short') return typeof ans === 'string' && ans.trim() ? ans : '未作答'
  if (q.type === 'multiple') {
    const arr = Array.isArray(ans) ? Array.from(new Set(ans)).sort((a, b) => a - b) : []
    if (!arr.length) return '未作答'
    return arr.map(idx => `${optionLetter(idx)}. ${q.options[idx]?.content ?? ''}`).join('；')
  }
  if (typeof ans === 'number') {
    return `${optionLetter(ans)}. ${q.options[ans]?.content ?? ''}`
  }
  return '未作答'
}

function aiBadgeClass(score: number): string {
  if (score >= 8) return 'high'
  if (score >= 6) return 'medium'
  return 'low'
}

function scoreBadgeClass(score: number): string {
  if (score >= 8) return 'high'
  if (score >= 6) return 'medium'
  return 'low'
}

function buildAIGradingResult(q: PracticeQuestion): AiGradingResult {
  const score = Math.floor(Math.random() * 5) + 5
  const level = score >= 8 ? 'high' : score >= 6 ? 'medium' : 'low'
  const feedbacks: Record<string, string[]> = {
    high: ['回答得很好！思路清晰，关键点覆盖全面。', '非常棒的答案，逻辑严谨，表述准确。'],
    medium: ['回答基本正确，但可以补充更多细节。', '核心要点提到了，但深度可以进一步加强。'],
    low: ['回答不够完整，建议加强相关知识点的学习。', '部分内容有偏差，建议参考正确答案进行复习。']
  }
  const list = feedbacks[level]
  return {
    score,
    feedback: list[Math.floor(Math.random() * list.length)],
    keyPoints: generateKeyPoints(q),
    reference: q.analysis || '暂无参考答案'
  }
}

function generateKeyPoints(q: PracticeQuestion): string[] {
  const topicPoints: Record<string, string[]> = {
    IoC: ['控制反转思想', '依赖注入方式', 'Spring容器管理'],
    CAP: ['一致性(C)', '可用性(A)', '分区容错性(P)', '三者权衡'],
    TCP: ['三次握手过程', 'SYN/SYN-ACK/ACK', '状态转换'],
    Spring: ['IoC容器', 'Bean生命周期', '依赖注入'],
    Redis: ['单线程模型', '多线程IO', '线程安全']
  }
  for (const [key, points] of Object.entries(topicPoints)) {
    if (q.content.includes(key)) return points
  }
  return ['理解核心概念', '掌握基本原理', '能够举例说明']
}

// ==============================
// 题目加载与查询参数
// ==============================
function buildWrongRedoQuestions(rawList: RawQuestion[]): PracticeQuestion[] {
  const wrongList = (PortalData.wrongQuestions || []) as unknown as RawWrongQuestion[]
  const idFilter = Array.from(new Set([
    ...parseIdList(route.query.ids),
    ...parseIdList(route.query.wrongIds),
    ...parseIdList(route.query.wrongId)
  ]))
  let pending = idFilter.length
    ? wrongList.filter(item => idFilter.includes(String(item.id)) || idFilter.includes(String(item.questionId)))
    : wrongList.filter(item => item.status === 'pending' || !item.status)
  const result: PracticeQuestion[] = []
  const usedIds = new Set<string>()
  pending.forEach(wrong => {
    const rawQ = rawList.find(q => q.subject === wrong.subject)
    if (rawQ) {
      const pq = toPracticeQuestion(rawQ)
      if (!usedIds.has(pq.id)) {
        usedIds.add(pq.id)
        result.push(pq)
      }
      return
    }
    const fallbackId = String(wrong.questionId || wrong.id)
    if (usedIds.has(fallbackId)) return
    usedIds.add(fallbackId)
    result.push({
      id: fallbackId,
      type: 'short',
      typeLabel: `${getTypeLabel('short')}题`,
      content: wrong.subject,
      difficulty: 'medium',
      catalogId: '',
      catalogName: wrong.catalogName || '错题本',
      options: [],
      analysis: wrong.correctAnswer || ''
    })
  })
  return result
}

function loadQuestions(): void {
  // 仅使用审核通过并已上架的题目进行练习
  const rawList = (((PortalData.questions || []) as unknown) as RawQuestion[])
    .filter(item => isPublishedQuestionStatus(item.status))
  let list = rawList.map(toPracticeQuestion)
  let title = DEFAULT_TITLE

  const query = route.query
  const source = firstQueryValue(query.source)
  const rawMode = firstQueryValue(query.mode)
  const isWrongRedo =
    source === 'wrong_redo' ||
    source === 'wrong' ||
    rawMode === 'wrong' ||
    Boolean(firstQueryValue(query.wrongId)) ||
    (Boolean(firstQueryValue(query.ids)) && source !== 'question')
  const questionParam = isWrongRedo
    ? ''
    : firstQueryValue(query.questionId) ||
      firstQueryValue(query.q) ||
      (source === 'question' ? firstQueryValue(query.id) : '')
  const stageParam =
    firstQueryValue(query.stageId) ||
    firstQueryValue(query.stage) ||
    firstQueryValue(query.catalog) ||
    firstQueryValue(query.catalogId)
  const subjectParam = firstQueryValue(query.subjectId) || firstQueryValue(query.subject)

  practiceSource.value = isWrongRedo ? 'wrong_redo' : source

  if (isWrongRedo) {
    title = '错题重做'
    list = buildWrongRedoQuestions(rawList)
  } else if (questionParam) {
    const found = list.find(item => item.id === questionParam)
    list = found ? [found] : []
    title = found && found.catalogName ? `${found.catalogName}练习` : '单题练习'
  } else if (stageParam) {
    const catalogInfo = findCatalogById(stageParam)
    if (catalogInfo && catalogInfo.catalog) {
      const catId = String(catalogInfo.catalog.id)
      const catName = String(catalogInfo.catalog.name)
      title = `${catName}练习`
      const byId = list.filter(item => item.catalogId === catId)
      list = byId.length ? byId : list.filter(item => item.catalogName === catName)
    } else {
      const byId = list.filter(item => item.catalogId === stageParam)
      const matched = byId.length ? byId : list.filter(item => item.catalogName === stageParam)
      if (matched.length) {
        list = matched
        title = `${stageParam}练习`
      }
    }
  } else if (subjectParam) {
    const subjectById = getSubjectById(subjectParam) as { id: string; name: string } | null
    let subjectRecord: { id: string; name: string } | null = subjectById
      ? { id: String(subjectById.id), name: String(subjectById.name) }
      : null
    if (!subjectRecord) {
      const subjects = (PortalData.subjects || []) as unknown as Array<{ id: string; name: string }>
      const matchedSubject = subjects.find(item => item.name === subjectParam)
      if (matchedSubject) subjectRecord = { id: String(matchedSubject.id), name: String(matchedSubject.name) }
    }
    if (subjectRecord) {
      title = subjectRecord.name
      const catalogs = (getCatalogsBySubjectId(subjectRecord.id) || []) as unknown as Array<{ id: string; name: string }>
      const catalogIds = new Set(catalogs.map(item => String(item.id)))
      const catalogNames = new Set(catalogs.map(item => String(item.name)))
      const filtered = list.filter(item => {
        return (item.catalogId && catalogIds.has(item.catalogId)) || (item.catalogName && catalogNames.has(item.catalogName))
      })
      if (filtered.length) list = filtered
    }
  }

  const countValue = firstQueryValue(query.count)
  const countNumber = Number(countValue)
  if (countValue && Number.isFinite(countNumber) && countNumber > 0) {
    list = list.slice(0, Math.min(50, Math.floor(countNumber)))
  } else if (!isWrongRedo && !questionParam && !stageParam && !subjectParam) {
    list = list.slice(0, 10)
  }

  practiceTitle.value = title
  baseQuestionsList.value.splice(0, baseQuestionsList.value.length, ...list)
  practiceQuestions.value = list.slice()
}

// ==============================
// 作答状态
// ==============================
function resetAnswerState(): void {
  const len = practiceQuestions.value.length
  answers.value = new Array<AnswerValue>(len).fill(null)
  answerStatus.value = new Array<AnswerStatus>(len).fill(null)
  aiResults.value = new Array<AiGradingResult | null>(len).fill(null)
  grading.value = new Array<boolean>(len).fill(false)
}

function loadDraftForCurrent(): void {
  const q = currentQuestion.value
  const ans = answers.value[currentIndex.value] ?? null
  shortAnswerDraft.value = q && q.type === 'short' && typeof ans === 'string' ? ans : ''
}

function clearGradingTimers(): void {
  gradingTimers.forEach(id => window.clearTimeout(id))
  gradingTimers.clear()
  grading.value = grading.value.map(() => false)
}

function startTimer(): void {
  stopTimer()
  timerId = window.setInterval(() => {
    elapsedSeconds.value += 1
  }, 1000)
}

function stopTimer(): void {
  if (timerId !== null) {
    window.clearInterval(timerId)
    timerId = null
  }
}

// ==============================
// Session 断点续练
// ==============================
function clearSession(): void {
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch {
    // 忽略存储异常
  }
}

function saveSession(): void {
  const hasAnswer = answers.value.some(item => item !== null)
  if (!hasAnswer) return
  const session: PracticeSession = {
    mode: practiceMode.value,
    currentIndex: currentIndex.value,
    answers: answers.value.slice(),
    status: answerStatus.value.slice(),
    aiResults: aiResults.value.slice(),
    elapsedSeconds: elapsedSeconds.value,
    questions: practiceQuestions.value.map(item => item.id),
    timestamp: Date.now()
  }
  try {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
  } catch {
    // 忽略存储异常
  }
}

function normalizeSessionArray<T>(value: unknown, length: number, fallback: T): T[] {
  return Array.from({ length }, (_, index) => {
    if (Array.isArray(value) && index < value.length && value[index] !== undefined) {
      return value[index] as T
    }
    return fallback
  })
}

function loadSession(): PracticeSession | null {
  let raw: string | null = null
  try {
    raw = sessionStorage.getItem(SESSION_KEY)
  } catch {
    return null
  }
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw) as Partial<PracticeSession>
    if (!Array.isArray(parsed.questions) || parsed.questions.length !== baseQuestionsList.value.length) {
      return null
    }
    const questionIds = parsed.questions.map(item => String(item))
    const ordered = questionIds.map(id => baseQuestionsList.value.find(q => q.id === id))
    if (ordered.some(q => !q)) return null

    const len = baseQuestionsList.value.length
    const restoredAnswers = normalizeSessionArray<AnswerValue>(parsed.answers, len, null)
    const restoredStatus = normalizeSessionArray<AnswerStatus>(parsed.status, len, null)
    const restoredAi = normalizeSessionArray<AiGradingResult | null>(parsed.aiResults, len, null)

    // 异常数据兜底：简答题已有作答文本但缺少 AI 结果（如评分中被刷新），允许重新作答
    ordered.forEach((q, index) => {
      if (q && q.type === 'short' && restoredAnswers[index] !== null && !restoredAi[index]) {
        restoredAnswers[index] = null
      }
    })

    return {
      mode: parsed.mode === 'random' ? 'random' : 'sequential',
      currentIndex: typeof parsed.currentIndex === 'number' ? parsed.currentIndex : 0,
      answers: restoredAnswers,
      status: restoredStatus,
      aiResults: restoredAi,
      elapsedSeconds: typeof parsed.elapsedSeconds === 'number' ? parsed.elapsedSeconds : 0,
      questions: questionIds,
      timestamp: typeof parsed.timestamp === 'number' ? parsed.timestamp : Date.now()
    }
  } catch {
    return null
  }
}

// ==============================
// 开始 / 继续 / 重练
// ==============================
function openPracticeEntry(): void {
  started.value = false
  showAnalysisCard.value = false
  modePickerVisible.value = true
}

function closeModePicker(): void {
  modePickerVisible.value = false
}

function cancelPractice(): void {
  closeModePicker()
  router.push('/questions')
}

function startPractice(mode: PracticeMode): void {
  if (!baseQuestionsList.value.length) {
    ElMessage.warning('暂无可练习的题目')
    openPracticeEntry()
    return
  }
  practiceMode.value = mode
  closeModePicker()
  continueToastVisible.value = false
  clearSession()
  clearGradingTimers()
  practiceQuestions.value = mode === 'random' ? shuffleArray(baseQuestionsList.value) : baseQuestionsList.value.slice()
  currentIndex.value = 0
  resetAnswerState()
  showAnalysisCard.value = false
  showShortcuts.value = false
  shortAnswerDraft.value = ''
  elapsedSeconds.value = 0
  started.value = true
  loadDraftForCurrent()
  startTimer()
}

function continueLastSession(): void {
  const session = loadSession()
  if (!session) {
    ElMessage.info('未找到练习记录')
    continueToastVisible.value = false
    return
  }
  const ordered = session.questions
    .map(id => baseQuestionsList.value.find(q => q.id === id))
    .filter((q): q is PracticeQuestion => Boolean(q))
  if (!ordered.length) {
    ElMessage.info('未找到练习记录')
    continueToastVisible.value = false
    return
  }
  clearGradingTimers()
  practiceQuestions.value = ordered
  practiceMode.value = session.mode
  answers.value = session.answers
  answerStatus.value = session.status
  aiResults.value = session.aiResults
  grading.value = new Array<boolean>(ordered.length).fill(false)
  currentIndex.value = Math.min(Math.max(0, session.currentIndex), ordered.length - 1)
  elapsedSeconds.value = session.elapsedSeconds
  continueToastVisible.value = false
  modePickerVisible.value = false
  showAnalysisCard.value = false
  showResult.value = false
  started.value = true
  loadDraftForCurrent()
  if (currentQuestion.value && currentQuestion.value.type !== 'short' && answerStatus.value[currentIndex.value] !== null) {
    showAnalysisCard.value = true
  }
  ElMessage.success('已恢复练习进度')
  startTimer()
}

function restartSession(): void {
  continueToastVisible.value = false
  clearSession()
  clearGradingTimers()
  stopTimer()
  elapsedSeconds.value = 0
  practiceQuestions.value = baseQuestionsList.value.slice()
  currentIndex.value = 0
  resetAnswerState()
  shortAnswerDraft.value = ''
  showResult.value = false
  ElMessage.info('已重新开始')
  openPracticeEntry()
}

function restartPractice(): void {
  restartSession()
}

// ==============================
// 题目渲染与作答
// ==============================
function goToQuestion(index: number): void {
  if (index < 0 || index >= practiceQuestions.value.length) return
  const changed = index !== currentIndex.value
  currentIndex.value = index
  showAnalysisCard.value = false
  if (changed) loadDraftForCurrent()
  const q = currentQuestion.value
  if (q && q.type !== 'short' && answerStatus.value[index] !== null) {
    showAnalysisCard.value = true
  }
  saveSession()
}

function optionStateClass(idx: number): string {
  const q = currentQuestion.value
  if (!q || q.type === 'short') return ''
  const status = answerStatus.value[currentIndex.value] ?? null
  const revealed = status !== null || showAnalysisCard.value
  const selected = isIndexSelected(q, answers.value[currentIndex.value] ?? null, idx)
  if (revealed) {
    if (q.options[idx]?.correct) return 'correct'
    if (selected && status !== null) return 'wrong'
    return ''
  }
  return selected ? 'selected' : ''
}

function reviewOptionClass(q: PracticeQuestion, ans: AnswerValue, idx: number): string {
  if (!q.options[idx]) return ''
  if (q.options[idx].correct) return 'correct'
  if (ans === null || ans === undefined) return ''
  const selected = q.type === 'multiple'
    ? Array.isArray(ans) && ans.includes(idx)
    : ans === idx
  return selected ? 'wrong' : ''
}

function selectOption(idx: number): void {
  if (!started.value || showResult.value) return
  const q = currentQuestion.value
  if (!q || q.type === 'short') return
  if (answerStatus.value[currentIndex.value] !== null) return

  const index = currentIndex.value
  if (q.type === 'multiple') {
    const current = Array.isArray(answers.value[index]) ? [...(answers.value[index] as number[])] : []
    const pos = current.indexOf(idx)
    if (pos >= 0) {
      current.splice(pos, 1)
    } else {
      current.push(idx)
    }
    current.sort((a, b) => a - b)
    answers.value[index] = current.length ? current : null
  } else {
    answers.value[index] = idx
  }
  // 未批改状态下重新选择时，收起此前「查看解析」展开的答案解析
  showAnalysisCard.value = false
  saveSession()
}

function submitShortAnswer(): void {
  const q = currentQuestion.value
  if (!q || q.type !== 'short') return
  const text = shortAnswerDraft.value.trim()
  if (!text) {
    ElMessage.warning('请输入你的回答')
    return
  }
  const index = currentIndex.value
  if (answers.value[index] !== null) return
  answers.value[index] = text
  grading.value[index] = true
  showAnalysisCard.value = false

  const timer = window.setTimeout(() => {
    gradingTimers.delete(index)
    grading.value[index] = false
    const result = buildAIGradingResult(q)
    aiResults.value[index] = result
    answerStatus.value[index] = result.score >= 6 ? 'correct' : 'wrong'
    saveSession()
  }, 2000)
  gradingTimers.set(index, timer)
}

function showAnalysis(): void {
  const q = currentQuestion.value
  if (!q) return
  if (q.type === 'short') {
    if (!isShortSubmitted.value) {
      ElMessage.warning('请先提交答案')
      return
    }
    const index = currentIndex.value
    if (grading.value[index]) return
    if (!aiResults.value[index]) {
      const result = buildAIGradingResult(q)
      aiResults.value[index] = result
      answerStatus.value[index] = result.score >= 6 ? 'correct' : 'wrong'
      saveSession()
    }
    return
  }

  showAnalysisCard.value = true
  const index = currentIndex.value
  const ans = answers.value[index] ?? null
  if (ans !== null && !(Array.isArray(ans) && ans.length === 0)) {
    answerStatus.value[index] = isAnswerCorrect(q, ans) ? 'correct' : 'wrong'
    saveSession()
  }
}

function prevQuestion(): void {
  if (currentIndex.value > 0) {
    goToQuestion(currentIndex.value - 1)
  }
}

function nextQuestion(): void {
  if (!started.value || showResult.value) return
  const q = currentQuestion.value
  if (!q) return
  if (q.type === 'short' && !isShortSubmitted.value) {
    ElMessage.warning('请先提交答案')
    return
  }
  if (currentIndex.value < practiceQuestions.value.length - 1) {
    goToQuestion(currentIndex.value + 1)
  } else {
    submitPractice()
  }
}

function navItemClass(index: number): Record<string, boolean> {
  const q = practiceQuestions.value[index]
  const status = answerStatus.value[index] ?? null
  const isShortWithAnswer = q !== undefined && q.type === 'short' && answers.value[index] !== null && status !== 'wrong'
  return {
    active: index === currentIndex.value,
    answered: status === 'correct' || (status === null && isShortWithAnswer),
    wrong: status === 'wrong'
  }
}

// ==============================
// 提交与结果页
// ==============================
function submitPractice(): void {
  if (!started.value || showResult.value) return

  const unfinishedShortIndex = practiceQuestions.value.findIndex((q, i) => q.type === 'short' && answers.value[i] === null)
  if (unfinishedShortIndex >= 0) {
    ElMessage.warning('还有简答题未作答，请完成所有题目')
    goToQuestion(unfinishedShortIndex)
    return
  }

  const unanswered = answers.value.filter((item, i) => {
    const q = practiceQuestions.value[i]
    if (!q || q.type === 'short') return false
    return item === null || (Array.isArray(item) && item.length === 0)
  }).length
  const message = unanswered > 0 ? `还有${unanswered}道题未完成，确定要结束练习吗？` : '确定要结束练习吗？'

  ElMessageBox.confirm(message, '确认操作', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(() => {
      void finalizePractice()
    })
    .catch(() => {
      // 取消结束练习
    })
}

function buildSubmitAnswer(q: PracticeQuestion, ans: AnswerValue): string | string[] | null {
  if (ans === null || ans === undefined) return null
  if (q.type === 'short') return typeof ans === 'string' ? ans : null
  if (q.type === 'judge') {
    if (typeof ans !== 'number') return null
    return q.options[ans]?.content || (ans === 0 ? '正确' : '错误')
  }
  if (q.type === 'multiple') {
    if (!Array.isArray(ans)) return []
    return ans
      .map(idx => String(q.options[idx]?.id ?? '').toUpperCase())
      .filter(Boolean)
  }
  if (typeof ans !== 'number') return null
  return String(q.options[ans]?.id ?? '').toUpperCase()
}

async function finalizePractice(): Promise<void> {
  stopTimer()
  clearGradingTimers()
  clearSession()

  const results: PracticeResultItem[] = []
  practiceQuestions.value.forEach((q, index) => {
    const ans = answers.value[index] ?? null
    if (q.type === 'short') {
      let ai = aiResults.value[index] ?? null
      if (!ai) {
        if (typeof ans === 'string' && ans.trim()) {
          ai = buildAIGradingResult(q)
        } else {
          ai = {
            score: 0,
            feedback: '未作答，未能获得分数。',
            keyPoints: [],
            reference: q.analysis || '暂无参考答案'
          }
        }
        aiResults.value[index] = ai
      }
      const isCorrect = ai.score >= 6
      answerStatus.value[index] = isCorrect ? 'correct' : 'wrong'
      results.push({
        questionId: q.id,
        type: q.type,
        isCorrect,
        score: ai.score,
        answer: getResultAnswerValue(q),
        analysis: q.analysis || '',
        aiFeedback: ai,
        ...(ai.degraded ? { degraded: true } : {})
      })
      return
    }

    const hasAnswer = ans !== null && !(Array.isArray(ans) && ans.length === 0)
    const isCorrect = hasAnswer ? isAnswerCorrect(q, ans) : false
    answerStatus.value[index] = hasAnswer ? (isCorrect ? 'correct' : 'wrong') : null
    results.push({
      questionId: q.id,
      type: q.type,
      isCorrect,
      score: isCorrect ? 10 : 0,
      answer: getResultAnswerValue(q),
      analysis: q.analysis || ''
    })
  })

  // 提交到后端判分并写入练习记录与错题本
  try {
    const payloadAnswers = practiceQuestions.value
      .map((q, index) => {
        const ans = answers.value[index] ?? null
        const value = buildSubmitAnswer(q, ans)
        if (value === null || (Array.isArray(value) && value.length === 0)) return null
        return {
          questionId: Number(q.id),
          answer: value,
          durationSeconds: Math.max(0, Math.floor(elapsedSeconds.value / Math.max(1, practiceQuestions.value.length)))
        }
      })
      .filter((item): item is NonNullable<typeof item> => item !== null)
    if (payloadAnswers.length > 0) {
      const response = await portalApi.submitPractice(
        `practice_${Date.now()}`,
        payloadAnswers,
        practiceMode.value === 'random' ? 2 : 1
      )
      const byId = new Map<string, Record<string, any>>()
      for (const item of response.results || []) {
        byId.set(String(item.questionId), item)
      }
      results.forEach((result, index) => {
        const server = byId.get(String(result.questionId))
        if (!server) return
        result.isCorrect = Boolean(server.isCorrect)
        result.score = Number(server.score ?? result.score)
        if (server.answer) result.answer = String(server.answer)
        if (server.analysis) result.analysis = String(server.analysis)
        if (server.aiFeedback) {
          result.aiFeedback = server.aiFeedback as AiGradingResult
          aiResults.value[index] = server.aiFeedback as AiGradingResult
        }
        answerStatus.value[index] = result.isCorrect ? 'correct' : 'wrong'
      })
      await refreshPortalUserData().catch(() => undefined)
    }
  } catch {
    // 提交失败仍展示本地判分结果，错误提示由请求拦截器处理
  }

  practiceResults.value = results
  showShortcuts.value = false
  showAnalysisCard.value = false
  ElMessage.success('练习已结束！')
  showResult.value = true
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function markWrongCorrected(wrongList: WrongQuestionRecord[], q: PracticeQuestion): void {
  const record = wrongList.find(item => String(item.questionId) === q.id || item.subject === q.content)
  if (!record || record.status !== 'pending') return
  record.correctedCount = (record.correctedCount || 0) + 1
  if (record.correctedCount >= 3) {
    record.status = 'mastered'
  }
}

function upsertWrongRecord(
  wrongList: WrongQuestionRecord[],
  q: PracticeQuestion,
  ans: AnswerValue,
  correctAnswer: string,
  today: string
): void {
  let record = wrongList.find(item => String(item.questionId) === q.id || item.subject === q.content)
  const yourAnswer = formatUserAnswer(q, ans)
  if (record) {
    record.wrongCount = (record.wrongCount || 0) + 1
    record.lastWrongTime = today
    record.yourAnswer = yourAnswer
    record.correctAnswer = correctAnswer
    record.status = 'pending'
    record.correctedCount = 0
    return
  }
  wrongList.push({
    id: `w${Date.now()}_${Math.floor(Math.random() * 1000)}`,
    questionId: q.id,
    subject: q.content,
    catalogName: q.catalogName || '综合练习',
    wrongCount: 1,
    lastWrongTime: today,
    yourAnswer,
    correctAnswer,
    status: 'pending',
    correctedCount: 0
  })
}

function updateWrongBook(results: PracticeResultItem[]): void {
  const wrongList = (PortalData.wrongQuestions || []) as unknown as WrongQuestionRecord[]
  const today = formatToday()
  results.forEach((result, index) => {
    const q = practiceQuestions.value[index]
    if (!q) return
    const ans = answers.value[index] ?? null
    const correctAnswerText = formatCorrectAnswerFull(q)
    if (q.type === 'short') {
      if (result.isCorrect) {
        if (practiceSource.value === 'wrong_redo') markWrongCorrected(wrongList, q)
      } else {
        upsertWrongRecord(wrongList, q, ans, correctAnswerText, today)
      }
      return
    }
    const hasAnswer = ans !== null && !(Array.isArray(ans) && ans.length === 0)
    if (!hasAnswer) return
    if (!result.isCorrect) {
      upsertWrongRecord(wrongList, q, ans, correctAnswerText, today)
    } else if (practiceSource.value === 'wrong_redo') {
      markWrongCorrected(wrongList, q)
    }
  })
}

function goQuestions(): void {
  router.push('/questions')
}

function goWrongBook(): void {
  router.push('/wrong-book')
}

// ==============================
// 键盘快捷键
// ==============================
function toggleShortcuts(): void {
  showShortcuts.value = !showShortcuts.value
}

function handleKeydown(e: KeyboardEvent): void {
  if (showResult.value) return
  const activeEl = document.activeElement as HTMLElement | null
  const tagName = activeEl?.tagName
  const inTextarea = tagName === 'TEXTAREA' || tagName === 'INPUT' || activeEl?.isContentEditable === true

  if (e.key === '?') {
    if (!inTextarea) toggleShortcuts()
    return
  }

  if (e.key === 'Escape') {
    showShortcuts.value = false
    if (modePickerVisible.value) {
      cancelPractice()
    }
    return
  }

  if (!started.value || showResult.value) return

  if (e.key === 'ArrowLeft') {
    e.preventDefault()
    prevQuestion()
  } else if (e.key === 'ArrowRight') {
    e.preventDefault()
    nextQuestion()
  } else if (e.key === 'Enter') {
    if (!inTextarea) {
      e.preventDefault()
      const q = currentQuestion.value
      if (!q) return
      if (q.type === 'short' && !isShortSubmitted.value) {
        submitShortAnswer()
      } else {
        nextQuestion()
      }
    }
  }
}

function handleDocumentClick(e: MouseEvent): void {
  if (!showShortcuts.value) return
  const target = e.target as Node | null
  if (!target) return
  if (shortcutsPanelRef.value?.contains(target)) return
  if (keyboardHelpBtnRef.value?.contains(target)) return
  showShortcuts.value = false
}

onMounted(() => {
  loadQuestions()
  resetAnswerState()

  window.addEventListener('keydown', handleKeydown)
  document.addEventListener('click', handleDocumentClick)

  const session = loadSession()
  const rawMode = firstQueryValue(route.query.mode)
  const autoMode: PracticeMode | null = rawMode === 'wrong' ? 'sequential' : parseQueryMode(route.query.mode)
  const wantContinue = firstQueryValue(route.query.continue) === 'true'

  if (autoMode) {
    startPractice(autoMode)
    return
  }

  if (wantContinue && session) {
    continueLastSession()
    return
  }
  if (wantContinue && !session) {
    ElMessage.info('未找到未完成的练习记录')
  }

  if (session) {
    continueToastVisible.value = true
  }
  openPracticeEntry()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown)
  document.removeEventListener('click', handleDocumentClick)
  stopTimer()
  clearGradingTimers()
})
</script>

<template>
  <div class="practice-page">
  <!-- 练习结果页 -->
  <div v-if="showResult" class="result-page">
    <div class="result-summary-card">
      <div class="result-summary-icon">🎉</div>
      <h1>练习完成</h1>
      <p class="result-meta">{{ resultMetaText }}</p>

      <div class="result-stats">
        <div class="result-stat">
          <div class="result-stat-value primary">{{ resultStats.accuracy }}%</div>
          <div class="result-stat-label">正确率</div>
        </div>
        <div class="result-stat">
          <div class="result-stat-value">{{ resultStats.avgScore }}</div>
          <div class="result-stat-label">平均得分（满分10）</div>
        </div>
        <div class="result-stat">
          <div class="result-stat-value success">{{ resultStats.correct }}</div>
          <div class="result-stat-label">答对</div>
        </div>
        <div class="result-stat">
          <div class="result-stat-value danger">{{ resultStats.wrong }}</div>
          <div class="result-stat-label">答错</div>
        </div>
        <div class="result-stat">
          <div class="result-stat-value muted">{{ resultStats.unanswered }}</div>
          <div class="result-stat-label">未作答</div>
        </div>
        <div class="result-stat">
          <div class="result-stat-value">{{ timerText }}</div>
          <div class="result-stat-label">用时</div>
        </div>
      </div>

      <div class="result-actions">
        <button class="btn btn-secondary" type="button" @click="goQuestions">返回题库</button>
        <button class="btn btn-secondary" type="button" @click="goWrongBook">查看错题本</button>
        <button class="btn btn-primary" type="button" @click="restartPractice">重新练习</button>
      </div>
    </div>

    <div class="result-review">
      <div class="result-review-header">
        <h2>答案解析</h2>
        <span class="result-review-sub">共 {{ practiceQuestions.length }} 题 · 答错的题目已自动收录到错题本</span>
      </div>

      <div
        v-for="(item, idx) in reviewItems"
        :key="item.question.id + '-' + idx"
        class="review-card"
        :class="'review-' + item.status"
      >
        <div class="review-card-header">
          <div class="review-card-title">
            <span class="review-number">{{ idx + 1 }}</span>
            <span class="badge badge-primary">{{ item.question.typeLabel }}</span>
            <span v-if="item.question.difficulty" class="badge" :class="practiceDifficultyClass(item.question.difficulty)">
              {{ practiceDifficultyLabel(item.question.difficulty) }}
            </span>
          </div>
          <div class="review-card-status">
            <span class="result-score-badge" :class="scoreBadgeClass(item.score)">得分 {{ item.score }}/10</span>
            <span class="analysis-result" :class="item.status === 'unanswered' ? 'wrong' : item.status">
              <span>{{ item.status === 'correct' ? '✓' : item.status === 'unanswered' ? '—' : '✕' }}</span>
              <span>{{ item.statusText }}</span>
            </span>
          </div>
        </div>

        <div class="review-card-question">{{ item.question.content }}</div>

        <template v-if="item.question.type !== 'short'">
          <div class="options-list review-options">
            <div
              v-for="(opt, oIdx) in item.question.options"
              :key="opt.id || oIdx"
              class="option-item"
              :class="reviewOptionClass(item.question, item.userAnswer, oIdx)"
            >
              <div class="option-label">{{ optionLetter(oIdx) }}</div>
              <div class="option-content">{{ opt.content }}</div>
            </div>
          </div>
          <div class="review-answer-lines">
            <div class="review-answer-line">
              <span class="label">你的答案：</span>
              <span :class="{ 'text-danger': item.status === 'wrong' }">{{ formatUserAnswer(item.question, item.userAnswer) }}</span>
            </div>
            <div class="review-answer-line">
              <span class="label">正确答案：</span>
              <span class="text-success">{{ formatCorrectAnswerFull(item.question) }}</span>
            </div>
          </div>
          <div class="review-analysis">
            <div class="review-analysis-title">📝 解析</div>
            <div class="review-analysis-content">{{ item.analysis || '暂无解析' }}</div>
          </div>
        </template>

        <template v-else>
          <div class="review-answer-lines">
            <div class="review-answer-line">
              <span class="label">你的回答：</span>
              <span>{{ typeof item.userAnswer === 'string' && item.userAnswer ? item.userAnswer : '未作答' }}</span>
            </div>
          </div>
          <div v-if="item.aiFeedback" class="ai-grading show review-ai-grading">
            <div class="ai-grading-inner">
              <div class="ai-grading-header">
                <div class="ai-grading-icon">🤖</div>
                <span class="ai-grading-title">AI 评分结果</span>
                <div class="ai-grading-badge" :class="aiBadgeClass(item.aiFeedback.score)">{{ item.aiFeedback.score }}/10分</div>
              </div>
              <div class="ai-grading-section">
                <div class="ai-grading-section-title">💬 评语</div>
                <div class="ai-grading-section-content">{{ item.aiFeedback.feedback }}</div>
              </div>
              <div class="ai-grading-section">
                <div class="ai-grading-section-title">🎯 关键点</div>
                <div class="ai-grading-key-points">
                  <span v-for="(kp, kIdx) in item.aiFeedback.keyPoints" :key="kIdx" class="ai-grading-key-point">{{ kp }}</span>
                </div>
              </div>
              <div class="ai-grading-section">
                <div class="ai-grading-section-title">📖 参考答案</div>
                <div class="ai-grading-section-content">{{ item.aiFeedback.reference }}</div>
              </div>
            </div>
          </div>
          <div v-else class="review-analysis">
            <div class="review-analysis-title">📖 参考答案</div>
            <div class="review-analysis-content">{{ item.analysis || '暂无参考答案' }}</div>
          </div>
        </template>
      </div>
    </div>
  </div>

  <!-- 答题主界面 -->
  <div v-else class="practice-container" :class="{ idle: !started }">
    <aside class="practice-sidebar">
      <div class="sidebar-header">
        <div class="back-btn" @click="goQuestions">
          <span>←</span>
          <span>返回题库</span>
        </div>
        <div class="practice-info">
          <h2>{{ practiceTitle }}</h2>
          <div class="practice-progress">
            <div class="progress-bar">
              <div class="progress-fill" :style="{ width: progressPercent + '%' }"></div>
            </div>
            <span>{{ progressText }}</span>
          </div>
        </div>
      </div>

      <div class="sidebar-content">
        <div class="timer">
          <span class="timer-icon">⏱️</span>
          <span class="timer-time">{{ timerText }}</span>
        </div>

        <h4 class="nav-title">答题卡</h4>
        <div class="question-nav">
          <div
            v-for="(q, index) in practiceQuestions"
            :key="q.id + '-' + index"
            class="nav-item"
            :class="navItemClass(index)"
            @click="goToQuestion(index)"
          >
            {{ index + 1 }}
          </div>
        </div>
      </div>

      <div class="sidebar-footer">
        <button class="btn btn-primary submit-btn" type="button" @click="submitPractice">结束练习</button>
      </div>
    </aside>

    <main class="practice-main">
      <div v-show="started" class="question-card">
        <span class="question-type">{{ currentQuestion?.typeLabel || '' }}</span>
        <div class="question-content">{{ currentQuestion?.content || '' }}</div>

        <div v-show="!isCurrentShort" class="options-list">
          <div
            v-for="(opt, idx) in currentOptions"
            :key="opt.id || idx"
            class="option-item"
            :class="optionStateClass(idx)"
            @click="selectOption(idx)"
          >
            <div class="option-label">{{ optionLetter(idx) }}</div>
            <div class="option-content">{{ opt.content }}</div>
          </div>
        </div>

        <div class="short-answer-area" :class="{ show: isCurrentShort }">
          <textarea
            v-model="shortAnswerDraft"
            class="short-answer-textarea"
            placeholder="请输入你的回答..."
            rows="6"
            :disabled="isShortSubmitted"
          ></textarea>
          <button
            v-show="!isShortSubmitted"
            class="btn btn-primary short-answer-submit"
            type="button"
            @click="submitShortAnswer"
          >
            提交答案
          </button>
        </div>

        <div class="ai-loading" :class="{ show: isCurrentShort && isCurrentShortGrading }">
          <div class="ai-loading-spinner"></div>
          <span class="ai-loading-text">AI评分中<span class="ai-loading-dots"></span></span>
        </div>

        <div class="ai-grading" :class="{ show: isCurrentShort && !!currentAiResult }">
          <div class="ai-grading-inner">
            <div class="ai-grading-header">
              <div class="ai-grading-icon">🤖</div>
              <span class="ai-grading-title">AI 评分结果</span>
              <div class="ai-grading-badge" :class="aiBadgeClass(currentAiResult?.score ?? 0)">
                {{ currentAiResult?.score ?? 0 }}/10分
              </div>
            </div>
            <div class="ai-grading-section">
              <div class="ai-grading-section-title">💬 评语</div>
              <div class="ai-grading-section-content">{{ currentAiResult?.feedback || '' }}</div>
            </div>
            <div class="ai-grading-section">
              <div class="ai-grading-section-title">🎯 关键点</div>
              <div class="ai-grading-key-points">
                <span
                  v-for="(kp, kIdx) in currentAiResult?.keyPoints || []"
                  :key="kIdx"
                  class="ai-grading-key-point"
                >
                  {{ kp }}
                </span>
              </div>
            </div>
            <div class="ai-grading-section">
              <div class="ai-grading-section-title">📖 参考答案</div>
              <div class="ai-grading-section-content">{{ currentAiResult?.reference || '' }}</div>
            </div>
          </div>
        </div>
      </div>

      <div class="analysis-card" :class="{ show: started && !isCurrentShort && showAnalysisCard }">
        <div class="analysis-header">
          <div class="analysis-icon">📝</div>
          <span class="analysis-title">答案解析</span>
          <div class="analysis-result" :class="analysisState.cls">
            <span>{{ analysisState.icon }}</span>
            <span>{{ analysisState.text }}</span>
          </div>
        </div>
        <div class="analysis-content">
          <p><strong>正确答案：{{ analysisState.correctAnswer }}</strong></p>
          <p style="margin-top: 12px;">{{ analysisState.explanation }}</p>
        </div>
      </div>

      <div v-show="started" class="practice-footer">
        <div class="practice-footer-left">
          <button class="btn btn-secondary" type="button" :disabled="currentIndex === 0" @click="prevQuestion">
            上一题
          </button>
        </div>
        <div class="practice-footer-right">
          <button
            v-show="showAnalysisButtonVisible"
            class="btn btn-secondary"
            type="button"
            @click="showAnalysis"
          >
            查看解析
          </button>
          <button class="btn btn-primary" type="button" @click="nextQuestion">
            {{ isLastQuestion ? '完成' : '下一题' }}
          </button>
        </div>
      </div>
    </main>
  </div>

  <!-- 练习模式选择弹窗 -->
  <div v-if="!showResult" class="mode-picker-overlay" :class="{ show: modePickerVisible }">
    <div class="mode-picker-modal">
      <div class="mode-picker-header">
        <div class="mode-picker-title">选择练习模式</div>
        <div class="mode-picker-subtitle">共 <strong>{{ baseQuestionsList.length }}</strong> 道题</div>
        <button class="mode-picker-close" type="button" title="取消，返回题库" @click="cancelPractice">✕</button>
      </div>
      <div class="mode-picker-body">
        <button class="mode-card" type="button" @click="startPractice('sequential')">
          <span class="mode-card-icon">📝</span>
          <span class="mode-card-name">顺序练习</span>
          <span class="mode-card-desc">按题库顺序逐题作答</span>
        </button>
        <button class="mode-card" type="button" @click="startPractice('random')">
          <span class="mode-card-icon">🔀</span>
          <span class="mode-card-name">随机练习</span>
          <span class="mode-card-desc">打乱题目顺序作答</span>
        </button>
      </div>
    </div>
  </div>

  <!-- 继续练习提示 -->
  <div v-if="!showResult" class="continue-toast" :class="{ show: continueToastVisible }">
    <span class="continue-toast-icon">📌</span>
    <span class="continue-toast-text">检测到未完成的练习，是否继续？</span>
    <div class="continue-toast-actions">
      <button class="btn btn-primary btn-sm" type="button" @click="continueLastSession">继续</button>
      <button class="btn btn-secondary btn-sm" type="button" @click="restartSession">重新开始</button>
    </div>
  </div>

  <!-- 键盘快捷键按钮 -->
  <div v-if="!showResult" class="keyboard-help">
    <div ref="shortcutsPanelRef" class="keyboard-shortcuts-panel" :class="{ show: showShortcuts }">
      <div class="keyboard-shortcuts-title">⌨️ 键盘快捷键</div>
      <div class="keyboard-shortcut-row">
        <span class="keyboard-shortcut-keys">
          <span class="keyboard-shortcut-key">←</span>
        </span>
        <span class="keyboard-shortcut-desc">上一题</span>
      </div>
      <div class="keyboard-shortcut-row">
        <span class="keyboard-shortcut-keys">
          <span class="keyboard-shortcut-key">→</span>
        </span>
        <span class="keyboard-shortcut-desc">下一题</span>
      </div>
      <div class="keyboard-shortcut-row">
        <span class="keyboard-shortcut-keys">
          <span class="keyboard-shortcut-key">Enter</span>
        </span>
        <span class="keyboard-shortcut-desc">提交答案 / 下一题</span>
      </div>
      <div class="keyboard-shortcut-row">
        <span class="keyboard-shortcut-keys">
          <span class="keyboard-shortcut-key">?</span>
        </span>
        <span class="keyboard-shortcut-desc">显示快捷键</span>
      </div>
    </div>
    <button
      ref="keyboardHelpBtnRef"
      class="keyboard-help-btn"
      type="button"
      title="键盘快捷键"
      @click="toggleShortcuts"
    >
      ⌨️
    </button>
  </div>
  </div>
</template>

<style scoped>
body {
  background: var(--bg-color);
}

.practice-container {
  display: flex;
  min-height: 100vh;
}

/* 左侧面板 */
.practice-sidebar {
  width: 280px;
  background: white;
  border-right: 1px solid var(--border-light);
  display: flex;
  flex-direction: column;
}

.sidebar-header {
  padding: 20px;
  border-bottom: 1px solid var(--border-light);
}

.back-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary);
  font-size: 14px;
  margin-bottom: 16px;
  cursor: pointer;
  transition: var(--transition);
}

.back-btn:hover {
  color: var(--primary-color);
}

.practice-info h2 {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 8px;
}

.practice-progress {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--text-secondary);
}

.progress-bar {
  flex: 1;
  height: 6px;
  background: var(--border-light);
  border-radius: 3px;
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  background: linear-gradient(90deg, var(--primary-color), var(--success-color));
  border-radius: 3px;
  transition: width 0.3s ease;
}

.sidebar-content {
  flex: 1;
  padding: 20px;
  overflow-y: auto;
}

.timer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 16px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  margin-bottom: 20px;
}

.timer-icon {
  font-size: 24px;
}

.timer-time {
  font-size: 28px;
  font-weight: 700;
  font-family: monospace;
  color: var(--primary-color);
}

.nav-title {
  margin-bottom: 12px;
  font-size: 14px;
  color: var(--text-secondary);
}

.question-nav {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 8px;
}

.nav-item {
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-sm);
  font-size: 14px;
  cursor: pointer;
  transition: var(--transition);
}

.nav-item:hover {
  border-color: var(--primary-color);
  color: var(--primary-color);
}

.nav-item.active {
  background: var(--primary-color);
  color: white;
  border-color: var(--primary-color);
}

.nav-item.answered {
  background: var(--success-color);
  color: white;
  border-color: var(--success-color);
}

.nav-item.wrong {
  background: var(--danger-color);
  color: white;
  border-color: var(--danger-color);
}

.sidebar-footer {
  padding: 20px;
  border-top: 1px solid var(--border-light);
}

.submit-btn {
  width: 100%;
  padding: 14px;
  font-size: 16px;
}

/* 右侧答题区 */
.practice-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  padding: 40px;
  max-width: 800px;
  margin: 0 auto;
}

/* 题目卡片（原型公共样式） */
.question-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 32px;
  margin-bottom: 24px;
}

.question-type {
  display: inline-block;
  padding: 4px 12px;
  border-radius: var(--radius-round);
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  font-size: 13px;
  font-weight: 500;
  margin-bottom: 16px;
}

.question-content {
  font-size: 18px;
  font-weight: 600;
  line-height: 1.8;
  color: var(--text-primary);
}

/* ---- 空闲态（未开始练习） ---- */
.practice-container.idle .practice-sidebar {
  display: none;
}

/* ---- 练习模式选择弹窗 ---- */
.mode-picker-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.6);
  display: none;
  align-items: center;
  justify-content: center;
  z-index: 2000;
  backdrop-filter: blur(4px);
}

.mode-picker-overlay.show {
  display: flex;
  animation: fadeIn 0.3s ease;
}

.mode-picker-modal {
  background: white;
  border-radius: var(--radius-lg);
  width: 90%;
  max-width: 520px;
  box-shadow: var(--shadow-lg);
  animation: fadeIn 0.4s ease;
}

.mode-picker-header {
  position: relative;
  padding: 28px 24px 16px;
  border-bottom: 1px solid var(--border-light);
  text-align: center;
}

.mode-picker-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-primary);
}

.mode-picker-subtitle {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-secondary);
}

.mode-picker-close {
  position: absolute;
  top: 16px;
  right: 16px;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 50%;
  background: transparent;
  font-size: 16px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: var(--transition);
}

.mode-picker-close:hover {
  background: var(--bg-color);
  color: var(--text-primary);
}

.mode-picker-body {
  display: flex;
  gap: 16px;
  padding: 24px;
}

.mode-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 24px 16px;
  border: 2px solid var(--border-color);
  border-radius: var(--radius-md);
  background: white;
  font-family: inherit;
  cursor: pointer;
  transition: var(--transition);
}

.mode-card:hover {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.05);
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

.mode-card-icon {
  font-size: 32px;
}

.mode-card-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.mode-card-desc {
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-secondary);
}

/* ---- 选择题选项 ---- */
.options-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 20px;
}

.option-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-md);
  background: white;
  cursor: pointer;
  transition: var(--transition);
}

.option-item:hover {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.04);
}

.option-label {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--bg-color);
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  transition: var(--transition);
}

.option-content {
  flex: 1;
  padding-top: 2px;
  font-size: 15px;
  line-height: 1.6;
  color: var(--text-primary);
}

/* 已选中（未批改） */
.option-item.selected {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.08);
  box-shadow: 0 0 0 1px rgba(64, 158, 255, 0.4);
}

.option-item.selected .option-label {
  background: var(--primary-color);
  color: white;
}

.option-item.selected .option-content {
  font-weight: 500;
  color: var(--primary-color);
}

.option-item.selected::after {
  content: '✓';
  flex-shrink: 0;
  font-size: 16px;
  font-weight: 700;
  line-height: 1.6;
  color: var(--primary-color);
}

/* 批改后：正确答案 */
.option-item.correct {
  border-color: var(--success-color);
  background: rgba(103, 194, 58, 0.08);
  cursor: default;
}

.option-item.correct .option-label {
  background: var(--success-color);
  color: white;
}

.option-item.correct .option-content {
  font-weight: 500;
  color: var(--success-color);
}

.option-item.correct::after {
  content: '✓';
  flex-shrink: 0;
  font-size: 16px;
  font-weight: 700;
  line-height: 1.6;
  color: var(--success-color);
}

/* 批改后：选错的选项 */
.option-item.wrong {
  border-color: var(--danger-color);
  background: rgba(245, 108, 108, 0.08);
  cursor: default;
}

.option-item.wrong .option-label {
  background: var(--danger-color);
  color: white;
}

.option-item.wrong .option-content {
  font-weight: 500;
  color: var(--danger-color);
}

.option-item.wrong::after {
  content: '✕';
  flex-shrink: 0;
  font-size: 16px;
  font-weight: 700;
  line-height: 1.6;
  color: var(--danger-color);
}

/* ---- 简答题 ---- */
.short-answer-area {
  display: none;
  flex-direction: column;
  gap: 12px;
}

.short-answer-area.show {
  display: flex;
  animation: fadeIn 0.3s ease;
}

.short-answer-textarea {
  width: 100%;
  min-height: 160px;
  padding: 16px;
  font-size: 15px;
  line-height: 1.8;
  border: 2px solid var(--border-light);
  border-radius: var(--radius-md);
  outline: none;
  resize: vertical;
  font-family: inherit;
  transition: var(--transition);
}

.short-answer-textarea:focus {
  border-color: var(--primary-color);
  box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.1);
}

.short-answer-textarea::placeholder {
  color: var(--text-placeholder);
}

.short-answer-textarea:disabled {
  background: var(--bg-color);
  color: var(--text-secondary);
  cursor: not-allowed;
}

.short-answer-submit {
  align-self: flex-end;
}

/* AI 评分 */
.ai-grading {
  display: none;
  margin-top: 20px;
  border-radius: var(--radius-lg);
  padding: 0;
  position: relative;
  overflow: hidden;
}

.ai-grading.show {
  display: block;
  animation: fadeIn 0.4s ease;
}

.ai-grading-inner {
  background: white;
  border-radius: var(--radius-lg);
  padding: 24px;
  position: relative;
  z-index: 1;
  border: 2px solid transparent;
  background-clip: padding-box;
}

.ai-grading::before {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: var(--radius-lg);
  padding: 2px;
  background: linear-gradient(135deg, var(--primary-color), #8b5cf6, var(--success-color));
  -webkit-mask: linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0);
  mask: linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0);
  -webkit-mask-composite: xor;
  mask-composite: exclude;
}

.ai-grading-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.ai-grading-icon {
  width: 36px;
  height: 36px;
  background: linear-gradient(135deg, var(--primary-color), #8b5cf6);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: white;
}

.ai-grading-title {
  font-size: 16px;
  font-weight: 600;
}

.ai-grading-badge {
  margin-left: auto;
  padding: 6px 14px;
  border-radius: var(--radius-round);
  font-size: 20px;
  font-weight: 700;
}

.ai-grading-badge.high {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.ai-grading-badge.medium {
  background: rgba(230, 162, 60, 0.1);
  color: var(--warning-color);
}

.ai-grading-badge.low {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.ai-grading-section {
  margin-top: 16px;
  padding: 14px 16px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.ai-grading-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.ai-grading-section-content {
  font-size: 14px;
  line-height: 1.8;
  color: var(--text-regular);
}

.ai-grading-key-points {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.ai-grading-key-point {
  padding: 4px 12px;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  border-radius: var(--radius-round);
  font-size: 13px;
}

/* AI 加载动画 */
.ai-loading {
  display: none;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 32px;
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  margin-top: 20px;
}

.ai-loading.show {
  display: flex;
  animation: fadeIn 0.3s ease;
}

.ai-loading-spinner {
  width: 32px;
  height: 32px;
  border: 3px solid var(--border-light);
  border-top: 3px solid var(--primary-color);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

.ai-loading-text {
  font-size: 15px;
  color: var(--text-secondary);
}

.ai-loading-dots::after {
  content: '';
  animation: dots 1.5s steps(3, end) infinite;
}

@keyframes spin {
  0% { transform: rotate(0deg); }
  100% { transform: rotate(360deg); }
}

@keyframes dots {
  0% { content: ''; }
  33% { content: '.'; }
  66% { content: '..'; }
  100% { content: '...'; }
}

/* 答案解析 */
.analysis-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 24px;
  border-left: 4px solid var(--success-color);
  display: none;
}

.analysis-card.show {
  display: block;
  animation: fadeIn 0.3s ease;
}

.analysis-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.analysis-icon {
  width: 32px;
  height: 32px;
  background: rgba(103, 194, 58, 0.1);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
}

.analysis-title {
  font-size: 16px;
  font-weight: 600;
}

.analysis-result {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  padding: 6px 12px;
  border-radius: var(--radius-round);
  font-size: 13px;
  font-weight: 500;
}

.analysis-result.correct {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.analysis-result.wrong {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.analysis-content {
  font-size: 15px;
  line-height: 1.8;
  color: var(--text-regular);
}

/* 底部操作栏 */
.practice-footer {
  display: flex;
  justify-content: space-between;
  padding: 20px 0;
  gap: 12px;
  flex-wrap: wrap;
}

.practice-footer-left {
  display: flex;
  gap: 8px;
}

.practice-footer-right {
  display: flex;
  gap: 8px;
}

.btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
  pointer-events: none;
  transform: none;
  box-shadow: none;
}

/* ---- 键盘快捷键图标 ---- */
.keyboard-help {
  position: fixed;
  bottom: 24px;
  right: 24px;
  z-index: 999;
}

.keyboard-help-btn {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: white;
  border: 1px solid var(--border-color);
  box-shadow: var(--shadow-md);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  cursor: pointer;
  transition: var(--transition);
  color: var(--text-secondary);
}

.keyboard-help-btn:hover {
  border-color: var(--primary-color);
  color: var(--primary-color);
  box-shadow: 0 4px 16px rgba(64, 158, 255, 0.2);
}

.keyboard-shortcuts-panel {
  display: none;
  position: fixed;
  bottom: 76px;
  right: 24px;
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lg);
  padding: 20px 24px;
  z-index: 999;
  min-width: 280px;
  animation: fadeIn 0.2s ease;
}

.keyboard-shortcuts-panel.show {
  display: block;
}

.keyboard-shortcuts-title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 14px;
  color: var(--text-primary);
}

.keyboard-shortcut-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 0;
  border-bottom: 1px solid var(--border-light);
}

.keyboard-shortcut-row:last-child {
  border-bottom: none;
}

.keyboard-shortcut-keys {
  display: flex;
  gap: 4px;
}

.keyboard-shortcut-key {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 2px 8px;
  background: var(--bg-color);
  border: 1px solid var(--border-color);
  border-radius: var(--radius-sm);
  font-size: 12px;
  font-family: monospace;
  color: var(--text-regular);
  min-width: 24px;
}

.keyboard-shortcut-desc {
  font-size: 13px;
  color: var(--text-regular);
}

/* ---- 继续练习提示 ---- */
.continue-toast {
  position: fixed;
  bottom: 80px;
  left: 50%;
  transform: translateX(-50%);
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.15);
  padding: 20px 28px;
  display: none;
  align-items: center;
  gap: 16px;
  /* 高于模式选择弹窗(2000)，保证未开始练习时「继续」入口可点 */
  z-index: 2100;
  animation: fadeIn 0.4s ease;
  border-left: 4px solid var(--warning-color);
}

.continue-toast.show {
  display: flex;
}

.continue-toast-icon {
  font-size: 28px;
}

.continue-toast-text {
  font-size: 15px;
  color: var(--text-primary);
  flex: 1;
}

.continue-toast-actions {
  display: flex;
  gap: 8px;
}

/* ---- 结果页 ---- */
.result-page {
  max-width: 900px;
  margin: 0 auto;
  padding: 32px 20px 60px;
}

.result-summary-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-md);
  padding: 40px;
  text-align: center;
  margin-bottom: 24px;
}

.result-summary-icon {
  font-size: 44px;
  line-height: 1.2;
  margin-bottom: 8px;
}

.result-summary-card h1 {
  font-size: 24px;
  font-weight: 700;
  margin-bottom: 8px;
}

.result-meta {
  font-size: 14px;
  color: var(--text-secondary);
}

.result-stats {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 12px;
  margin: 28px 0;
}

.result-stat {
  padding: 16px 8px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.result-stat-value {
  font-size: 24px;
  font-weight: 700;
  line-height: 1.4;
  color: var(--text-primary);
}

.result-stat-value.primary {
  color: var(--primary-color);
}

.result-stat-value.success {
  color: var(--success-color);
}

.result-stat-value.danger {
  color: var(--danger-color);
}

.result-stat-value.muted {
  color: var(--text-secondary);
}

.result-stat-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.result-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
}

.result-review-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.result-review-header h2 {
  font-size: 18px;
  font-weight: 600;
}

.result-review-sub {
  font-size: 13px;
  color: var(--text-secondary);
}

.review-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 24px;
  margin-bottom: 16px;
  border-left: 4px solid var(--border-color);
}

.review-card.review-correct {
  border-left-color: var(--success-color);
}

.review-card.review-wrong {
  border-left-color: var(--danger-color);
}

.review-card.review-unanswered {
  border-left-color: var(--warning-color);
}

.review-card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.review-card-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.review-number {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--primary-color);
  color: white;
  font-size: 13px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.review-card-status {
  display: flex;
  align-items: center;
  gap: 8px;
}

.result-score-badge {
  padding: 4px 10px;
  border-radius: var(--radius-round);
  font-size: 12px;
  font-weight: 600;
}

.result-score-badge.high {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.result-score-badge.medium {
  background: rgba(230, 162, 60, 0.1);
  color: var(--warning-color);
}

.result-score-badge.low {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.review-card-question {
  font-size: 15px;
  font-weight: 500;
  line-height: 1.8;
  color: var(--text-primary);
  margin-bottom: 12px;
}

.review-options {
  margin-top: 12px;
  margin-bottom: 12px;
  gap: 8px;
}

.review-options .option-item {
  padding: 10px 14px;
  pointer-events: none;
}

.review-answer-lines {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 14px;
  line-height: 1.7;
}

.review-answer-line {
  display: flex;
  align-items: flex-start;
  gap: 2px;
  color: var(--text-regular);
}

.review-answer-line .label {
  color: var(--text-secondary);
  flex-shrink: 0;
}

.review-analysis {
  margin-top: 14px;
  padding: 14px 16px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.review-analysis-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 6px;
}

.review-analysis-content {
  font-size: 14px;
  line-height: 1.8;
  color: var(--text-regular);
}

.review-ai-grading {
  margin-top: 16px;
}

/* ---- 响应式 ---- */
@media (max-width: 768px) {
  .practice-container {
    flex-direction: column;
  }

  .practice-sidebar {
    width: 100%;
    border-right: none;
    border-bottom: 1px solid var(--border-light);
    max-height: 200px;
  }

  .sidebar-content {
    overflow-y: auto;
  }

  .question-nav {
    grid-template-columns: repeat(8, 1fr);
  }

  .practice-main {
    padding: 16px;
  }

  .question-card {
    padding: 20px;
  }

  .mode-picker-body {
    flex-direction: column;
    padding: 16px;
  }

  .practice-footer {
    flex-direction: column;
    gap: 8px;
  }

  .practice-footer-left,
  .practice-footer-right {
    justify-content: center;
  }

  .continue-toast {
    flex-direction: column;
    text-align: center;
    width: 90%;
    bottom: 20px;
  }

  .result-stats {
    grid-template-columns: repeat(3, 1fr);
  }

  .result-summary-card {
    padding: 24px;
  }
}

@media (max-width: 480px) {
  .option-item {
    padding: 12px;
  }

  .question-nav {
    grid-template-columns: repeat(5, 1fr);
  }

  .result-stats {
    grid-template-columns: repeat(2, 1fr);
  }

  .review-card {
    padding: 16px;
  }

  .review-card-header {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
