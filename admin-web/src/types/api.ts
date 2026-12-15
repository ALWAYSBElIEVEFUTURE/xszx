/** 统一响应结构（后端 ApiResponse，04 文档 D4-1） */
export interface ApiResponse<T = unknown> {
  code: number
  message: string
  data: T
  fieldErrors?: FieldErrorItem[] | null
  fileErrors?: FileErrorItem[] | null
}

export interface FieldErrorItem {
  field: string
  reason: string
}

export interface FileErrorItem {
  row: number
  field: string
  reason: string
}

/** 分页响应结构（04 文档 2.4） */
export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  pageSize: number
}

export interface PageQuery {
  page?: number
  pageSize?: number
}
