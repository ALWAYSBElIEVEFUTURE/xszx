/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_APP_TITLE: string
  readonly VITE_APP_BASE: string
  readonly VITE_API_BASE_URL: string
  readonly VITE_USE_MOCK: string
  readonly VITE_ADMIN_LOGIN_URL?: string
  readonly VITE_ADMIN_BASE_URL?: string
  readonly VITE_PROXY_TARGET?: string
  readonly VITE_MINIO_PROXY_TARGET?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
