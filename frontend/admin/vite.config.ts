import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

export default defineConfig({
  base: '/admin/',
  plugins: [vue()],
  resolve: { dedupe: ['vue'] },
  server: {
    port: 5173,
    proxy: {
      '/api': process.env.APP_DEV_API_TARGET || 'http://127.0.0.1:8080',
    },
  },
})
