/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_APP_TITLE: string
  readonly VITE_APP_BASE: string
  readonly VITE_API_BASE_URL: string
  readonly VITE_PROXY_TARGET?: string
  readonly VITE_MINIO_PROXY_TARGET?: string
  readonly VITE_PORTAL_BASE_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
