<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { portalApi } from '@/api/portal'
import {
  DEFAULT_CONFIG,
  DIFFICULTY_LABEL,
  SAMPLE_INTRO_ANSWER,
  SIMULATED_VOICE_TEXTS,
  TIMEOUT_ANSWER_TEXT,
  buildInterviewReport,
  clampQuestionCount,
  clearInterviewSession,
  consumeInterviewQuota,
  formatClock,
  getInterviewQuestions,
  loadInterviewSession,
  normalizeDifficulty,
  readStoredInterviewConfig,
  resolveInterviewConfig,
  saveInterviewReport,
  saveInterviewSession,
  scoreInterviewAnswer,
  type InterviewConfig,
  type InterviewMessage,
  type InterviewQuestion,
  type InterviewSessionSnapshot
} from '@/mock/interview'

// ============================================================
// 浏览器实验性 Web Speech API 类型声明
// ============================================================
interface SpeechRecognitionAlternativeLike {
  transcript: string
}

interface SpeechRecognitionResultLike {
  isFinal: boolean
  0: SpeechRecognitionAlternativeLike
  length: number
}

interface SpeechRecognitionResultListLike {
  length: number
  [index: number]: SpeechRecognitionResultLike
}

interface SpeechRecognitionEventLike {
  resultIndex: number
  results: SpeechRecognitionResultListLike
}

interface SpeechRecognitionErrorEventLike {
  error: string
}

interface SpeechRecognitionLike {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: ((event: SpeechRecognitionEventLike) => void) | null
  onend: (() => void) | null
  onerror: ((event: SpeechRecognitionErrorEventLike) => void) | null
  start: () => void
  stop: () => void
  abort?: () => void
}

type SpeechRecognitionConstructor = new () => SpeechRecognitionLike

interface SidebarQuestion {
  index: number
  label: string
  score: number | null
}

// ============================================================
// 路由与状态
// ============================================================
const route = useRoute()
const router = useRouter()

const config = ref<InterviewConfig>({ ...DEFAULT_CONFIG })
const questions = ref<InterviewQuestion[]>([])
const messages = ref<InterviewMessage[]>([])
const sidebarQuestions = ref<SidebarQuestion[]>([])
const scores = ref<number[]>([])
const answers = ref<string[]>([])
/** 已回答题数，同时作为当前题的 0 基下标；全部答完时等于总题数 */
const responseIndex = ref(0)
const seconds = ref(0)
/** 当前题已用秒数（每题限时，默认 5 分钟） */
const questionElapsed = ref(0)
const isProcessing = ref(false)
const isFinished = ref(false)
const isRecording = ref(false)
const isGeneratingReport = ref(false)
const showResumeDialog = ref(false)
const resumeSummary = ref({ answered: 0, seconds: 0 })
const inputText = ref('')
const showAnalysisLoading = ref(false)
const showTyping = ref(false)
const typingSpeed = ref(0)
const ttsEnabled = ref(true)
const speakingMsgId = ref<string | null>(null)
const isOnline = ref(typeof navigator === 'undefined' ? true : navigator.onLine)
const questionsCollapsed = ref(false)

const chatMessagesRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLTextAreaElement | null>(null)

// ============================================================
// 计算属性
// ============================================================
const totalQuestions = computed(() => config.value.questionCount)
const difficultyLabel = computed(() => DIFFICULTY_LABEL[config.value.difficulty])
const answeredCount = computed(() => scores.value.length)
const headerQuestionIndex = computed(() => Math.min(responseIndex.value + 1, totalQuestions.value))
const progressPercent = computed(() => {
  if (totalQuestions.value <= 0) return 0
  return Math.min(100, (answeredCount.value / totalQuestions.value) * 100)
})
const avgScoreValue = computed(() => {
  if (!scores.value.length) return 0
  const sum = scores.value.reduce((acc, current) => acc + current, 0)
  return Number((sum / scores.value.length).toFixed(1))
})
const avgScoreText = computed(() => (scores.value.length ? `${avgScoreValue.value.toFixed(1)}分` : '--'))
const avgScoreClass = computed(() => {
  if (!scores.value.length) return ''
  if (avgScoreValue.value >= 8) return 'high'
  if (avgScoreValue.value < 6) return 'low'
  return ''
})
const statAvgColor = computed(() => {
  if (!scores.value.length) return '#e6a23c'
  if (avgScoreValue.value >= 8) return '#67c23a'
  if (avgScoreValue.value >= 6) return '#e6a23c'
  return '#f56c6c'
})
const questionRemaining = computed(() => Math.max(0, config.value.timeoutSeconds - questionElapsed.value))
const currentSidebarIndex = computed(() => Math.min(responseIndex.value, Math.max(0, totalQuestions.value - 1)))
const inputPlaceholder = computed(() => (isFinished.value ? '面试已结束，感谢你的参与' : '输入你的回答，或点击🎤语音输入...'))
const voiceTooltip = computed(() => (isRecording.value ? '🔴 录音中，点击停止...' : '🎤 点击开始语音输入'))

// ============================================================
// 定时器与语音对象（onBeforeUnmount 统一清理）
// ============================================================
let timerInterval: ReturnType<typeof setInterval> | null = null
let analysisTimer: ReturnType<typeof setTimeout> | null = null
let gradingTimer: ReturnType<typeof setTimeout> | null = null
let typingTimer: ReturnType<typeof setTimeout> | null = null
let fallbackVoiceTimer: ReturnType<typeof setTimeout> | null = null
let finishPromptTimer: ReturnType<typeof setTimeout> | null = null
let reportTimer: ReturnType<typeof setTimeout> | null = null
let welcomeSpeakTimer: ReturnType<typeof setTimeout> | null = null
let lastAutoSave = 0
let messageSeq = 0
let speechRecognition: SpeechRecognitionLike | null = null
let pendingSaved: InterviewSessionSnapshot | null = null

function nextMessageId(): string {
  messageSeq += 1
  return `msg_${Date.now()}_${messageSeq}`
}

function getTimeLabel(): string {
  return new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
}

function scoreLevelClass(score: number): 'good' | 'medium' | 'poor' {
  if (score >= 8) return 'good'
  if (score >= 6) return 'medium'
  return 'poor'
}

function scoreToastType(score: number): 'success' | 'warning' | 'error' {
  if (score >= 8) return 'success'
  if (score >= 6) return 'warning'
  return 'error'
}

// ============================================================
// 计时器
// ============================================================
function startTimer(): void {
  if (timerInterval) return
  timerInterval = setInterval(() => {
    if (isFinished.value || isGeneratingReport.value) return
    seconds.value += 1
    questionElapsed.value += 1
    if (questionElapsed.value >= config.value.timeoutSeconds && !isProcessing.value) {
      handleQuestionTimeout()
    }
    autoSaveQuick()
  }, 1000)
}

function stopTimer(): void {
  if (timerInterval) {
    clearInterval(timerInterval)
    timerInterval = null
  }
}

function clearProcessingTimers(): void {
  if (analysisTimer) {
    clearTimeout(analysisTimer)
    analysisTimer = null
  }
  if (gradingTimer) {
    clearTimeout(gradingTimer)
    gradingTimer = null
  }
  if (typingTimer) {
    clearTimeout(typingTimer)
    typingTimer = null
  }
}

function clearAllTimers(): void {
  stopTimer()
  clearProcessingTimers()
  if (fallbackVoiceTimer) {
    clearTimeout(fallbackVoiceTimer)
    fallbackVoiceTimer = null
  }
  if (finishPromptTimer) {
    clearTimeout(finishPromptTimer)
    finishPromptTimer = null
  }
  if (reportTimer) {
    clearTimeout(reportTimer)
    reportTimer = null
  }
  if (welcomeSpeakTimer) {
    clearTimeout(welcomeSpeakTimer)
    welcomeSpeakTimer = null
  }
}

function autoSaveQuick(): void {
  const now = Date.now()
  if (now - lastAutoSave > 5000) {
    lastAutoSave = now
    saveSession()
  }
}

// ============================================================
// 会话持久化
// ============================================================
function saveSession(): void {
  const snapshot: InterviewSessionSnapshot = {
    messages: messages.value.map((item) => ({ ...item })),
    currentQuestionIndex: Math.min(responseIndex.value + 1, totalQuestions.value),
    responseIndex: responseIndex.value,
    seconds: seconds.value,
    questionElapsed: questionElapsed.value,
    scores: [...scores.value],
    answers: answers.value.slice(0, scores.value.length),
    questionLabels: sidebarQuestions.value.map((item) => item.label),
    finished: isFinished.value,
    config: { ...config.value },
    timestamp: Date.now()
  }
  saveInterviewSession(snapshot)
}

function adoptSavedConfig(saved: InterviewSessionSnapshot, fresh: InterviewConfig): InterviewConfig {
  if (!saved.config) return fresh
  return {
    subjectId: saved.config.subjectId || fresh.subjectId,
    subjectName: saved.config.subjectName || fresh.subjectName,
    difficulty: normalizeDifficulty(saved.config.difficulty),
    questionCount: clampQuestionCount(saved.config.questionCount),
    timeoutSeconds: Number(saved.config.timeoutSeconds) > 0 ? Number(saved.config.timeoutSeconds) : fresh.timeoutSeconds
  }
}

// ============================================================
// TTS 语音播报
// ============================================================
function htmlToPlainText(html: string): string {
  return html
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<[^>]+>/g, '')
    .replace(/&nbsp;/g, ' ')
    .trim()
}

function speakMessage(message: InterviewMessage): void {
  if (!ttsEnabled.value) return
  stopSpeaking()
  if (typeof window === 'undefined' || !('speechSynthesis' in window) || !window.speechSynthesis) {
    ElMessage.warning('您的浏览器不支持语音播报')
    return
  }
  const text = htmlToPlainText(message.content)
  if (!text) return

  const utterance = new SpeechSynthesisUtterance(text)
  utterance.lang = 'zh-CN'
  utterance.rate = 1

  const reset = (): void => {
    if (speakingMsgId.value === message.id) speakingMsgId.value = null
  }
  utterance.onend = reset
  utterance.onerror = reset

  speakingMsgId.value = message.id
  try {
    window.speechSynthesis.speak(utterance)
  } catch {
    reset()
  }
}

function stopSpeaking(): void {
  if (typeof window !== 'undefined' && 'speechSynthesis' in window && window.speechSynthesis) {
    try {
      window.speechSynthesis.cancel()
    } catch {
      // ignore
    }
  }
  speakingMsgId.value = null
}

function toggleTTS(): void {
  if (ttsEnabled.value) {
    ttsEnabled.value = false
    stopSpeaking()
    ElMessage.info('语音播报已关闭')
  } else {
    ttsEnabled.value = true
    ElMessage.success('语音播报已开启')
  }
}

// ============================================================
// STT 语音输入（Web Speech API + 不支持时降级模拟识别）
// ============================================================
function getSpeechRecognitionConstructor(): SpeechRecognitionConstructor | null {
  if (typeof window === 'undefined') return null
  const speechWindow = window as unknown as {
    SpeechRecognition?: SpeechRecognitionConstructor
    webkitSpeechRecognition?: SpeechRecognitionConstructor
  }
  return speechWindow.SpeechRecognition || speechWindow.webkitSpeechRecognition || null
}

function initSpeechRecognition(): SpeechRecognitionLike | null {
  const RecognitionCtor = getSpeechRecognitionConstructor()
  if (!RecognitionCtor) return null
  let recognition: SpeechRecognitionLike
  try {
    recognition = new RecognitionCtor()
  } catch {
    return null
  }
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = true

  recognition.onresult = (event: SpeechRecognitionEventLike) => {
    let finalText = ''
    for (let i = event.resultIndex; i < event.results.length; i++) {
      const result = event.results[i]
      if (result && result.isFinal) {
        finalText += result[0].transcript
      }
    }
    if (finalText) {
      inputText.value += finalText
      nextTick(() => autoResize())
    }
  }

  recognition.onend = () => {
    if (isRecording.value) {
      isRecording.value = false
      ElMessage.success('语音识别完成')
    }
  }

  recognition.onerror = (event: SpeechRecognitionErrorEventLike) => {
    isRecording.value = false
    if (event.error === 'not-allowed') {
      ElMessage.warning('请授权麦克风权限')
    } else if (event.error !== 'aborted') {
      ElMessage.warning('语音识别出错，请重试')
    }
  }

  return recognition
}

function toggleVoice(): void {
  if (isFinished.value) return

  if (isRecording.value) {
    stopVoiceInternal()
    return
  }

  if (!speechRecognition) {
    speechRecognition = initSpeechRecognition()
  }

  if (speechRecognition) {
    isRecording.value = true
    try {
      speechRecognition.start()
    } catch {
      // 可能已经在运行
      isRecording.value = false
    }
    return
  }

  // 降级：模拟语音输入并提示
  isRecording.value = true
  ElMessage.info('您的浏览器不支持语音输入，将模拟识别')
  if (fallbackVoiceTimer) clearTimeout(fallbackVoiceTimer)
  fallbackVoiceTimer = setTimeout(() => {
    fallbackVoiceTimer = null
    if (!isRecording.value) return
    isRecording.value = false
    const text = SIMULATED_VOICE_TEXTS[Math.floor(Math.random() * SIMULATED_VOICE_TEXTS.length)]
    inputText.value = text
    nextTick(() => autoResize())
    ElMessage.success('语音识别完成（模拟）')
  }, 2000)
}

function stopVoiceInternal(): void {
  if (fallbackVoiceTimer) {
    clearTimeout(fallbackVoiceTimer)
    fallbackVoiceTimer = null
  }
  if (!isRecording.value) return
  isRecording.value = false
  if (speechRecognition) {
    try {
      speechRecognition.stop()
    } catch {
      // ignore
    }
  }
}

function disposeSpeech(): void {
  if (fallbackVoiceTimer) {
    clearTimeout(fallbackVoiceTimer)
    fallbackVoiceTimer = null
  }
  if (speechRecognition) {
    try {
      speechRecognition.onresult = null
      speechRecognition.onend = null
      speechRecognition.onerror = null
      if (isRecording.value) {
        if (typeof speechRecognition.abort === 'function') speechRecognition.abort()
        else speechRecognition.stop()
      }
    } catch {
      // ignore
    }
  }
  isRecording.value = false
}

// ============================================================
// 输入框自适应与滚动
// ============================================================
function autoResize(): void {
  const el = inputRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 150)}px`
}

function resetInputHeight(): void {
  const el = inputRef.value
  if (el) el.style.height = 'auto'
}

function scrollToBottom(): void {
  const el = chatMessagesRef.value
  if (el) el.scrollTop = el.scrollHeight
}

function scrollToQuestion(index: number): void {
  const container = chatMessagesRef.value
  if (!container) return
  const target = container.querySelector(`[data-qindex="${index}"]`)
  if (target instanceof HTMLElement) {
    target.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }
}

function toggleSidebar(): void {
  questionsCollapsed.value = !questionsCollapsed.value
}

function updateNetworkStatus(): void {
  isOnline.value = navigator.onLine
}

// ============================================================
// 消息与题目构建
// ============================================================
function buildQuestionContent(index: number, isLastQuestion: boolean): string {
  const question = questions.value[index]
  if (!question) return ''
  const lead = isLastQuestion && index > 0 ? '很好。最后一个问题：' : question.lead
  return `${lead}<br><br><strong>${question.question}</strong>`
}

function updateSidebarScore(index: number, score: number): void {
  const item = sidebarQuestions.value.find((entry) => entry.index === index)
  if (item) item.score = score
}

interface BackendSessionQuestion {
  order: number
  content: string
  source?: string
}

function readStoredSession(): { sessionId: string; questions: BackendSessionQuestion[] } | null {
  try {
    const raw = sessionStorage.getItem('interviewSession')
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || !parsed.sessionId || !Array.isArray(parsed.questions)) return null
    return parsed
  } catch {
    return null
  }
}

function getBackendInterviewQuestions(count: number): InterviewQuestion[] {
  const stored = readStoredSession()
  const list = stored ? stored.questions.slice(0, count) : []
  return list.map((item) => ({
    label: item.content.length > 14 ? `${item.content.slice(0, 14)}...` : item.content,
    lead: '',
    question: item.content,
    keywords: [],
    sampleAnswer: ''
  }))
}

function difficultyToNum(difficulty: string): number {
  if (difficulty === 'easy') return 1
  if (difficulty === 'hard') return 3
  return 2
}

function prepareFreshBase(cfg: InterviewConfig): void {
  clearAllTimers()
  stopSpeaking()
  disposeSpeech()
  const questionList = getBackendInterviewQuestions(cfg.questionCount)
  questions.value = questionList
  messages.value = []
  sidebarQuestions.value = []
  scores.value = []
  answers.value = []
  responseIndex.value = 0
  seconds.value = 0
  questionElapsed.value = 0
  isProcessing.value = false
  isFinished.value = false
  isRecording.value = false
  showAnalysisLoading.value = false
  showTyping.value = false
  typingSpeed.value = 0
  inputText.value = ''
  lastAutoSave = 0

  const time = getTimeLabel()
  messages.value.push({
    id: 'msg_init',
    type: 'ai',
    content: `你好，我是你的AI面试官。今天我们来进行一场${cfg.subjectName}的面试。<br><br>请先简单介绍一下你自己，包括你的技术栈和项目经验。`,
    time
  })
  messages.value.push({
    id: nextMessageId(),
    type: 'user',
    content: SAMPLE_INTRO_ANSWER,
    time
  })
  messages.value.push({
    id: nextMessageId(),
    type: 'ai',
    content: buildQuestionContent(0, cfg.questionCount <= 1),
    time,
    questionIndex: 0
  })
  sidebarQuestions.value = [
    { index: 0, label: questionList[0]?.label ?? '问题 1', score: null }
  ]

  nextTick(() => {
    scrollToBottom()
    resetInputHeight()
  })
}

function initNewSession(): void {
  showResumeDialog.value = false
  prepareFreshBase(config.value)
  startTimer()
  saveSession()
  if (welcomeSpeakTimer) clearTimeout(welcomeSpeakTimer)
  welcomeSpeakTimer = setTimeout(() => {
    welcomeSpeakTimer = null
    if (showResumeDialog.value) return
    const welcome = messages.value.find((item) => item.id === 'msg_init')
    if (welcome) speakMessage(welcome)
  }, 800)
}

async function ensureQuotaBeforeStart(): Promise<boolean> {
  if (consumeInterviewQuota()) return true
  await ElMessageBox.alert('今日 AI 面试次数已用完（每日 5 次），请明天再来。', '提示', {
    confirmButtonText: '返回面试配置',
    type: 'warning'
  }).catch(() => undefined)
  router.replace('/interview/config')
  return false
}

function hasConfigParams(query: Record<string, unknown>): boolean {
  const keys = ['subjectId', 'subjectName', 'direction', 'difficulty', 'questionCount', 'count', 'timeout', 'timeoutSeconds']
  return keys.some((key) => {
    const value = query[key]
    return value !== undefined && value !== null && String(value).trim() !== ''
  })
}

async function initInterview(): Promise<void> {
  const query = route.query as Record<string, unknown>
  const storedRaw = readStoredInterviewConfig()
  const freshConfig = resolveInterviewConfig(query, storedRaw, null)
  if (!readStoredSession()) {
    try {
      const session = await portalApi.startInterview(
        Number(freshConfig.subjectId) || 1,
        difficultyToNum(freshConfig.difficulty),
        freshConfig.questionCount
      )
      sessionStorage.setItem('interviewSession', JSON.stringify({
        sessionId: session.sessionId,
        subjectId: String(session.subjectId),
        subjectName: session.subjectName,
        difficulty: freshConfig.difficulty,
        difficultyNum: difficultyToNum(freshConfig.difficulty),
        questionCount: session.questionCount,
        questions: session.questions
      }))
    } catch {
      router.replace('/interview/config')
      return
    }
  }
  const saved = loadInterviewSession()
  const resumable = Boolean(saved && Array.isArray(saved.messages) && saved.messages.length > 2)

  if (resumable && saved) {
    pendingSaved = saved
    config.value = adoptSavedConfig(saved, freshConfig)
    prepareFreshBase(config.value)
    resumeSummary.value = {
      answered: Array.isArray(saved.scores) ? saved.scores.length : 0,
      seconds: Number.isFinite(saved.seconds) ? saved.seconds : 0
    }
    showResumeDialog.value = true
    return
  }

  // 配额与面试会话均由后端统一校验和扣减
  config.value = freshConfig
  initNewSession()
}

function resumeInterview(): void {
  const saved = pendingSaved
  pendingSaved = null
  showResumeDialog.value = false
  if (!saved) {
    initNewSession()
    return
  }
  clearAllTimers()
  stopSpeaking()
  disposeSpeech()
  config.value = adoptSavedConfig(saved, config.value)
  const questionList = getBackendInterviewQuestions(config.value.questionCount)
  questions.value = questionList
  messages.value = Array.isArray(saved.messages) ? saved.messages.map((item) => ({ ...item })) : []
  const savedScores = Array.isArray(saved.scores) ? saved.scores.slice() : []
  scores.value = savedScores
  answers.value = Array.isArray(saved.answers) ? saved.answers.slice(0, savedScores.length) : []
  responseIndex.value = typeof saved.responseIndex === 'number' ? saved.responseIndex : savedScores.length
  seconds.value = Number.isFinite(saved.seconds) ? saved.seconds : 0
  questionElapsed.value = Number.isFinite(saved.questionElapsed) ? saved.questionElapsed : 0
  isFinished.value = Boolean(saved.finished) || responseIndex.value >= config.value.questionCount
  isProcessing.value = false
  isRecording.value = false
  showAnalysisLoading.value = false
  showTyping.value = false
  typingSpeed.value = 0
  inputText.value = ''

  const introducedCount = isFinished.value
    ? config.value.questionCount
    : Math.min(responseIndex.value + 1, config.value.questionCount)
  const savedLabels = Array.isArray(saved.questionLabels) ? saved.questionLabels : []
  sidebarQuestions.value = Array.from({ length: introducedCount }, (_, index) => ({
    index,
    label: questionList[index]?.label ?? savedLabels[index] ?? `问题 ${index + 1}`,
    score: typeof savedScores[index] === 'number' ? savedScores[index] : null
  }))

  saveSession()
  nextTick(() => {
    scrollToBottom()
    autoResize()
  })
  if (!isFinished.value) startTimer()
  ElMessage.success('已恢复面试')
}

function restartInterview(): void {
  pendingSaved = null
  showResumeDialog.value = false
  clearInterviewSession()
  const freshConfig = resolveInterviewConfig(route.query as Record<string, unknown>, readStoredInterviewConfig(), null)
  config.value = freshConfig
  initNewSession()
}

// ============================================================
// 作答与评分流程
// ============================================================
function handleQuestionTimeout(): void {
  if (isProcessing.value || isFinished.value) return
  if (isRecording.value) stopVoiceInternal()
  const pending = inputText.value.trim()
  if (pending) {
    ElMessage.warning('本题作答时间已到，已自动提交当前回答')
    inputText.value = ''
    resetInputHeight()
    startAnswering(pending, false)
  } else {
    ElMessage.warning('本题作答时间已到，本题将按 0 分计')
    startAnswering(TIMEOUT_ANSWER_TEXT, true)
  }
}

function startAnswering(rawAnswer: string, timedOut = false): void {
  if (isProcessing.value || isFinished.value) return
  const message = rawAnswer.trim()
  if (!message && !timedOut) return

  isProcessing.value = true
  const displayContent = timedOut ? TIMEOUT_ANSWER_TEXT : message
  messages.value.push({
    id: nextMessageId(),
    type: 'user',
    content: displayContent,
    time: getTimeLabel()
  })
  answers.value.push(timedOut ? '' : message)
  saveSession()
  nextTick(scrollToBottom)

  showAnalysisLoading.value = true
  clearProcessingTimers()
  analysisTimer = setTimeout(() => {
    analysisTimer = null
    showAnalysisLoading.value = false
    ElMessage.info({ message: 'AI面试官正在评分...', duration: 1000 })
    gradingTimer = setTimeout(() => {
      gradingTimer = null
      showTyping.value = true
      typingSpeed.value = Math.floor(Math.random() * 20 + 30)
      const aiDelay = 1500 + Math.random() * 1500
      typingTimer = setTimeout(() => {
        typingTimer = null
        showTyping.value = false
        typingSpeed.value = 0
        isProcessing.value = false
        finishCurrentAnswer(timedOut)
      }, aiDelay)
    }, 800)
  }, 1200)
}

function finishCurrentAnswer(timedOut: boolean): void {
  const index = responseIndex.value
  const question = questions.value[index]
  if (!question) return
  const answerText = answers.value[index] ?? ''
  const score = scoreInterviewAnswer(answerText, question, timedOut)
  scores.value.push(score)
  updateSidebarScore(index, score)

  const isLastQuestion = index >= totalQuestions.value - 1
  const time = getTimeLabel()

  if (isLastQuestion) {
    responseIndex.value = totalQuestions.value
    const endMessage: InterviewMessage = {
      id: nextMessageId(),
      type: 'ai',
      content: '好的，面试到此结束。感谢你的参与，稍后会为你生成面试报告。',
      score,
      time
    }
    messages.value.push(endMessage)
    isFinished.value = true
    stopTimer()
    if (isRecording.value) stopVoiceInternal()
    saveSession()
    nextTick(scrollToBottom)
    ElMessage({ message: `第${index + 1}题得分：${score}分`, type: scoreToastType(score) })
    if (ttsEnabled.value) speakMessage(endMessage)
    if (finishPromptTimer) clearTimeout(finishPromptTimer)
    finishPromptTimer = setTimeout(() => {
      finishPromptTimer = null
      promptReportConfirm()
    }, 1500)
    return
  }

  const nextIndex = index + 1
  responseIndex.value = nextIndex
  questionElapsed.value = 0
  sidebarQuestions.value.push({
    index: nextIndex,
    label: questions.value[nextIndex].label,
    score: null
  })
  const nextQuestionMessage: InterviewMessage = {
    id: nextMessageId(),
    type: 'ai',
    content: buildQuestionContent(nextIndex, nextIndex >= totalQuestions.value - 1),
    score,
    time,
    questionIndex: nextIndex
  }
  messages.value.push(nextQuestionMessage)
  saveSession()
  nextTick(scrollToBottom)
  ElMessage({ message: `第${index + 1}题得分：${score}分`, type: scoreToastType(score) })
  if (ttsEnabled.value) speakMessage(nextQuestionMessage)
}

function sendMessage(): void {
  const message = inputText.value.trim()
  if (!message || isProcessing.value || isFinished.value) return
  if (isRecording.value) stopVoiceInternal()
  inputText.value = ''
  resetInputHeight()
  startAnswering(message, false)
}

function handleInputKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey) {
    if (event.isComposing) return
    event.preventDefault()
    sendMessage()
  }
}

// ============================================================
// 报告生成与退出
// ============================================================
async function persistReport(): Promise<string | null> {
  const stored = readStoredSession()
  if (!stored) return null
  const payload = stored.questions.map((item, index) => ({
    order: item.order ?? index + 1,
    studentAnswer: answers.value[index] ?? '',
    durationSeconds: 0
  }))
  try {
    const result = await portalApi.finishInterview(stored.sessionId, payload)
    sessionStorage.removeItem('interviewSession')
    return String(result.reportId)
  } catch {
    return null
  }
}

async function goToReport(): Promise<void> {
  clearAllTimers()
  stopSpeaking()
  disposeSpeech()
  const reportId = await persistReport()
  clearInterviewSession()
  isGeneratingReport.value = false
  if (reportId) {
    router.push(`/interview/report/${reportId}`)
  } else {
    router.push('/interview/history')
  }
}

function promptReportConfirm(): void {
  ElMessageBox.confirm('面试已完成，是否查看面试报告？', '确认操作', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'success'
  })
    .then(() => {
      goToReport()
    })
    .catch(() => undefined)
}

function endInterview(): void {
  if (isGeneratingReport.value) return
  ElMessageBox.confirm('确定要结束面试吗？当前进度将保存。', '确认操作', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(() => {
      if (isGeneratingReport.value) return
      isGeneratingReport.value = true
      stopTimer()
      stopSpeaking()
      disposeSpeech()
      clearProcessingTimers()
      if (finishPromptTimer) {
        clearTimeout(finishPromptTimer)
        finishPromptTimer = null
      }
      showAnalysisLoading.value = false
      showTyping.value = false
      isProcessing.value = false
      ElMessage.success('面试已结束，正在生成报告...')
      if (reportTimer) clearTimeout(reportTimer)
      reportTimer = setTimeout(() => {
        reportTimer = null
        goToReport()
      }, 1500)
    })
    .catch(() => undefined)
}

function handleExit(): void {
  ElMessageBox.confirm('确定要退出面试吗？退出后本次面试进度将不会保存。', '确认操作', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(() => {
      clearAllTimers()
      stopSpeaking()
      disposeSpeech()
      clearInterviewSession()
      isGeneratingReport.value = false
      router.push('/')
    })
    .catch(() => undefined)
}

// ============================================================
// 生命周期
// ============================================================
onMounted(() => {
  window.addEventListener('online', updateNetworkStatus)
  window.addEventListener('offline', updateNetworkStatus)
  updateNetworkStatus()
  void initInterview()
})

onBeforeUnmount(() => {
  clearAllTimers()
  stopSpeaking()
  disposeSpeech()
  window.removeEventListener('online', updateNetworkStatus)
  window.removeEventListener('offline', updateNetworkStatus)
})
</script>

<template>
  <div class="interview-page">
    <div class="interview-layout">
      <!-- ==================== 主区域 ==================== -->
      <div class="interview-main">
        <!-- 顶部导航 -->
        <div class="interview-header">
          <div class="header-top">
            <div class="header-left">
              <div class="back-btn" @click="handleExit">
                <span>←</span>
                <span>退出面试</span>
              </div>
              <div class="interview-info">
                <h2>AI模拟面试</h2>
                <p>
                  {{ config.subjectName }} · <span id="difficultyLabel">{{ difficultyLabel }}难度</span>
                </p>
              </div>
            </div>
            <div class="header-right">
              <!-- 网络状态指示器 -->
              <div class="header-status-badge" :class="isOnline ? 'online' : 'offline'" id="networkStatus">
                <span class="status-dot"></span>
                <span id="networkText">{{ isOnline ? '在线' : '离线' }}</span>
              </div>
              <!-- 计时器 -->
              <div class="timer">
                <span class="timer-icon">⏱️</span>
                <span class="timer-time" id="timer">{{ formatClock(seconds) }}</span>
              </div>
              <!-- 题目计数 -->
              <div class="question-count" id="questionCountLabel">
                题目 {{ headerQuestionIndex }}/{{ totalQuestions }}
              </div>
              <!-- 语音播报开关 -->
              <div
                class="voice-toggle"
                :class="{ off: !ttsEnabled }"
                id="ttsToggle"
                title="语音播报开关"
                @click="toggleTTS"
              >
                <span id="ttsIcon">{{ ttsEnabled ? '🔊' : '🔇' }}</span>
                <span>语音播报</span>
                <div class="toggle-dot"></div>
              </div>
              <!-- 结束按钮 -->
              <button class="end-btn" @click="endInterview">结束面试</button>
            </div>
          </div>

          <!-- 进度面板 -->
          <div class="progress-panel">
            <div class="progress-item">
              <span class="label">进度</span>
              <span class="value" id="progressText">{{ answeredCount }}/{{ totalQuestions }}</span>
            </div>
            <div class="progress-bar-wrapper">
              <div class="progress-bar-track">
                <div class="progress-bar-fill" id="progressBarFill" :style="{ width: `${progressPercent}%` }"></div>
              </div>
            </div>
            <div class="progress-item">
              <span class="label">平均分</span>
              <span class="value score-average" id="avgScoreDisplay" :class="avgScoreClass">{{ avgScoreText }}</span>
            </div>
            <div class="progress-item">
              <span class="label">已用时间</span>
              <span class="value" id="elapsedTime">{{ formatClock(seconds) }}</span>
            </div>
            <div class="progress-item">
              <span class="label">本题剩余</span>
              <span class="value" :class="{ 'time-urgent': questionRemaining <= 60 && !isFinished }">
                {{ formatClock(questionRemaining) }}
              </span>
            </div>
            <div class="progress-item">
              <span class="difficulty-tag" :class="config.difficulty" id="difficultyTag">{{ difficultyLabel }}</span>
            </div>
          </div>
        </div>

        <!-- 对话区域 -->
        <div class="chat-container">
          <div class="chat-messages" id="chatMessages" ref="chatMessagesRef">
            <div
              v-for="message in messages"
              :key="message.id"
              class="chat-message"
              :class="message.type"
              :data-msgid="message.id"
              :data-qindex="message.questionIndex"
            >
              <div class="message-avatar">{{ message.type === 'ai' ? '🤖' : 'M' }}</div>
              <div class="message-content">
                <template v-if="message.type === 'ai'">
                  <div class="message-bubble">
                    <span class="speak-btn-wrap">
                      <button
                        class="speak-btn"
                        :class="{ speaking: speakingMsgId === message.id }"
                        title="朗读题目"
                        @click="speakMessage(message)"
                      >
                        🔊
                      </button>
                    </span>
                    <span v-html="message.content"></span>
                  </div>
                  <div class="tts-status" :class="{ show: speakingMsgId === message.id }">
                    <div class="tts-wave"><span></span><span></span><span></span><span></span></div>
                    <span>正在朗读...</span>
                  </div>
                </template>
                <div v-else class="message-bubble">{{ message.content }}</div>
                <div class="message-meta">
                  <span class="message-time">{{ message.time }}</span>
                  <span
                    v-if="message.score !== undefined && message.score !== null"
                    class="message-score"
                    :class="scoreLevelClass(message.score)"
                  >
                    {{ message.score }}分
                  </span>
                </div>
              </div>
            </div>
          </div>

          <!-- 分析加载状态 -->
          <div class="analysis-loading" :class="{ show: showAnalysisLoading }" id="analysisLoading">
            <div class="spinner"></div>
            <span>AI面试官正在分析你的回答...</span>
          </div>

          <!-- 打字指示器 -->
          <div class="typing-indicator" :class="{ show: showTyping }" id="typingIndicator">
            <div class="typing-dots">
              <span></span>
              <span></span>
              <span></span>
            </div>
            <span>AI面试官正在思考...</span>
            <span class="typing-speed" id="typingSpeed">{{ typingSpeed ? `${typingSpeed} char/s` : '' }}</span>
          </div>

          <!-- 输入区域 -->
          <div class="chat-input" :class="{ 'recording-active': isRecording }">
            <div class="input-wrapper">
              <textarea
                id="userInput"
                ref="inputRef"
                v-model="inputText"
                :placeholder="inputPlaceholder"
                :disabled="isFinished"
                rows="1"
                @input="autoResize"
                @keydown="handleInputKeydown"
              ></textarea>
            </div>
            <button
              class="voice-btn"
              :class="{ recording: isRecording }"
              id="voiceBtn"
              title="语音输入"
              :disabled="isFinished"
              @click="toggleVoice"
            >
              🎤
              <span class="voice-tooltip" id="voiceTooltip">{{ voiceTooltip }}</span>
            </button>
            <button
              class="send-btn"
              id="sendBtn"
              :disabled="isProcessing || isFinished"
              @click="sendMessage"
            >
              ➤
            </button>
          </div>
        </div>
      </div>

      <!-- ==================== 侧边栏 ==================== -->
      <div class="interview-sidebar">
        <!-- 题目列表 -->
        <div class="sidebar-panel" id="questionSidebar">
          <div class="sidebar-panel-header">
            <span>📋 面试题目</span>
            <button class="toggle-btn" @click="toggleSidebar">{{ questionsCollapsed ? '▸' : '▾' }}</button>
          </div>
          <div class="sidebar-panel-body" id="sidebarBody" :class="{ collapsed: questionsCollapsed }">
            <div class="question-list" id="questionList">
              <div
                v-for="item in sidebarQuestions"
                :key="item.index"
                class="question-list-item"
                :class="{ current: item.index === currentSidebarIndex }"
                :data-qindex="item.index"
                @click="scrollToQuestion(item.index)"
              >
                <span class="q-number">{{ item.index + 1 }}</span>
                <span class="q-text">{{ item.label }}</span>
                <span class="q-score" :class="item.score === null ? 'pending' : scoreLevelClass(item.score)">
                  {{ item.score === null ? '--' : `${item.score}分` }}
                </span>
              </div>
            </div>
          </div>
        </div>

        <!-- 面试统计 -->
        <div class="sidebar-panel">
          <div class="sidebar-panel-header">
            <span>📊 面试统计</span>
            <span style="font-size: 12px; color: rgba(255, 255, 255, 0.4)">实时</span>
          </div>
          <div class="sidebar-panel-body">
            <div class="sidebar-stats">
              <div class="sidebar-stat-item">
                <div class="stat-value" id="statAnswered">{{ answeredCount }}</div>
                <div class="stat-label">已回答</div>
              </div>
              <div class="sidebar-stat-item">
                <div class="stat-value" id="statTotal">{{ totalQuestions }}</div>
                <div class="stat-label">总题数</div>
              </div>
              <div class="sidebar-stat-item">
                <div class="stat-value" id="statAvgScore" :style="{ color: statAvgColor }">{{ avgScoreText }}</div>
                <div class="stat-label">平均分</div>
              </div>
              <div class="sidebar-stat-item">
                <div class="stat-value" id="statDuration" style="font-size: 16px">{{ formatClock(seconds) }}</div>
                <div class="stat-label">用时</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 继续面试弹窗 -->
    <div v-if="showResumeDialog" class="resume-overlay" id="resumeOverlay">
      <div class="resume-card">
        <div class="icon">🔄</div>
        <h3>检测到未完成的面试</h3>
        <p>是否继续上次的面试？</p>
        <div class="resume-detail">
          已完成 {{ resumeSummary.answered }}/{{ totalQuestions }} 题 · 用时 {{ formatClock(resumeSummary.seconds) }}
        </div>
        <div class="resume-actions">
          <button class="btn-continue" @click="resumeInterview">继续</button>
          <button class="btn-restart" @click="restartInterview">重新开始</button>
        </div>
      </div>
    </div>

    <!-- 报告生成 loading -->
    <div v-if="isGeneratingReport" class="resume-overlay" id="generateOverlay">
      <div class="resume-card">
        <div class="icon">📊</div>
        <h3>正在生成面试报告...</h3>
        <p>AI 正在汇总你的答题表现，请稍候</p>
        <div class="generate-progress"><span></span></div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.interview-page {
  background: linear-gradient(135deg, #1a1a2e 0%, #16213e 100%);
  min-height: 100vh;
  overflow-x: hidden;
}

/* ========== 布局 ========== */
.interview-layout {
  display: flex;
  gap: 20px;
  max-width: 1200px;
  margin: 0 auto;
  padding: 20px;
  min-height: 100vh;
}

.interview-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

/* ========== 顶部导航 ========== */
.interview-header {
  padding: 16px 24px;
  background: rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(10px);
  border-radius: var(--radius-lg);
  margin-bottom: 20px;
}

.header-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.back-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  color: rgba(255, 255, 255, 0.7);
  font-size: 14px;
  cursor: pointer;
  transition: var(--transition);
}

.back-btn:hover {
  color: white;
}

.interview-info {
  color: white;
}

.interview-info h2 {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 4px;
}

.interview-info p {
  font-size: 12px;
  opacity: 0.7;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}

.header-status-badge {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 12px;
  border-radius: var(--radius-round);
  font-size: 12px;
  color: white;
}

.header-status-badge.online {
  background: rgba(103, 194, 58, 0.2);
  border: 1px solid rgba(103, 194, 58, 0.5);
}

.header-status-badge.offline {
  background: rgba(245, 108, 108, 0.2);
  border: 1px solid rgba(245, 108, 108, 0.5);
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.header-status-badge.online .status-dot {
  background: #67c23a;
  box-shadow: 0 0 6px rgba(103, 194, 58, 0.6);
}

.header-status-badge.offline .status-dot {
  background: #f56c6c;
  box-shadow: 0 0 6px rgba(245, 108, 108, 0.6);
}

.timer {
  display: flex;
  align-items: center;
  gap: 8px;
  color: white;
  font-size: 14px;
}

.timer-icon {
  font-size: 18px;
}

.timer-time {
  font-family: monospace;
  font-weight: 600;
}

.question-count {
  padding: 8px 16px;
  background: rgba(255, 255, 255, 0.1);
  border-radius: var(--radius-round);
  color: white;
  font-size: 13px;
}

.end-btn {
  padding: 10px 20px;
  background: rgba(245, 108, 108, 0.2);
  border: 1px solid rgba(245, 108, 108, 0.5);
  border-radius: var(--radius-round);
  color: #f56c6c;
  font-size: 14px;
  cursor: pointer;
  transition: var(--transition);
}

.end-btn:hover {
  background: rgba(245, 108, 108, 0.3);
}

/* 进度面板 */
.progress-panel {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  flex-wrap: wrap;
}

.progress-item {
  display: flex;
  align-items: center;
  gap: 8px;
  color: rgba(255, 255, 255, 0.8);
  font-size: 13px;
}

.progress-item .label {
  color: rgba(255, 255, 255, 0.5);
}

.progress-item .value {
  font-weight: 600;
}

.progress-item .value.time-urgent {
  color: #f56c6c;
}

.progress-bar-wrapper {
  flex: 1;
  min-width: 120px;
  max-width: 200px;
}

.progress-bar-track {
  width: 100%;
  height: 6px;
  background: rgba(255, 255, 255, 0.1);
  border-radius: 3px;
  overflow: hidden;
}

.progress-bar-fill {
  height: 100%;
  background: linear-gradient(90deg, #667eea, #764ba2);
  border-radius: 3px;
  transition: width 0.5s ease;
}

.score-average {
  color: #e6a23c;
}

.score-average.high {
  color: #67c23a;
}

.score-average.low {
  color: #f56c6c;
}

.difficulty-tag {
  padding: 2px 10px;
  border-radius: var(--radius-round);
  font-size: 12px;
}

.difficulty-tag.easy {
  background: rgba(103, 194, 58, 0.2);
  color: #67c23a;
}

.difficulty-tag.medium {
  background: rgba(230, 162, 60, 0.2);
  color: #e6a23c;
}

.difficulty-tag.hard {
  background: rgba(245, 108, 108, 0.2);
  color: #f56c6c;
}

/* ========== 对话区域 ========== */
.chat-container {
  flex: 1;
  background: rgba(255, 255, 255, 0.05);
  backdrop-filter: blur(10px);
  border-radius: var(--radius-lg);
  padding: 24px;
  display: flex;
  flex-direction: column;
  margin-bottom: 20px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  position: relative;
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding-right: 10px;
  margin-bottom: 20px;
}

.chat-message {
  display: flex;
  gap: 12px;
  animation: fadeIn 0.3s ease;
}

.chat-message.ai {
  flex-direction: row;
}

.chat-message.user {
  flex-direction: row-reverse;
}

.message-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex-shrink: 0;
}

.chat-message.ai .message-avatar {
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.chat-message.user .message-avatar {
  background: linear-gradient(135deg, #4facfe 0%, #00f2fe 100%);
}

.message-content {
  max-width: 70%;
}

.message-bubble {
  padding: 14px 18px;
  border-radius: 16px;
  font-size: 15px;
  line-height: 1.7;
}

.chat-message.ai .message-bubble {
  background: rgba(255, 255, 255, 0.1);
  color: white;
  border-top-left-radius: 4px;
}

.chat-message.user .message-bubble {
  background: rgba(64, 158, 255, 0.3);
  color: white;
  border-top-right-radius: 4px;
  white-space: pre-wrap;
  word-break: break-word;
}

.message-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}

.message-time {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.4);
}

.chat-message.user .message-meta {
  justify-content: flex-end;
}

.message-score {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 10px;
  font-weight: 600;
}

.message-score.good {
  background: rgba(103, 194, 58, 0.2);
  color: #67c23a;
}

.message-score.medium {
  background: rgba(230, 162, 60, 0.2);
  color: #e6a23c;
}

.message-score.poor {
  background: rgba(245, 108, 108, 0.2);
  color: #f56c6c;
}

/* ========== 状态指示器 ========== */
.typing-indicator {
  display: none;
  align-items: center;
  gap: 12px;
  color: rgba(255, 255, 255, 0.5);
  font-size: 13px;
  padding: 10px 0;
}

.typing-indicator.show {
  display: flex;
}

.typing-dots {
  display: flex;
  gap: 4px;
}

.typing-dots span {
  width: 6px;
  height: 6px;
  background: rgba(255, 255, 255, 0.5);
  border-radius: 50%;
  animation: bounce 1.4s infinite ease-in-out;
}

.typing-dots span:nth-child(1) {
  animation-delay: 0s;
}

.typing-dots span:nth-child(2) {
  animation-delay: 0.2s;
}

.typing-dots span:nth-child(3) {
  animation-delay: 0.4s;
}

.typing-speed {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.35);
  padding: 2px 8px;
  background: rgba(255, 255, 255, 0.05);
  border-radius: 10px;
}

@keyframes bounce {
  0%,
  80%,
  100% {
    transform: translateY(0);
  }
  40% {
    transform: translateY(-8px);
  }
}

/* 分析加载状态 */
.analysis-loading {
  display: none;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  background: rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  color: rgba(255, 255, 255, 0.6);
  font-size: 13px;
  margin-bottom: 8px;
}

.analysis-loading.show {
  display: flex;
}

.analysis-loading .spinner {
  width: 16px;
  height: 16px;
  border: 2px solid rgba(255, 255, 255, 0.1);
  border-top: 2px solid #667eea;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* ========== 输入区域 ========== */
.chat-input {
  display: flex;
  gap: 12px;
  align-items: flex-end;
}

.input-wrapper {
  flex: 1;
  position: relative;
}

.chat-input textarea {
  width: 100%;
  padding: 16px 20px;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.2);
  border-radius: 20px;
  color: white;
  font-size: 15px;
  outline: none;
  transition: var(--transition);
  resize: none;
  min-height: 52px;
  max-height: 150px;
  font-family: inherit;
  line-height: 1.5;
}

.chat-input textarea::placeholder {
  color: rgba(255, 255, 255, 0.4);
}

.chat-input textarea:focus {
  border-color: rgba(64, 158, 255, 0.5);
  background: rgba(255, 255, 255, 0.15);
}

.chat-input textarea:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.voice-btn {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.2);
  color: white;
  font-size: 20px;
  cursor: pointer;
  transition: var(--transition);
  position: relative;
}

.voice-btn:hover {
  background: rgba(255, 255, 255, 0.2);
}

.voice-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.voice-btn.recording {
  background: rgba(245, 108, 108, 0.3);
  border-color: #f56c6c;
  animation: pulse-recording 1.5s infinite;
}

@keyframes pulse-recording {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(245, 108, 108, 0.4);
  }
  50% {
    box-shadow: 0 0 0 12px rgba(245, 108, 108, 0);
  }
}

.voice-btn .voice-tooltip {
  display: none;
  position: absolute;
  bottom: calc(100% + 10px);
  left: 50%;
  transform: translateX(-50%);
  background: rgba(0, 0, 0, 0.8);
  color: white;
  padding: 6px 14px;
  border-radius: 8px;
  font-size: 12px;
  white-space: nowrap;
  pointer-events: none;
}

.voice-btn .voice-tooltip::after {
  content: '';
  position: absolute;
  top: 100%;
  left: 50%;
  transform: translateX(-50%);
  border: 6px solid transparent;
  border-top-color: rgba(0, 0, 0, 0.8);
}

.voice-btn:hover .voice-tooltip {
  display: block;
}

/* TTS 重播按钮 */
.speak-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.15);
  border: 1px solid rgba(255, 255, 255, 0.2);
  cursor: pointer;
  font-size: 13px;
  transition: all 0.2s;
  flex-shrink: 0;
  margin-left: 8px;
  vertical-align: middle;
}

.speak-btn:hover {
  background: rgba(255, 255, 255, 0.3);
  transform: scale(1.1);
}

.speak-btn.speaking {
  background: rgba(103, 194, 58, 0.3);
  border-color: #67c23a;
  animation: speaking-pulse 1.2s infinite;
}

@keyframes speaking-pulse {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(103, 194, 58, 0.4);
  }
  50% {
    box-shadow: 0 0 0 8px rgba(103, 194, 58, 0);
  }
}

.message-bubble .speak-btn-wrap {
  float: right;
  margin-top: 2px;
}

/* TTS 朗读状态条 */
.tts-status {
  display: none;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  font-size: 12px;
  color: #67c23a;
  margin-top: 4px;
}

.tts-status.show {
  display: flex;
}

.tts-status .tts-wave {
  display: inline-flex;
  gap: 2px;
  align-items: flex-end;
  height: 14px;
}

.tts-status .tts-wave span {
  display: block;
  width: 3px;
  background: #67c23a;
  border-radius: 2px;
  animation: wave-bar 0.8s ease-in-out infinite;
}

.tts-status .tts-wave span:nth-child(1) {
  height: 6px;
  animation-delay: 0s;
}

.tts-status .tts-wave span:nth-child(2) {
  height: 10px;
  animation-delay: 0.15s;
}

.tts-status .tts-wave span:nth-child(3) {
  height: 4px;
  animation-delay: 0.3s;
}

.tts-status .tts-wave span:nth-child(4) {
  height: 8px;
  animation-delay: 0.45s;
}

@keyframes wave-bar {
  0%,
  100% {
    transform: scaleY(1);
  }
  50% {
    transform: scaleY(1.8);
  }
}

/* Header 语音开关 */
.voice-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: 20px;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.2);
  color: white;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s;
  user-select: none;
}

.voice-toggle:hover {
  background: rgba(255, 255, 255, 0.2);
}

.voice-toggle.off {
  opacity: 0.5;
}

.voice-toggle .toggle-dot {
  width: 20px;
  height: 12px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.3);
  position: relative;
  transition: background 0.3s;
}

.voice-toggle .toggle-dot::after {
  content: '';
  position: absolute;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: white;
  top: 1px;
  left: 1px;
  transition: transform 0.3s;
}

.voice-toggle:not(.off) .toggle-dot {
  background: #67c23a;
}

.voice-toggle:not(.off) .toggle-dot::after {
  transform: translateX(8px);
}

/* 录音中状态 - textarea 边框 */
.chat-input.recording-active textarea {
  border-color: #f56c6c !important;
  box-shadow: 0 0 0 3px rgba(245, 108, 108, 0.15);
}

.send-btn {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  border: none;
  color: white;
  font-size: 20px;
  cursor: pointer;
  transition: var(--transition);
}

.send-btn:hover {
  transform: scale(1.05);
  box-shadow: 0 4px 16px rgba(102, 126, 234, 0.4);
}

.send-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
  transform: none;
}

/* ========== 侧边栏 ========== */
.interview-sidebar {
  width: 280px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sidebar-panel {
  background: rgba(255, 255, 255, 0.08);
  backdrop-filter: blur(10px);
  border-radius: var(--radius-lg);
  border: 1px solid rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.sidebar-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
  color: white;
  font-size: 14px;
  font-weight: 600;
}

.sidebar-panel-header .toggle-btn {
  background: none;
  border: none;
  color: rgba(255, 255, 255, 0.5);
  cursor: pointer;
  font-size: 16px;
  transition: var(--transition);
}

.sidebar-panel-header .toggle-btn:hover {
  color: white;
}

.sidebar-panel-body {
  padding: 12px 16px;
  max-height: 400px;
  overflow-y: auto;
}

.sidebar-panel-body.collapsed {
  display: none;
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question-list-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  cursor: pointer;
  transition: var(--transition);
  color: rgba(255, 255, 255, 0.7);
  font-size: 13px;
  line-height: 1.4;
}

.question-list-item:hover {
  background: rgba(255, 255, 255, 0.08);
  color: white;
}

.question-list-item.current {
  background: rgba(102, 126, 234, 0.15);
  border: 1px solid rgba(102, 126, 234, 0.3);
  color: white;
}

.question-list-item .q-number {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
  background: rgba(255, 255, 255, 0.1);
}

.question-list-item.current .q-number {
  background: linear-gradient(135deg, #667eea, #764ba2);
}

.question-list-item .q-text {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.question-list-item .q-score {
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

.question-list-item .q-score.good {
  color: #67c23a;
}

.question-list-item .q-score.medium {
  color: #e6a23c;
}

.question-list-item .q-score.poor {
  color: #f56c6c;
}

.question-list-item .q-score.pending {
  color: rgba(255, 255, 255, 0.3);
}

/* 侧边栏评分统计 */
.sidebar-stats {
  padding: 12px 16px;
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.sidebar-stat-item {
  flex: 1;
  min-width: 60px;
  text-align: center;
}

.sidebar-stat-item .stat-value {
  font-size: 20px;
  font-weight: 700;
  color: white;
}

.sidebar-stat-item .stat-label {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.4);
  margin-top: 2px;
}

/* ========== 继续面试 / 报告生成弹窗 ========== */
.resume-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.6);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2000;
  backdrop-filter: blur(4px);
  animation: fadeIn 0.3s ease;
}

.resume-card {
  background: linear-gradient(135deg, #1e1e3f, #16213e);
  border: 1px solid rgba(255, 255, 255, 0.15);
  border-radius: 20px;
  padding: 36px;
  max-width: 420px;
  width: 90%;
  text-align: center;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.5);
  animation: fadeInUp 0.4s ease;
}

.resume-card .icon {
  font-size: 48px;
  margin-bottom: 16px;
}

.resume-card h3 {
  color: white;
  font-size: 18px;
  margin-bottom: 8px;
}

.resume-card p {
  color: rgba(255, 255, 255, 0.6);
  font-size: 14px;
  margin-bottom: 8px;
}

.resume-card .resume-detail {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.4);
  margin-bottom: 24px;
}

.resume-card .resume-actions {
  display: flex;
  gap: 12px;
  justify-content: center;
}

.resume-card .resume-actions button {
  padding: 12px 28px;
  border-radius: var(--radius-round);
  border: none;
  font-size: 15px;
  cursor: pointer;
  transition: var(--transition);
}

.resume-card .resume-actions .btn-continue {
  background: linear-gradient(135deg, #667eea, #764ba2);
  color: white;
}

.resume-card .resume-actions .btn-continue:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 20px rgba(102, 126, 234, 0.4);
}

.resume-card .resume-actions .btn-restart {
  background: rgba(255, 255, 255, 0.1);
  color: white;
}

.resume-card .resume-actions .btn-restart:hover {
  background: rgba(255, 255, 255, 0.2);
}

.generate-progress {
  height: 6px;
  margin-top: 20px;
  background: rgba(255, 255, 255, 0.1);
  border-radius: 3px;
  overflow: hidden;
}

.generate-progress span {
  display: block;
  width: 45%;
  height: 100%;
  background: linear-gradient(90deg, #667eea, #764ba2);
  border-radius: 3px;
  animation: generate-slide 1.1s ease-in-out infinite;
}

@keyframes generate-slide {
  0% {
    transform: translateX(-110%);
  }
  100% {
    transform: translateX(280%);
  }
}

@keyframes fadeInUp {
  from {
    opacity: 0;
    transform: translateY(30px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

/* ========== 滚动条 ========== */
.chat-messages::-webkit-scrollbar,
.sidebar-panel-body::-webkit-scrollbar {
  width: 6px;
}

.chat-messages::-webkit-scrollbar-track,
.sidebar-panel-body::-webkit-scrollbar-track {
  background: transparent;
}

.chat-messages::-webkit-scrollbar-thumb,
.sidebar-panel-body::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.15);
  border-radius: 3px;
}

.chat-messages::-webkit-scrollbar-thumb:hover,
.sidebar-panel-body::-webkit-scrollbar-thumb:hover {
  background: rgba(255, 255, 255, 0.25);
}

/* ========== 响应式 ========== */
@media (max-width: 900px) {
  .interview-layout {
    flex-direction: column;
    padding: 12px;
    gap: 12px;
  }

  .interview-sidebar {
    width: 100%;
    flex-direction: row;
    flex-wrap: wrap;
  }

  .sidebar-panel {
    flex: 1;
    min-width: 0;
  }

  .message-content {
    max-width: 85%;
  }

  .interview-header {
    padding: 12px 16px;
  }

  .header-top {
    flex-direction: column;
    align-items: stretch;
  }

  .header-right {
    justify-content: space-between;
  }

  .progress-panel {
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
  }

  .progress-bar-wrapper {
    max-width: none;
  }

  .sidebar-panel-body {
    max-height: 200px;
  }

  .chat-container {
    padding: 16px;
  }
}

@media (max-width: 480px) {
  .interview-layout {
    padding: 8px;
  }

  .header-right {
    gap: 8px;
  }

  .question-count {
    padding: 4px 10px;
    font-size: 12px;
  }

  .end-btn {
    padding: 6px 14px;
    font-size: 12px;
  }

  .timer {
    font-size: 12px;
  }

  .chat-input textarea {
    padding: 12px 16px;
    font-size: 14px;
    min-height: 44px;
  }

  .voice-btn,
  .send-btn {
    width: 44px;
    height: 44px;
    font-size: 16px;
  }

  .message-content {
    max-width: 90%;
  }

  .message-bubble {
    padding: 10px 14px;
    font-size: 14px;
  }

  .resume-card {
    padding: 24px 20px;
  }

  .resume-card .resume-actions {
    flex-direction: column;
  }
}
</style>
