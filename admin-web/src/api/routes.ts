import { http } from './http'

/** 路线状态：1 启用，0 禁用 */
export type RouteStatus = 0 | 1

export interface RouteSubjectOption {
  id: number
  name: string
}

export interface RouteCoursePreviewItem {
  courseId: number
  name: string
  bvid: string | null
  durationMinutes: number
}

export interface RouteListItem {
  id: number
  name: string
  icon: string | null
  subjectId: number
  subjectName: string | null
  targetEducation: string | null
  description: string | null
  status: RouteStatus
  statusLabel: string
  courseCount: number
  totalDurationMinutes: number
  coursePreview: RouteCoursePreviewItem[]
}

export interface RouteCourseItem {
  courseId: number
  name: string
  bvid: string | null
  durationMinutes: number
  sortOrder: number
}

export interface RouteDetail extends RouteListItem {
  courses: RouteCourseItem[]
}

export interface SaveRoutePayload {
  name: string
  subjectId: number
  targetEducation?: string | null
  icon?: string | null
  description?: string | null
  status?: RouteStatus
}

export interface RouteCandidateCourse {
  courseId: number
  name: string
  bvid: string | null
  durationMinutes: number
  added: boolean
}

export interface RouteCandidateGroup {
  subjectId: number | null
  subjectName: string
  mainSubject: boolean
  courses: RouteCandidateCourse[]
}

export interface RouteCourseCandidates {
  routeId: number
  groups: RouteCandidateGroup[]
}

export interface AddRouteCoursesResult {
  addedCount: number
  skippedCount: number
}

export const routesApi = {
  /** A-R01 路线卡片列表（全量） */
  list() {
    return http.get<RouteListItem[]>('/admin/v1/routes')
  },
  /** A-R10 学科字典 */
  subjectOptions() {
    return http.get<RouteSubjectOption[]>('/admin/v1/routes/subject-options')
  },
  /** A-R02 新建路线基本信息（返回路线 id） */
  create(payload: SaveRoutePayload) {
    return http.post<{ id: number }>('/admin/v1/routes', payload)
  },
  /** A-R03 编辑路线基本信息 */
  update(id: number, payload: SaveRoutePayload) {
    return http.put<void>(`/admin/v1/routes/${id}`, payload)
  },
  /** A-R04 启用 / 禁用路线 */
  updateStatus(id: number, status: RouteStatus) {
    return http.put<void>(`/admin/v1/routes/${id}/status`, { status })
  },
  /** A-R05 删除路线 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/routes/${id}`)
  },
  /** A-R06 路线详情 + 有序课程 */
  detail(id: number) {
    return http.get<RouteDetail>(`/admin/v1/routes/${id}/detail`)
  },
  /** A-R07 从课程库批量添加课程 */
  addCourses(id: number, courseIds: number[]) {
    return http.post<AddRouteCoursesResult>(`/admin/v1/routes/${id}/courses`, { courseIds })
  },
  /** A-R08 从路线移除课程 */
  removeCourse(id: number, courseId: number) {
    return http.delete<void>(`/admin/v1/routes/${id}/courses/${courseId}`)
  },
  /** A-R09 学习顺序重排 */
  sortCourses(id: number, courseIds: number[]) {
    return http.put<void>(`/admin/v1/routes/${id}/courses/sort`, { courseIds })
  },
  /**
   * A-R11 候选课程。
   * 新建路线尚未落库时 routeId 传 0 并传 subjectId；编辑/详情传真实 routeId。
   */
  courseCandidates(routeId: number, options: { subjectId?: number; keyword?: string } = {}) {
    const params: Record<string, unknown> = {}
    if (options.subjectId !== undefined) params.subjectId = options.subjectId
    if (options.keyword) params.keyword = options.keyword
    return http.get<RouteCourseCandidates>(`/admin/v1/routes/${routeId}/course-candidates`, params)
  }
}
