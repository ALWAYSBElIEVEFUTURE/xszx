import { reactive } from 'vue'
import { portalApi } from '@/api/portal'
import { getAccessToken } from '@/utils/token'

/**
 * 学员端业务数据（全部来自后端管理后台数据，不再使用 MockData）。
 * 视图通过同步辅助函数读取，数据在路由守卫进入页面前完成加载。
 */
export const PortalData = reactive({
  subjects: [] as Array<Record<string, any>>,
  courses: [] as Array<Record<string, any>>,
  routes: [] as Array<Record<string, any>>,
  questions: [] as Array<Record<string, any>>,
  wrongQuestions: [] as Array<Record<string, any>>,
  wrongStats: {
    total: 0,
    pending: 0,
    toReviewCount: 0,
    mastered: 0,
    masteredCount: 0,
    masteryRate: 0,
    top3: [] as Array<Record<string, any>>
  },
  interviews: [] as Array<Record<string, any>>,
  userInfo: {
    username: '学员',
    phone: '',
    email: '',
    avatar: '',
    gender: 0
  } as Record<string, any>,
  routeCourseIds: {} as Record<string, Record<string, number>>,
  loaded: false
})

let loadedToken = ''
let loadingPromise: Promise<void> | null = null

function clearUserScoped() {
  PortalData.questions = []
  PortalData.wrongQuestions = []
  PortalData.wrongStats = {
    total: 0,
    pending: 0,
    toReviewCount: 0,
    mastered: 0,
    masteredCount: 0,
    masteryRate: 0,
    top3: []
  }
  PortalData.interviews = []
  PortalData.routes = []
  PortalData.routeCourseIds = {}
}

export async function loadPortalData(force = false): Promise<void> {
  const token = getAccessToken() || ''
  if (!force && PortalData.loaded && loadedToken === token) {
    return
  }
  if (loadingPromise && !force) {
    return loadingPromise
  }
  loadingPromise = (async () => {
    try {
      const subjectRaw = await portalApi.subjects().catch(() => [])
      PortalData.subjects = (subjectRaw || []).map((item: any) => ({
        id: String(item.id),
        name: item.name,
        icon: item.icon || '📚',
        description: item.description || '',
        color: item.themeColor || '#667eea',
        sort: Number(item.sortOrder || 0),
        routeCount: 0,
        courseCount: 0,
        catalogs: (item.stages || item.catalogs || []).map((stage: any) => ({
          id: String(stage.id),
          name: stage.name,
          count: Number(stage.questionCount ?? stage.count ?? 0),
          icon: stage.icon || '📂',
          sort: Number(stage.sortOrder || 0)
        }))
      }))
      clearUserScoped()
      await loadQuestionPool()
      if (token) {
        await Promise.all([
          loadProfileData(),
          loadWrongData(),
          loadRoutesData(),
          loadInterviewRecords()
        ])
      }
      loadedToken = token
      PortalData.loaded = true
    } finally {
      loadingPromise = null
    }
  })()
  return loadingPromise
}

export async function refreshPortalUserData(): Promise<void> {
  const token = getAccessToken()
  if (!token) return
  await Promise.all([loadProfileData(), loadQuestionPool(), loadWrongData(), loadRoutesData(), loadInterviewRecords()])
}

async function loadProfileData() {
  try {
    const profile = await portalApi.getProfile()
    PortalData.userInfo = {
      id: profile.id,
      username: profile.nickname,
      nickname: profile.nickname,
      phone: profile.mobile,
      email: profile.email || '',
      gender: profile.gender,
      avatar: profile.avatar || '',
      guideFinished: profile.guideFinished,
      stats: profile.stats,
      study: profile.study
    }
  } catch {
    // 未登录或请求失败时保留空资料
  }
}

async function loadQuestionPool() {
  try {
    const pool = await portalApi.practicePool()
    PortalData.questions = (pool || []).map((q: any) => ({
      ...q,
      id: Number(q.id),
      type: q.type,
      difficulty: q.difficulty,
      catalogId: q.catalogId != null ? String(q.catalogId) : '',
      options: (q.options || []).map((opt: any) => ({
        id: opt.id || String(opt.key || '').toLowerCase(),
        content: opt.content || opt.text || '',
        correct: Boolean(opt.correct)
      })),
      status: 'published'
    }))
  } catch {
    PortalData.questions = []
  }
}

async function loadWrongData() {
  try {
    const [stats, listResult] = await Promise.all([
      portalApi.wrongStats(),
      portalApi.wrongList({ page: 1, pageSize: 100 })
    ])
    PortalData.wrongStats = {
      total: stats.total,
      pending: stats.toReviewCount,
      toReviewCount: stats.toReviewCount,
      mastered: stats.masteredCount,
      masteredCount: stats.masteredCount,
      masteryRate: stats.masteryRate,
      top3: stats.top3 || []
    }
    PortalData.wrongQuestions = (listResult.list || []).map((item: any) => ({
      ...item,
      id: String(item.id),
      questionId: String(item.questionId),
      status: item.status === 'mastered' || item.status === '2' || item.status === 2 ? 'mastered' : 'pending'
    }))
  } catch {
    // 加载失败保留空列表
  }
}

async function loadRoutesData() {
  try {
    const nodes = await portalApi.routes()
    const routes: Array<Record<string, any>> = []
    const courses: Array<Record<string, any>> = []
    const routeCourseIds: Record<string, Record<string, number>> = {}
    const courseSeen = new Set<string>()
    const detailTasks: Array<Promise<void>> = []
    for (const node of nodes || []) {
      const nodeRoutes = node.routes || []
      // 同步更新学科卡片路线数量
      const matchedSubject = PortalData.subjects.find((s: any) => s.id === String(node.subjectId))
      if (matchedSubject) {
        matchedSubject.routeCount = Number(node.routeCount || nodeRoutes.length || 0)
        matchedSubject.courseCount = Number(node.courseCount || 0)
      }
      for (const route of nodeRoutes) {
        const routeId = String(route.id)
        const routeRecord: Record<string, any> = {
          id: routeId,
          name: route.name,
          subjectId: String(node.subjectId),
          description: route.description || '',
          suitableFor: route.targetEducation ? `🎓 ${route.targetEducation}` : '',
          courseIds: [],
          completedCourseIds: [],
          sort: Number(route.id || 0),
          lastLearnedAt: route.lastCompletedAt || null
        }
        routes.push(routeRecord)
        routeCourseIds[routeId] = {}
        detailTasks.push(
          portalApi.routeDetail(routeId).then((detail: any) => {
            const detailCourses = detail.courses || []
            routeRecord.courseIds = detailCourses.map((c: any) => String(c.courseId))
            routeRecord.completedCourseIds = detailCourses
              .filter((c: any) => c.completed)
              .map((c: any) => String(c.courseId))
            for (const c of detailCourses) {
              const courseId = String(c.courseId)
              routeCourseIds[routeId][courseId] = Number(c.routeCourseId)
              if (!courseSeen.has(courseId)) {
                courseSeen.add(courseId)
                courses.push({
                  id: courseId,
                  bvid: c.bvid || '',
                  title: c.name,
                  duration: formatDuration(c.durationMinutes),
                  durationMin: Number(c.durationMinutes || 0),
                  pic: c.coverUrl ? String(c.coverUrl).replace(/^http:\/\//i, 'https://') : '',
                  link: c.link || '',
                  source: c.source
                })
              }
            }
          }).catch(() => {
            // 单条路线详情加载失败不影响其他路线
          })
        )
      }
    }
    await Promise.all(detailTasks)
    PortalData.routes = routes
    PortalData.courses = courses
    PortalData.routeCourseIds = routeCourseIds
  } catch {
    PortalData.routes = []
    PortalData.courses = []
    PortalData.routeCourseIds = {}
  }
}

async function loadInterviewRecords() {
  try {
    const result = await portalApi.interviewRecords({ page: 1, pageSize: 100 })
    PortalData.interviews = (result.list || []).map((record: any) => ({
      id: String(record.recordId ?? record.id),
      recordId: String(record.recordId ?? record.id),
      reportId: record.reportId,
      subjectId: String(record.subjectId),
      subjectName: record.subjectName || '',
      direction: record.direction || record.subjectName || '',
      difficulty: record.difficulty || 'medium',
      difficultyNum: record.difficultyNum,
      questionCount: record.questionCount,
      score: Number(record.averageScore ?? record.overallScore ?? 0),
      overallScore: Number(record.averageScore ?? record.overallScore ?? 0),
      startTime: record.startTime || '',
      duration: Math.round(Number(record.totalDuration || 0) / 60),
      totalDuration: Number(record.totalDuration || 0),
      completedAt: record.completedAt || '',
      status: record.status || 'completed'
    }))
  } catch {
    PortalData.interviews = []
  }
}

export async function completeRouteCourse(routeId: string, courseId: string): Promise<void> {
  const routeCourseId = PortalData.routeCourseIds?.[routeId]?.[courseId]
  if (!routeCourseId) return
  await portalApi.completeRouteCourse(routeCourseId, courseId)
}

// ============================
// 与原 mock/data 兼容的同步辅助函数
// ============================
export function getSubjectById(id: string) {
  return PortalData.subjects.find((s: any) => s.id === String(id)) || null
}

export function getCatalogsBySubjectId(subjectId: string) {
  const subject = getSubjectById(subjectId)
  if (!subject) return []
  return (subject.catalogs || []).slice().sort((a: any, b: any) => (a.sort || 0) - (b.sort || 0))
}

export function findCatalogById(catalogId: string) {
  for (const subject of PortalData.subjects) {
    const catalog = (subject.catalogs || []).find((c: any) => c.id === String(catalogId))
    if (catalog) return { catalog, subject }
  }
  return null
}

export function getAllCatalogs() {
  const all: Array<Record<string, any>> = []
  const subjects = PortalData.subjects.slice().sort((a: any, b: any) => (a.sort || 0) - (b.sort || 0))
  for (const subject of subjects) {
    const catalogs = (subject.catalogs || []).slice().sort((a: any, b: any) => (a.sort || 0) - (b.sort || 0))
    for (const catalog of catalogs) {
      all.push({
        id: catalog.id,
        name: catalog.name,
        count: catalog.count,
        icon: catalog.icon,
        sort: catalog.sort || 0,
        subjectId: subject.id,
        subjectName: subject.name
      })
    }
  }
  return all
}

export function getQuestionsByCatalogId(catalogId: string) {
  return PortalData.questions
    .filter((q: any) => String(q.catalogId) === String(catalogId))
    .map((q: any) => ({
      id: q.id,
      subject: q.subject || q.content,
      type: q.type,
      difficulty: q.difficulty,
      catalogId: q.catalogId,
      catalogName: q.catalogName,
      tags: Array.isArray(q.tags) ? q.tags : [],
      options: (q.options || []).map((opt: any) => ({ ...opt })),
      analysis: q.analysis || '',
      answer: q.answer,
      status: 'published',
      doneCount: Number(q.doneCount || 0),
      accuracy: Number(q.accuracyRate || 0)
    }))
}

export function getCoursesByIds(courseIds: string[]) {
  if (!courseIds) return []
  return courseIds
    .map((id) => PortalData.courses.find((c: any) => c.id === String(id)))
    .filter(Boolean)
}

export function getRoutesBySubjectId(subjectId: string) {
  return PortalData.routes
    .filter((route: any) => route.subjectId === String(subjectId))
    .sort((a: any, b: any) => {
      const ta = a.lastLearnedAt || ''
      const tb = b.lastLearnedAt || ''
      if (ta && tb && ta !== tb) return ta < tb ? 1 : -1
      if (ta && !tb) return -1
      if (!ta && !tb) return (a.sort || 0) - (b.sort || 0)
      return 1
    })
}

export function getRouteProgress(route: any) {
  const courseIds = (route && route.courseIds) || []
  const completedIds = (route && route.completedCourseIds) || []
  const completed = courseIds.filter((id: string) => completedIds.indexOf(id) >= 0).length
  return {
    total: courseIds.length,
    completed,
    percent: courseIds.length > 0 ? Math.round((completed * 100) / courseIds.length) : 0
  }
}

export function formatDate(date: Date, format = 'YYYY-MM-DD HH:mm:ss') {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  const seconds = String(date.getSeconds()).padStart(2, '0')
  return format
    .replace('YYYY', String(year))
    .replace('MM', month)
    .replace('DD', day)
    .replace('HH', hours)
    .replace('mm', minutes)
    .replace('ss', seconds)
}

export function formatDuration(minutes: any) {
  if (typeof minutes === 'string') {
    const text = minutes.trim()
    if (text.includes(':')) {
      const parts = text.split(':')
      if (parts.length >= 2) {
        const hours = Number(parts[0]) || 0
        const mins = Number(parts[1]) || 0
        if (hours > 0 && mins > 0) return `${hours}h${mins}min`
        if (hours > 0) return `${hours}h`
        return `${mins}min`
      }
    }
    if (text.includes('h') || text.includes('min')) return text
  }
  const value = Number(minutes || 0)
  if (!Number.isFinite(value)) return '0min'
  const hours = Math.floor(value / 60)
  const mins = value % 60
  if (hours > 0 && mins > 0) return `${hours}h${mins}min`
  if (hours > 0) return `${hours}h`
  return `${mins}min`
}

export function getDifficultyLabel(d: any) {
  const code = normalizeDifficultyCode(d)
  return { easy: '简单', medium: '中等', hard: '困难' }[code] || d
}

function normalizeDifficultyCode(d: any): string {
  if (d === 1 || d === '1') return 'easy'
  if (d === 3 || d === '3') return 'hard'
  if (d === 2 || d === '2') return 'medium'
  return String(d)
}

export function getDifficultyClass(d: any) {
  return `difficulty-${normalizeDifficultyCode(d)}`
}

export function getTypeLabel(t: any) {
  if (t === 1 || t === '1') return '单选'
  if (t === 2 || t === '2') return '多选'
  if (t === 3 || t === '3') return '判断'
  if (t === 4 || t === '4') return '简答'
  return { single: '单选', multiple: '多选', judge: '判断', short: '简答' }[t as string] || t
}

export function isPublishedQuestionStatus(status: any) {
  return status === 'published' || status === 1 || status === '1'
}
