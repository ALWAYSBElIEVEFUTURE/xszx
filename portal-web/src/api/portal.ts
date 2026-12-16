import { http } from './http'

export interface PortalTokenPair {
  accessToken: string
  refreshToken: string
}

export interface PortalProfile {
  id: number
  nickname: string
  mobile: string
  email: string | null
  gender: number
  preferredSubjectId: number | null
  avatar: string | null
  guideFinished: boolean
  stats: {
    practiceCount: number
    interviewCount: number
    wrongQuestionCount: number
  }
  study: {
    totalDays: number
    accuracyRate: number
  }
}

export const portalApi = {
  // ============================
  // 认证 P-A01 ~ P-A08
  // ============================
  sendSmsCode(mobile: string, type: 'register' | 'login' | 'reset') {
    return http.post<{ expireSeconds: number; devCode: string | null }>(
      '/portal/v1/auth/sms-code',
      { mobile, type }
    )
  },
  register(mobile: string, code: string, password: string) {
    return http.post<PortalTokenPair>('/portal/v1/auth/register', { mobile, code, password })
  },
  loginByPassword(account: string, password: string) {
    return http.post<PortalTokenPair>('/portal/v1/auth/login/password', { account, password })
  },
  loginBySms(mobile: string, code: string) {
    return http.post<PortalTokenPair>('/portal/v1/auth/login/sms', { mobile, code })
  },
  verifyResetCode(mobile: string, code: string) {
    return http.post<{ resetToken: string }>('/portal/v1/auth/reset/verify', { mobile, code })
  },
  resetPassword(resetToken: string, newPassword: string) {
    return http.post<void>('/portal/v1/auth/reset', { resetToken, newPassword })
  },
  logout() {
    return http.post<void>('/portal/v1/auth/logout')
  },

  // ============================
  // 个人中心 P-M01 ~ P-M05
  // ============================
  getProfile() {
    return http.get<PortalProfile>('/portal/v1/profile')
  },
  updateProfile(payload: {
    nickname?: string
    email?: string | null
    gender?: number
    preferredSubjectId?: number | null
    avatar?: string | null
  }) {
    return http.put<PortalProfile>('/portal/v1/profile', payload)
  },
  updatePassword(oldPassword: string, newPassword: string) {
    return http.put<void>('/portal/v1/profile/password', { oldPassword, newPassword })
  },
  finishGuide() {
    return http.post<void>('/portal/v1/profile/guide')
  },
  uploadAvatar(file: Blob, fileName = 'avatar.png') {
    const form = new FormData()
    form.append('file', file, fileName)
    return http.post<{ url: string }>('/portal/v1/files/avatar', form)
  },

  // ============================
  // 首页 P-H01 ~ P-H03
  // ============================
  platformStats() {
    return http.get<{
      studentCount: number
      questionCount: number
      interviewCount: number
      goodRate: number
    }>('/portal/v1/home/platform-stats')
  },
  hotStages() {
    return http.get<
      Array<{
        stageId: number
        subjectId: number
        subjectName: string
        stageName: string
        icon: string
        questionCount: number
      }>
    >('/portal/v1/home/hot-stages')
  },
  learningOverview() {
    return http.get<{
      learningStats: {
        consecutiveDays: number
        accuracyRate: number
        totalPracticeCount: number
      }
      weekTrend: Array<{ date: string; count: number }>
      todayCount: number
      guideFinished: boolean
    }>('/portal/v1/home/learning-overview')
  },

  // ============================
  // 题库浏览 P-B01 ~ P-B04
  // ============================
  subjects() {
    return http.get<Array<Record<string, any>>>('/portal/v1/subjects')
  },
  stages(subjectId: number | string) {
    return http.get<Array<Record<string, any>>>(`/portal/v1/subjects/${subjectId}/stages`)
  },
  questions(params: Record<string, unknown>) {
    return http.get<{ list: Array<Record<string, any>>; total: number; page: number; pageSize: number }>(
      '/portal/v1/questions',
      params
    )
  },
  questionDetail(id: number | string) {
    return http.get<Record<string, any>>(`/portal/v1/questions/${id}`)
  },

  // ============================
  // 刷题 P-P01 / P-P02
  // ============================
  startPractice(payload: Record<string, unknown>) {
    return http.post<{ practiceId: string; title: string; questions: Array<Record<string, any>> }>(
      '/portal/v1/practice/start',
      payload
    )
  },
  submitPractice(practiceId: string, answers: Array<Record<string, unknown>>, mode?: number) {
    return http.post<{ practiceId: string; results: Array<Record<string, any>> }>(
      `/portal/v1/practice/${practiceId}/submit`,
      { answers, mode }
    )
  },
  practicePool() {
    return http.get<Array<Record<string, any>>>('/portal/v1/questions/full')
  },

  // ============================
  // 错题本 P-W01 ~ P-W05
  // ============================
  wrongStats() {
    return http.get<{
      total: number
      toReviewCount: number
      masteredCount: number
      masteryRate: number
      top3: Array<{ questionId: number; content: string; errorCount: number }>
    }>('/portal/v1/wrong-questions/stats')
  },
  wrongList(params: Record<string, unknown> = {}) {
    return http.get<{ list: Array<Record<string, any>>; total: number; page: number; pageSize: number }>(
      '/portal/v1/wrong-questions',
      params
    )
  },
  markWrongMastered(id: string | number) {
    return http.post<void>(`/portal/v1/wrong-questions/${id}/mastered`)
  },
  removeWrongBook(id: string | number) {
    return http.delete<void>(`/portal/v1/wrong-questions/${id}`)
  },

  // ============================
  // 学习路线 P-R01 ~ P-R03
  // ============================
  routes() {
    return http.get<Array<Record<string, any>>>('/portal/v1/routes')
  },
  routeDetail(id: number | string) {
    return http.get<Record<string, any>>(`/portal/v1/routes/${id}`)
  },
  completeRouteCourse(routeCourseId: number | string, courseId: number | string) {
    return http.post<{ courseCount: number; completedCourseCount: number; progress: number }>(
      `/portal/v1/route-courses/${routeCourseId}/complete`,
      { courseId }
    )
  },

  // ============================
  // AI 面试 P-I01 ~ P-I08
  // ============================
  interviewConfig() {
    return http.get<{
      subjects: Array<{ subjectId: number; subjectName: string; icon: string }>
      difficulties: number[]
      questionCountOptions: number[]
      defaultCount: number
      remainingCount: number
      timeoutMinutes: number
    }>('/portal/v1/interview/config')
  },
  startInterview(subjectId: number, difficulty: number, count: number) {
    return http.post<{
      sessionId: string
      subjectId: number
      subjectName: string
      difficulty: number
      questions: Array<{ order: number; questionId: number | null; subjectId: number; difficulty: number; content: string; source: string }>
      questionCount: number
    }>('/portal/v1/interview/sessions', { subjectId, difficulty, count })
  },
  gradeInterviewAnswer(sessionId: string, order: number, studentAnswer: string, durationSeconds?: number) {
    return http.post<{ order: number; score: number; feedback: string; degraded: boolean; referencePoints: string[] }>(
      `/portal/v1/interview/sessions/${sessionId}/answers`,
      { order, studentAnswer, durationSeconds }
    )
  },
  finishInterview(sessionId: string, answers: Array<{ order: number; studentAnswer: string; durationSeconds?: number }>) {
    return http.post<{ reportId: number; recordId: number; overallScore: number; overallHundred: number }>(
      `/portal/v1/interview/sessions/${sessionId}/finish`,
      { answers }
    )
  },
  interviewReport(reportId: number | string) {
    return http.get<Record<string, any>>(`/portal/v1/interview/reports/${reportId}`)
  },
  regenerateInterviewReport(reportId: number | string) {
    return http.post<Record<string, any>>(`/portal/v1/interview/reports/${reportId}/regenerate`)
  },
  interviewRecords(params: Record<string, unknown> = {}) {
    return http.get<{ list: Array<Record<string, any>>; total: number; page: number; pageSize: number }>(
      '/portal/v1/interview/records',
      params
    )
  },
  interviewRecordStats() {
    return http.get<Record<string, any>>('/portal/v1/interview/records/stats')
  }
}
