/** 是否启用 Mock 数据模式（后端接口接入后置为 false，并逐步替换 api 层实现） */
export const MOCK_ENABLED = import.meta.env.VITE_USE_MOCK === 'true'
