import { http } from './http'
import type { PageResult } from '@/types/api'

export interface DashboardOverview {
  subjectCount: number
  subjectNewCount: number
  questionCount: number
  questionNewCount: number
  studentCount: number
  studentGrowthRate: number
  interviewCount: number
  interviewTodayCount: number
}

export interface UserGrowthItem {
  date: string
  count: number
}

export interface QuestionDistributionItem {
  subjectId: number | null
  subjectName: string
  icon: string
  themeColor: string
  questionCount: number
}

export interface RecentActivityItem {
  id: number
  userId: number
  username: string
  action: string
  targetType: string
  targetName: string
  ip: string
  createdAt: string
}

export const dashboardApi = {
  /** A-D01 统计卡 4 项（带趋势） */
  overview() {
    return http.get<DashboardOverview>('/admin/v1/dashboard/overview')
  },
  /** A-D02 用户增长趋势（7|30|90 天） */
  userGrowth(range: number) {
    return http.get<UserGrowthItem[]>('/admin/v1/dashboard/user-growth', { range })
  },
  /** A-D03 题目学科分布 */
  questionDistribution() {
    return http.get<QuestionDistributionItem[]>('/admin/v1/dashboard/question-distribution')
  },
  /** A-D04 最近活动（分页） */
  recentActivities(page = 1, pageSize = 10) {
    return http.get<PageResult<RecentActivityItem>>('/admin/v1/dashboard/recent-activities', {
      page,
      pageSize
    })
  }
}
