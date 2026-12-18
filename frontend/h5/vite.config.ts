import uni from '@dcloudio/vite-plugin-uni'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [
    uni(),
    {
      name: 'resolve-pnpm-dependencies',
      enforce: 'post',
      // Resolve ZXing's transitive dependencies from their pnpm store paths.
      config: () => ({ resolve: { preserveSymlinks: false } }),
    },
  ],
  resolve: { dedupe: ['vue'] },
  server: {
    port: 5174,
    proxy: {
      '/api': process.env.APP_DEV_API_TARGET || 'http://127.0.0.1:8080',
    },
  },
})
