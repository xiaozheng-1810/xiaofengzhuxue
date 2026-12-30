import uni from '@dcloudio/vite-plugin-uni'
import { defineConfig } from 'vite'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const sharedHelp = resolve(__dirname, '../shared/src/HelpCenter.vue').replace(/\\/g, '/')
const miniHelp = resolve(__dirname, 'src/components/SharedHelpCenter.vue').replace(/\\/g, '/')
const controlsDir = resolve(__dirname, 'src/components').replace(/\\/g, '/')

function miniControlImports(source: string): string {
  return source.replace(/import\s*\{([^}]+)\}\s*from\s*'[^']*nativeControls'/g, (_match, names: string) =>
    names.split(',').map((item: string) => {
      const [name, alias] = item.trim().split(/\s+as\s+/)
      return `import ${alias || name} from '${controlsDir}/${name}.vue'`
    }).join('\n'))
}

export default defineConfig({
  define: {
    'import.meta.env.VITE_MP_API_ORIGIN': JSON.stringify(process.env.VITE_MP_API_ORIGIN || 'http://127.0.0.1:18083'),
  },
  plugins: [
    {
      name: 'mini-program-shared-help',
      enforce: 'pre',
      resolveId(source) {
        if (process.env.UNI_PLATFORM === 'mp-weixin' && (source === miniHelp || source.endsWith('/shared/src/HelpCenter.vue'))) return miniHelp
      },
      load(id) {
        if (id !== miniHelp) return
        const source = readFileSync(sharedHelp, 'utf8')
        return miniControlImports(source).replace(/from '([.][.\/][^']*)'/g, (_match, path: string) =>
          "from '" + resolve(__dirname, '../shared/src', path).replace(/\\/g, '/') + "'")
      },
      transform(source, id) {
        if (process.env.UNI_PLATFORM === 'mp-weixin' && id.endsWith('.vue') && id.includes('/src/pages/')) {
          return miniControlImports(source)
        }
      },
    },
    uni(),
    {
      name: 'resolve-pnpm-dependencies',
      enforce: 'post',
      // Resolve workspace dependencies from their pnpm store paths.
      config: () => ({ resolve: { preserveSymlinks: false } }),
    },
    {
      name: 'mini-program-workspace-chunks',
      apply: 'build',
      configResolved(config) {
        if (process.env.UNI_PLATFORM !== 'mp-weixin') return
        const output = config.build.rollupOptions.output
        for (const item of Array.isArray(output) ? output : output ? [output] : []) {
          const original = item.chunkFileNames
          if (typeof original !== 'function') continue
          item.chunkFileNames = (chunk) => original(chunk).replace(/^(\.\.\/)+/, 'workspace/')
        }
      },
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
