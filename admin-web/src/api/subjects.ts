import { http } from './http'

/** 阶段状态：1 启用，0 禁用 */
export type StageStatus = 0 | 1

export interface SubjectStats {
  totalSubjects: number
  subjectsWithStages: number
  totalStages: number
  totalQuestions: number
}

export interface StageItem {
  id: number
  name: string
  icon: string | null
  sortOrder: number
  status: StageStatus
  questionCount: number
}

export interface SubjectCardItem {
  id: number
  name: string
  icon: string
  description: string
  themeColor: string
  sortOrder: number
  courseCount: number
  routeCount: number
  questionCount: number
  stages: StageItem[]
}

export interface SaveSubjectPayload {
  name: string
  icon: string
  description: string
  themeColor: string
  sortOrder: number
}

export interface SaveStagePayload {
  name: string
  icon?: string
  sortOrder?: number
}

export type MoveDirection = 'up' | 'down'

export const subjectsApi = {
  /** A-S01 统计卡 4 项 */
  stats() {
    return http.get<SubjectStats>('/admin/v1/subjects/stats')
  },
  /** A-S02 学科卡片列表（含全部未删除阶段） */
  list() {
    return http.get<SubjectCardItem[]>('/admin/v1/subjects')
  },
  /** A-S03 新增学科 */
  create(payload: SaveSubjectPayload) {
    return http.post<void>('/admin/v1/subjects', payload)
  },
  /** A-S04 编辑学科 */
  update(id: number, payload: SaveSubjectPayload) {
    return http.put<void>(`/admin/v1/subjects/${id}`, payload)
  },
  /** A-S05 学科上移 / 下移 */
  sort(id: number, move: MoveDirection) {
    return http.put<void>('/admin/v1/subjects/sort', { id, move })
  },
  /** A-S06 删除学科 */
  remove(id: number) {
    return http.delete<void>(`/admin/v1/subjects/${id}`)
  },
  /** A-S07 新增阶段 */
  createStage(subjectId: number, payload: SaveStagePayload) {
    return http.post<void>(`/admin/v1/subjects/${subjectId}/stages`, payload)
  },
  /** A-S08 编辑阶段 */
  updateStage(subjectId: number, stageId: number, payload: SaveStagePayload) {
    return http.put<void>(`/admin/v1/subjects/${subjectId}/stages/${stageId}`, payload)
  },
  /** A-S09 阶段排序 */
  sortStage(subjectId: number, id: number, move: MoveDirection) {
    return http.put<void>(`/admin/v1/subjects/${subjectId}/stages/sort`, { id, move })
  },
  /** A-S10 阶段启用 / 停用 */
  updateStageStatus(subjectId: number, stageId: number, status: StageStatus) {
    return http.put<void>(`/admin/v1/subjects/${subjectId}/stages/${stageId}/status`, { status })
  },
  /** A-S11 删除阶段 */
  removeStage(subjectId: number, stageId: number) {
    return http.delete<void>(`/admin/v1/subjects/${subjectId}/stages/${stageId}`)
  }
}
