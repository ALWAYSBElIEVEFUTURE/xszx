// AI 模拟面试专属 Mock 数据与纯函数工具（题库、评分配置、报告生成、会话存储、每日配额）
// 后续接入真实接口时，仅需将页面中对本文件函数的调用替换为 api 层请求。
import { PortalData, getSubjectById } from '@/store/portalData'

export type DifficultyKey = 'easy' | 'medium' | 'hard'

export interface InterviewConfig {
  subjectId: string
  subjectName: string
  difficulty: DifficultyKey
  questionCount: number
  timeoutSeconds: number
}

export interface InterviewQuestion {
  /** 侧边栏题目简称 */
  label: string
  /** AI 读题前的过渡语 */
  lead: string
  /** 题干（不含过渡语） */
  question: string
  /** 评分用关键词 */
  keywords: string[]
  /** 参考回答（用于 Mock 展示与降级说明） */
  sampleAnswer: string
}

export interface InterviewMessage {
  id: string
  type: 'ai' | 'user'
  /** AI 消息允许包含 <br> / <strong>（仅来自受信任的 Mock 数据） */
  content: string
  score?: number | null
  time: string
  /** AI 提问消息对应的题目下标 */
  questionIndex?: number
}

export interface InterviewSessionSnapshot {
  messages: InterviewMessage[]
  currentQuestionIndex: number
  responseIndex: number
  seconds: number
  questionElapsed: number
  scores: number[]
  answers: string[]
  questionLabels: string[]
  finished: boolean
  config?: InterviewConfig
  timestamp: number
}

export interface ReportQuestionReview {
  order: number
  questionText: string
  studentAnswer: string
  score: number
  feedback: string
}

export interface InterviewReportPayload {
  id: string
  subjectId: string
  subjectName: string
  difficulty: DifficultyKey
  difficultyLabel: string
  questionCount: number
  answeredCount: number
  /** 百分制综合评分（0-100） */
  overallScore: number
  /** 十分制平均分（0-10） */
  averageScore: number
  durationSeconds: number
  completedAt: string
  dimensions: { name: string; score: number }[]
  strengths: string[]
  weaknesses: string[]
  suggestions: string[]
  improveCards: { icon: string; title: string; description: string }[]
  questionReviews: ReportQuestionReview[]
  /** 快照题占比（Mock：20% 由 AI 补生成） */
  aiCoverage: number
}

// ============================================================
// 常量
// ============================================================
export const DAILY_INTERVIEW_QUOTA = 5
export const DEFAULT_INTERVIEW_TIMEOUT_SECONDS = 300
export const QUESTION_COUNT_OPTIONS = [3, 5, 8, 10, 15]
export const INTERVIEW_SESSION_KEY = 'currentInterview'
export const INTERVIEW_CONFIG_STORAGE_KEY = 'interviewConfig'
export const INTERVIEW_REPORT_STORAGE_KEY = 'interviewReport'
/** 与配置页 AiConfigView 共用同一配额存储键，避免重复扣减 */
export const INTERVIEW_QUOTA_STORAGE_PREFIX = 'ys_interview_quota_used_'

export const DEFAULT_CONFIG: InterviewConfig = {
  subjectId: 'subj001',
  subjectName: 'AI应用与智能体开发',
  difficulty: 'medium',
  questionCount: 10,
  timeoutSeconds: DEFAULT_INTERVIEW_TIMEOUT_SECONDS
}

export const DIFFICULTY_LABEL: Record<DifficultyKey, string> = {
  easy: '简单',
  medium: '中等',
  hard: '困难'
}

/** 原型配置页 data-direction 编码 → 学科（与 MockData.subjects 保持一致） */
export const DIRECTION_SUBJECT_MAP: Record<string, { id: string; name: string }> = {
  ai_app: { id: 'subj001', name: 'AI应用与智能体开发' },
  ai_model: { id: 'subj006', name: 'AI大模型开发' },
  ai_embodied: { id: 'subj010', name: 'AI具身智能机器人开发' },
  ai_embedded: { id: 'subj009', name: 'AI嵌入式_机器人开发' },
  ai_test: { id: 'subj007', name: 'AI测试' },
  ai_ops: { id: 'subj008', name: 'AI运维' },
  ai_visual: { id: 'subj011', name: 'AI视觉设计' },
  ai_video: { id: 'subj012', name: 'AI视频与短剧创作' }
}

/** 开场示例中用户自我介绍（还原原型） */
export const SAMPLE_INTRO_ANSWER =
  '面试官您好，我有2年的AI应用开发经验。主要技术栈是LangChain、RAG检索增强、大模型API调用、向量数据库。在上一家公司主要负责智能客服系统的开发，使用过Agent框架和Prompt工程来实现多轮对话。'

/** 超时未作答时写入对话区的占位内容 */
export const TIMEOUT_ANSWER_TEXT = '（本题作答超时，未作答）'

/** 浏览器不支持语音识别时的模拟识别文案（还原原型） */
export const SIMULATED_VOICE_TEXTS: string[] = [
  '我认为分布式锁的核心是保证互斥性和安全性，我们使用的是Redis的SET命令配合Lua脚本实现。',
  '索引失效的情况主要有左模糊查询、对索引列使用函数、OR条件包含非索引列等。',
  '秒杀系统的核心是限流和削峰，通过Redis预减库存和消息队列异步处理来保证系统稳定性。'
]

// ============================================================
// 题库（前 10 题还原原型 aiResponses，11~15 题取自面试题库 Mock）
// ============================================================
export const QUESTION_POOL: InterviewQuestion[] = [
  {
    label: 'Redis分布式锁的实现方案',
    lead: '很好的介绍。我注意到你提到了分布式锁，请问：',
    question: '在你的项目中，Redis分布式锁是如何实现的？使用的是什么方案？有什么注意事项？',
    keywords: ['Redis', 'SET', 'Lua', 'SETNX', '超时', 'Redisson', '看门狗', '过期', '续期'],
    sampleAnswer:
      '我们项目中使用的是Redis的SETNX命令结合Lua脚本来实现分布式锁。具体方案是：通过SET key value NX EX 30设置锁，使用Lua脚本保证原子性解锁。需要注意设置合理的超时时间，防止死锁；还要考虑锁的续期问题，我们使用了Redisson的看门狗机制自动续期。'
  },
  {
    label: 'MySQL索引失效的场景',
    lead: '回答得不错。接下来我想问一下：',
    question: 'MySQL中什么情况下索引会失效？如何避免？请结合实际场景说明。',
    keywords: ['索引', 'LIKE', '模糊', '函数', 'OR', '隐式转换', '联合索引', '最左'],
    sampleAnswer:
      'MySQL索引失效的常见情况有：1) 使用LIKE左模糊匹配，如%keyword；2) 对索引列使用函数或运算，如WHERE UPPER(name)=\'TOM\'；3) OR条件中有非索引列；4) 类型隐式转换，如字符串列用数字查询。避免方法主要是注意SQL写法，尽量不使用函数和左模糊。'
  },
  {
    label: '秒杀系统的高可用与一致性',
    lead: '你的理解很到位。',
    question: '如果让你设计一个秒杀系统，你会如何保证系统的高可用和数据一致性？',
    keywords: ['限流', 'Redis', '预减', '库存', 'Lua', '消息队列', '异步', '削峰', '集群', '熔断'],
    sampleAnswer:
      '我会从以下几个方面设计秒杀系统：1) 前端做限流，按钮置灰和验证码；2) Nginx层面做IP限流；3) Redis预减库存，使用Lua脚本保证原子性；4) 异步削峰，使用消息队列处理下单请求；5) 数据库层面乐观锁更新库存。保证高可用通过集群部署、熔断降级和服务隔离来实现。'
  },
  {
    label: 'Spring Boot自动配置原理',
    lead: '非常好的思路。下一个问题：',
    question: '请解释一下Spring Boot的自动配置原理，以及如何自定义一个Starter？',
    keywords: ['EnableAutoConfiguration', 'SpringFactoriesLoader', 'spring.factories', 'Conditional', 'Starter', '自动配置'],
    sampleAnswer:
      'Spring Boot的自动配置原理是基于@EnableAutoConfiguration注解，通过SpringFactoriesLoader加载META-INF/spring.factories文件中的配置类。每个配置类通过@Conditional系列注解判断是否生效。自定义Starter需要：1) 创建自动配置类；2) 在spring.factories中注册；3) 提供配置属性类供用户自定义。'
  },
  {
    label: 'JVM内存区域划分',
    lead: '不错。继续：',
    question: 'JVM的内存区域是如何划分的？哪些区域是线程私有的？哪些是共享的？',
    keywords: ['程序计数器', '虚拟机栈', '本地方法栈', '堆', '方法区', '元空间', '线程私有', '共享'],
    sampleAnswer:
      'JVM内存区域分为：1) 程序计数器(私有)；2) 虚拟机栈(私有)；3) 本地方法栈(私有)；4) 堆(共享)；5) 方法区(共享，JDK8后元空间实现)。其中堆是GC管理的主要区域，又分为新生代和老年代。'
  },
  {
    label: '微服务架构与Spring Cloud',
    lead: '回答得很好。',
    question: '请谈谈你对微服务架构的理解，以及Spring Cloud中常用的组件有哪些？',
    keywords: ['微服务', 'Nacos', 'Eureka', 'Gateway', 'Feign', 'Sentinel', 'Hystrix', '配置中心', '链路追踪'],
    sampleAnswer:
      '微服务架构是将单一应用拆分为多个小型服务，每个服务独立部署、独立运行。Spring Cloud常用组件包括：Eureka/Nacos(服务注册发现)、Gateway(网关)、Ribbon/Feign(负载均衡/远程调用)、Sentinel/Hystrix(熔断降级)、Sleuth(链路追踪)、Config/Nacos(配置中心)。'
  },
  {
    label: 'ConcurrentHashMap实现区别',
    lead: '好的，下一个问题：',
    question: 'ConcurrentHashMap在JDK 1.7和1.8中的实现有什么区别？它是如何保证线程安全的？',
    keywords: ['Segment', '分段锁', 'CAS', 'synchronized', '红黑树', '链表', '桶', '线程安全'],
    sampleAnswer:
      'JDK 1.7的ConcurrentHashMap使用Segment分段锁机制，默认16个Segment，每个Segment继承ReentrantLock。JDK 1.8改用CAS+synchronized，锁的粒度更细，只锁数组的每个桶节点。当链表长度超过8时转为红黑树，查询效率从O(n)提升到O(log n)。'
  },
  {
    label: 'MySQL的MVCC机制',
    lead: '很有深度。继续：',
    question: '请详细说说MySQL的MVCC机制是如何实现的？它解决了什么问题？',
    keywords: ['MVCC', 'DB_TRX_ID', '回滚指针', 'ReadView', '可见性', '快照', '脏读', '不可重复读'],
    sampleAnswer:
      'MVCC(Multi-Version Concurrency Control)通过每行记录的隐藏列实现：DB_TRX_ID(事务ID)、DB_ROLL_PTR(回滚指针)、DB_ROW_ID(行ID)。在REPEATABLE READ级别下，事务启动时创建ReadView，通过可见性算法判断数据版本是否可见。它解决了脏读和不可重复读问题。'
  },
  {
    label: 'Redis持久化RDB与AOF',
    lead: '不错。',
    question: 'Redis的持久化方式RDB和AOF有什么区别？实际项目中应该如何选择？',
    keywords: ['RDB', 'AOF', '快照', '日志', '混合持久化', '数据丢失', '恢复'],
    sampleAnswer:
      'RDB是定时快照方式，生成dump.rdb文件，适合备份和灾难恢复，但可能丢失最后一次快照后的数据。AOF是追加写日志，记录每条写命令，数据更完整但文件更大。实际项目中通常两者结合使用：RDB做冷备，AOF保证数据安全。Redis 4.0后支持混合持久化。'
  },
  {
    label: 'HTTP请求完整过程',
    lead: '很好。最后一个问题：',
    question: '请描述一下一次完整的HTTP请求从浏览器到服务器的全过程，涉及哪些网络协议和组件？',
    keywords: ['DNS', 'TCP', '三次握手', 'HTTP', 'HTTPS', 'TLS', 'DOM', '渲染', '响应'],
    sampleAnswer:
      '完整过程：1) 浏览器解析URL，进行DNS解析获取IP；2) 建立TCP连接(三次握手)；3) 如果是HTTPS则进行TLS握手；4) 浏览器发送HTTP请求；5) 服务器处理请求并返回HTTP响应；6) 浏览器解析HTML，构建DOM树；7) 加载CSS、JS等资源；8) 渲染页面。涉及DNS、TCP/IP、HTTP/HTTPS、TLS等协议。'
  },
  {
    label: 'LangChain中Chain与Agent的区别',
    lead: '很好，我们换一个方向：',
    question: 'LangChain 里的 Chain 和 Agent 有什么本质区别？分别适合什么场景？',
    keywords: ['Chain', 'Agent', '固定', '确定性', '工具', '模型决策', '运行时', '灵活'],
    sampleAnswer:
      'Chain 的调用路径在编码时就固定了，是确定性的流水线；Agent 把「下一步调什么工具」交给模型决策，路径是运行时产生的，更灵活但更难控。'
  },
  {
    label: 'RAG检索增强的完整链路',
    lead: '思路很清晰。继续：',
    question: 'RAG 的完整链路包含哪几个阶段？每个阶段最常见的坑是什么？',
    keywords: ['解析', '分片', '向量化', '入库', '检索', '重排', '生成', '上下文'],
    sampleAnswer:
      '离线建库（解析、分片、向量化、入库）和在线检索（改写查询、召回、重排、拼装上下文、生成）。常见坑：分片切断了语义、只做向量召回漏掉关键词匹配、召回内容超长导致中间信息被忽略。'
  },
  {
    label: 'Transformer自注意力机制',
    lead: '不错，来一道大模型基础题：',
    question: 'Transformer 的自注意力机制是怎么算出注意力权重的？为什么要除以根号 dk？',
    keywords: ['Q', 'K', 'V', '点积', 'Softmax', '缩放', '根号', '梯度', '加权求和'],
    sampleAnswer:
      '用 Q 与 K 做点积得到相似度分数，除以根号 dk 做缩放，再经 Softmax 归一化成权重，最后对 V 加权求和。缩放是为了避免维度升高后点积数值过大、Softmax 梯度趋近于 0。'
  },
  {
    label: 'Function Calling与ReAct的区别',
    lead: '有想法。下一个问题：',
    question: 'Function Calling 和 ReAct 提示的区别是什么？工程上更推荐哪个？',
    keywords: ['Function Calling', 'ReAct', '提示词', '动作', '解析', '结构化', '原生', '可靠性'],
    sampleAnswer:
      'ReAct 靠提示词让模型输出「思考 + 动作」文本，再由代码解析，格式易漂移；Function Calling 由模型原生输出结构化的工具调用参数，解析可靠。工程上优先用原生 Function Calling。'
  },
  {
    label: 'Agent工具调用死循环排查',
    lead: '很好。最后一个问题：',
    question: 'Agent 调用工具时陷入死循环，你会从哪些地方排查？',
    keywords: ['最大迭代', '轮次', '错误', '终止条件', '重复调用', '去重', '工具描述', '状态'],
    sampleAnswer:
      '限制最大迭代轮次；检查工具返回是否把错误吞掉导致模型看不到失败；在提示词里给出终止条件；对重复的相同调用做去重拦截；观察是不是工具描述太模糊让模型反复试探。'
  }
]

// ============================================================
// 配置解析（兼容 query / sessionStorage / 原型字段）
// ============================================================
type RawConfig = Record<string, unknown>

interface SubjectOption {
  id: string
  name: string
}

const SUBJECT_FIELDS = ['subjectId', 'subjectName', 'subject', 'direction']

function isFilled(value: unknown): boolean {
  return value !== undefined && value !== null && String(value).trim() !== ''
}

function normalizeRaw(source: Record<string, unknown> | null | undefined): RawConfig | null {
  if (!source || typeof source !== 'object') return null
  const result: RawConfig = {}
  Object.keys(source).forEach((key) => {
    const value = source[key]
    if (Array.isArray(value)) {
      if (value.length > 0 && value[0] !== null && value[0] !== undefined) {
        result[key] = value[0]
      }
    } else if (value !== undefined && value !== null) {
      result[key] = value
    }
  })
  return result
}

function hasSubjectFields(source: RawConfig | null | undefined): boolean {
  if (!source) return false
  return SUBJECT_FIELDS.some((key) => isFilled(source[key]))
}

function pickRaw(sources: Array<RawConfig | null | undefined>, keys: string[]): unknown {
  for (const source of sources) {
    if (!source) continue
    for (const key of keys) {
      if (isFilled(source[key])) return source[key]
    }
  }
  return undefined
}

function getMockSubjects(): SubjectOption[] {
  const raw = (PortalData as unknown as { subjects?: SubjectOption[] }).subjects
  return Array.isArray(raw) ? raw : []
}

export function normalizeDifficulty(value: unknown): DifficultyKey {
  if (typeof value === 'number') {
    if (value === 1) return 'easy'
    if (value === 3) return 'hard'
    return 'medium'
  }
  const text = String(value ?? '').trim().toLowerCase()
  if (['easy', '1', '简单', '基础'].includes(text)) return 'easy'
  if (['hard', '3', '困难', '高级'].includes(text)) return 'hard'
  if (['medium', '2', '中等', '进阶'].includes(text)) return 'medium'
  return DEFAULT_CONFIG.difficulty
}

export function clampQuestionCount(value: unknown): number {
  const n = Number(value)
  if (!Number.isFinite(n)) return DEFAULT_CONFIG.questionCount
  const intValue = Math.floor(n)
  if (intValue < 1) return DEFAULT_CONFIG.questionCount
  return Math.min(QUESTION_POOL.length, intValue)
}

function resolveTimeoutSeconds(query: RawConfig | null, stored: RawConfig | null, fallback: InterviewConfig | null): number {
  const direct = pickRaw([query, stored], ['timeoutSeconds', 'timeout'])
    ?? (fallback ? fallback.timeoutSeconds : undefined)
  if (isFilled(direct)) {
    const n = Number(direct)
    if (Number.isFinite(n) && n > 0) return Math.max(30, Math.min(3600, Math.floor(n)))
  }
  const minutes = pickRaw([query, stored], ['timeoutMinutes'])
  if (isFilled(minutes)) {
    const n = Number(minutes)
    if (Number.isFinite(n) && n > 0) return Math.max(30, Math.min(3600, Math.round(n * 60)))
  }
  return DEFAULT_INTERVIEW_TIMEOUT_SECONDS
}

function resolveSubject(
  query: RawConfig | null,
  stored: RawConfig | null,
  fallback: InterviewConfig | null
): { subjectId: string; subjectName: string } {
  const fallbackSource: RawConfig | null = fallback
    ? { subjectId: fallback.subjectId, subjectName: fallback.subjectName }
    : null
  const source = [query, stored, fallbackSource].find((item) => hasSubjectFields(item)) ?? {}

  const rawSubjectId = isFilled(source.subjectId) ? String(source.subjectId).trim() : ''
  const rawSubjectName = isFilled(source.subjectName)
    ? String(source.subjectName).trim()
    : isFilled(source.subject)
      ? String(source.subject).trim()
      : ''
  const direction = isFilled(source.direction) ? String(source.direction).trim() : ''
  const directionEntry = direction ? DIRECTION_SUBJECT_MAP[direction] : undefined
  const subjects = getMockSubjects()

  let subjectId = ''
  let subjectName = ''

  if (rawSubjectId) {
    subjectId = rawSubjectId
    const byId = getSubjectById(rawSubjectId) as SubjectOption | null
    subjectName = byId?.name || rawSubjectName || directionEntry?.name || ''
  } else if (rawSubjectName) {
    subjectName = rawSubjectName
    const byName = subjects.find((item) => item.name === rawSubjectName)
    if (byName) {
      subjectId = byName.id
    } else if (directionEntry && directionEntry.name === rawSubjectName) {
      subjectId = directionEntry.id
    }
  } else if (direction) {
    const byName = subjects.find((item) => item.name === direction)
    if (byName) {
      subjectId = byName.id
      subjectName = byName.name
    } else if (directionEntry) {
      subjectId = directionEntry.id
      subjectName = directionEntry.name
    }
  }

  if (!subjectName && subjectId) {
    const byId = getSubjectById(subjectId) as SubjectOption | null
    subjectName = byId?.name || ''
  }
  if (!subjectName) subjectName = DEFAULT_CONFIG.subjectName
  if (!subjectId) {
    const byName = subjects.find((item) => item.name === subjectName)
    subjectId = byName?.id || DEFAULT_CONFIG.subjectId
  }
  return { subjectId, subjectName }
}

/**
 * 解析面试配置。优先级：route.query > sessionStorage.interviewConfig > 上次会话保存的配置 > 默认配置。
 * 兼容原型字段 direction/difficulty/questionCount/timeout 与接口字段 subjectId/subjectName/count/timeoutMinutes。
 */
export function resolveInterviewConfig(
  queryInput?: Record<string, unknown> | null,
  storedInput?: Record<string, unknown> | null,
  fallback?: InterviewConfig | null
): InterviewConfig {
  const query = normalizeRaw(queryInput)
  const stored = normalizeRaw(storedInput)
  const { subjectId, subjectName } = resolveSubject(query, stored, fallback ?? null)
  const difficultyRaw = pickRaw([query, stored], ['difficulty']) ?? (fallback ? fallback.difficulty : undefined)
  const countRaw = pickRaw([query, stored], ['questionCount', 'count']) ?? (fallback ? fallback.questionCount : undefined)
  return {
    subjectId,
    subjectName,
    difficulty: normalizeDifficulty(difficultyRaw),
    questionCount: clampQuestionCount(countRaw),
    timeoutSeconds: resolveTimeoutSeconds(query, stored, fallback ?? null)
  }
}

/** 读取配置页写入 sessionStorage 的 interviewConfig（兼容损坏数据） */
export function readStoredInterviewConfig(): Record<string, unknown> | null {
  try {
    const raw = sessionStorage.getItem(INTERVIEW_CONFIG_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : null
  } catch {
    return null
  }
}

export function getInterviewQuestions(count: number): InterviewQuestion[] {
  const total = clampQuestionCount(count)
  return QUESTION_POOL.slice(0, total).map((item) => ({ ...item, keywords: [...item.keywords] }))
}

// ============================================================
// 评分与报告 Mock
// ============================================================
export function scoreInterviewAnswer(answer: string, question: InterviewQuestion, timedOut = false): number {
  if (timedOut) return 0
  const text = answer.trim()
  if (!text) return 0
  const length = text.length
  let score = 4
  if (length >= 15) score += 1
  if (length >= 50) score += 1.5
  if (length >= 120) score += 1.5
  if (length >= 220) score += 1
  const lowerText = text.toLowerCase()
  const matched = question.keywords.filter((keyword) => lowerText.includes(keyword.toLowerCase())).length
  score += Math.min(1.5, matched * 0.5)
  if (length < 8) score -= 1
  return Math.max(0, Math.min(10, Math.round(score)))
}

export function clampScore(score: number): number {
  if (!Number.isFinite(score)) return 0
  return Math.max(0, Math.min(10, Math.round(score)))
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

export function formatClock(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds))
  const minutes = Math.floor(safe / 60)
  const seconds = safe % 60
  return `${pad2(minutes)}:${pad2(seconds)}`
}

function formatDateTime(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}:${pad2(date.getSeconds())}`
}

function buildQuestionFeedback(score: number, answered: boolean): string {
  if (!answered) return '本题未作答（或作答超时），建议先梳理该题核心思路，再尝试完整作答。'
  if (score >= 8) return '回答完整、重点突出，能够结合原理和实际场景展开，表现很好。'
  if (score >= 6) return '回答基本正确，核心思路清晰，建议补充关键实现细节和注意事项。'
  if (score > 0) return '回答方向正确但不够完整，建议围绕考察要点分点作答，并补充实践案例。'
  return '本题得分较低，建议课后系统复习相关知识点，整理答题框架后再次练习。'
}

export interface BuildReportInput {
  config: InterviewConfig
  questions: InterviewQuestion[]
  scores: number[]
  answers: string[]
  durationSeconds: number
}

export function buildInterviewReport(input: BuildReportInput): InterviewReportPayload {
  const { config, questions, scores, answers, durationSeconds } = input
  const total = config.questionCount
  const questionReviews: ReportQuestionReview[] = []
  let scoreSum = 0
  let answeredCount = 0

  for (let index = 0; index < total; index++) {
    const question = questions[index]
    const hasScore = index < scores.length && Number.isFinite(scores[index])
    const score = hasScore ? clampScore(scores[index]) : 0
    const studentAnswer = hasScore ? (answers[index] ?? '') : ''
    const hasAnswerText = hasScore && studentAnswer.trim() !== ''
    if (hasScore) answeredCount++
    scoreSum += score
    questionReviews.push({
      order: index + 1,
      questionText: question?.question ?? `问题 ${index + 1}`,
      studentAnswer,
      score,
      feedback: buildQuestionFeedback(score, hasAnswerText)
    })
  }

  // 未作答题目保证得 0 分（P-I04 口径），综合分按总题数折算为百分制
  const averageScore = total > 0 ? Number((scoreSum / total).toFixed(1)) : 0
  const overallScore = total > 0 ? Math.round((scoreSum / total) * 10) : 0
  const base = averageScore

  const dimensionOffsets: Array<{ name: string; offset: number }> = [
    { name: '专业知识', offset: 0 },
    { name: '逻辑表达', offset: 0.3 },
    { name: '项目经验', offset: -0.2 },
    { name: '问题解决', offset: 0.2 },
    { name: '沟通表达', offset: 0.4 },
    { name: '学习潜力', offset: -0.1 }
  ]
  const dimensions = dimensionOffsets.map(({ name, offset }) => ({
    name,
    score: Number(Math.max(0, Math.min(10, base + offset)).toFixed(1))
  }))

  let strengths: string[]
  let weaknesses: string[]
  let suggestions: string[]
  if (base >= 8) {
    strengths = [
      '专业基础扎实，能够准确抓住题目的核心考察点',
      '回答条理清晰，善于结合项目经验展开说明',
      '知识面较广，技术方案表述完整且有实践支撑'
    ]
    weaknesses = [
      '部分回答细节略多，可进一步提炼核心结论',
      '个别问题可补充量化指标与落地效果数据'
    ]
    suggestions = [
      '保持当前的答题节奏，继续拓展高难度与架构设计类题目',
      '回答时采用「结论先行 + 分点展开 + 案例佐证」结构，让表达更精炼',
      '针对薄弱维度补充真实项目复盘，沉淀可复用的答题素材',
      '面试前快速回顾近期项目中的技术选型与踩坑经验，提升临场表达深度'
    ]
  } else if (base >= 6) {
    strengths = [
      '对基础概念有一定掌握，能够给出基本正确的思路',
      '愿意结合具体场景分析问题，具备一定的工程思维'
    ]
    weaknesses = [
      '部分回答停留在概念层面，缺少实现细节与权衡分析',
      '答题结构不够稳定，关键要点容易遗漏'
    ]
    suggestions = [
      '按「是什么 - 为什么 - 怎么做 - 注意事项」四步法梳理高频面试题',
      '针对每道题补充 1 个真实项目案例，提升回答说服力',
      '重点复习得分较低的题目涉及的知识点，并动手验证关键结论',
      '进行限时模拟练习，训练在 5 分钟内组织完整答案的能力'
    ]
  } else {
    strengths = [
      '已完成本次模拟面试，对自身薄弱环节有了清晰认识',
      '部分题目能够说出基础概念，具备继续提升的基础'
    ]
    weaknesses = [
      '核心知识点掌握不够牢固，回答缺少关键要点',
      '表达不够完整，难以支撑面试官进一步追问'
    ]
    suggestions = [
      '先系统学习对应学科的课程内容，打牢核心概念基础',
      '整理高频面试题清单，逐题写下答题提纲并进行口述练习',
      '结合课程案例动手实践，把知识点转化为可讲述的项目经验',
      '建议先完成专项练习与错题复习，再进行下一次模拟面试'
    ]
  }

  return {
    id: `rpt_${Date.now()}`,
    subjectId: config.subjectId,
    subjectName: config.subjectName,
    difficulty: config.difficulty,
    difficultyLabel: DIFFICULTY_LABEL[config.difficulty],
    questionCount: total,
    answeredCount,
    overallScore,
    averageScore,
    durationSeconds: Math.max(0, Math.floor(durationSeconds)),
    completedAt: formatDateTime(new Date()),
    dimensions,
    strengths,
    weaknesses,
    suggestions,
    improveCards: [
      {
        icon: '📝',
        title: '推荐题目',
        description: '优先练习本次得分较低的同类题目，重点训练答题结构与关键要点的完整性。'
      },
      {
        icon: '📚',
        title: '推荐课程',
        description: '回到对应学科的学习路线，复习与薄弱维度相关的课程章节并完成配套练习。'
      },
      {
        icon: '🔁',
        title: '推荐再次面试',
        description: '针对本次暴露的问题进行专项准备后，再开启一场同方向面试检验提升效果。'
      }
    ],
    questionReviews,
    aiCoverage: 0.2
  }
}

// ============================================================
// 本地会话持久化 & 每日配额
// ============================================================
export function loadInterviewSession(): InterviewSessionSnapshot | null {
  try {
    const raw = localStorage.getItem(INTERVIEW_SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') return null
    return parsed as InterviewSessionSnapshot
  } catch {
    return null
  }
}

export function saveInterviewSession(snapshot: InterviewSessionSnapshot): void {
  try {
    localStorage.setItem(INTERVIEW_SESSION_KEY, JSON.stringify(snapshot))
  } catch {
    // localStorage 满或不可用时静默失败
  }
}

export function clearInterviewSession(): void {
  try {
    localStorage.removeItem(INTERVIEW_SESSION_KEY)
  } catch {
    // ignore
  }
}

export function saveInterviewReport(report: InterviewReportPayload): void {
  try {
    sessionStorage.setItem(INTERVIEW_REPORT_STORAGE_KEY, JSON.stringify(report))
  } catch {
    // ignore
  }
}

export function loadInterviewReport(): InterviewReportPayload | null {
  try {
    const raw = sessionStorage.getItem(INTERVIEW_REPORT_STORAGE_KEY)
    if (!raw) return null
    return JSON.parse(raw) as InterviewReportPayload
  } catch {
    return null
  }
}

/** 当日配额存储键（与配置页一致的 YYYYMMDD 自然日） */
function getQuotaStorageKey(): string {
  const now = new Date()
  return `${INTERVIEW_QUOTA_STORAGE_PREFIX}${now.getFullYear()}${pad2(now.getMonth() + 1)}${pad2(now.getDate())}`
}

function readUsedQuota(): number {
  try {
    const raw = localStorage.getItem(getQuotaStorageKey())
    const value = Number(raw)
    if (!Number.isFinite(value)) return 0
    return Math.min(DAILY_INTERVIEW_QUOTA, Math.max(0, Math.floor(value)))
  } catch {
    return 0
  }
}

export function getRemainingInterviewQuota(): number {
  return Math.max(0, DAILY_INTERVIEW_QUOTA - readUsedQuota())
}

/** 发起新面试前扣减一次当日配额；返回是否扣减成功（与配置页共用存储键） */
export function consumeInterviewQuota(): boolean {
  const used = readUsedQuota()
  if (used >= DAILY_INTERVIEW_QUOTA) return false
  try {
    localStorage.setItem(getQuotaStorageKey(), String(used + 1))
  } catch {
    // localStorage 不可用时仅按内存放行
  }
  return true
}
