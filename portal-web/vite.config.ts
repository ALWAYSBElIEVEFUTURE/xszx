import { fileURLToPath, URL } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发环境代理：/api -> 后端服务，/files -> MinIO（去掉 /files 前缀后转发到 /{bucket}/{object}）
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  return {
    base: env.VITE_APP_BASE || '/',
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      host: '0.0.0.0',
      port: 5173,
      proxy: {
        '/api': {
          target: env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true
        },
        '/files': {
          target: env.VITE_MINIO_PROXY_TARGET || 'http://localhost:9000',
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/files/, '')
        }
      }
    }
  }
})
