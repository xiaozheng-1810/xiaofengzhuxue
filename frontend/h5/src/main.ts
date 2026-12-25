import { createSSRApp } from 'vue'
import App from './App.vue'
// #ifdef H5
import icon from '../../shared/brand/bee-app-icon.png'

const favicon = document.createElement('link')
favicon.rel = 'icon'
favicon.href = icon
document.head.appendChild(favicon)
// #endif

export function createApp() {
  const app = createSSRApp(App)
  return { app }
}
