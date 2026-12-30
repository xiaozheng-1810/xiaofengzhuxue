<script setup lang="ts">
import { ElDrawer } from 'element-plus'
import { computed, defineAsyncComponent, onUnmounted, ref, watch, watchEffect } from 'vue'
import { useRoute } from 'vue-router'
import beeIcon from '../../../shared/brand/bee-app-icon.png'
import assistant from '../../../shared/brand/bee-assistant.webp'
import NavigationIcon from '../components/NavigationIcon.vue'
import { useSession } from '../session'
import { useLogout } from '../useLogout'
import { useBusinessMenu } from '../useBusinessMenu'

const HelpView = defineAsyncComponent(() => import('./HelpView.vue'))
const { logout, busy } = useLogout()
const session = useSession()
const route = useRoute()
const compact = ref(window.matchMedia('(max-width: 1060px)').matches)
const helpOpen = ref(false)
const allowHelp = computed(() => session.actor?.roles.includes('EMPLOYER') && !session.actor.roles.includes('CENTER'))
const office = computed(() => {
  const dashboard = session.dashboardPath()
  return [
    ...(dashboard ? [{ path: dashboard, label: '工作台' }, { path: '/todos', label: '待办清单' }] : []),
    { path: '/messages', label: '消息中心' },
  ]
})
const menus = useBusinessMenu()
const groups = computed(() => [
  { title: '日常办公', links: office.value },
  { title: session.actor?.roles.includes('ADMIN') ? '系统管理' : '业务管理', links: menus.value },
  { title: '我的账号', links: [{ path: '/profile', label: '个人主页' }, { path: '/settings', label: '账号设置' }] },
].filter(group => group.links.length))
const title = computed(() => groups.value.flatMap(group => group.links).find(item => item.path === route.path)?.label
  ?? (route.path === '/help' ? '问小蜂' : '后台访问权限'))

watch(() => route.fullPath, () => {
  helpOpen.value = false
  if (window.matchMedia('(max-width: 760px)').matches) compact.value = true
})
watchEffect(() => {
  document.documentElement.classList.toggle('reduce-motion', session.preferences.reducedMotion)
})
onUnmounted(() => document.documentElement.classList.remove('reduce-motion'))
</script>

<template>
  <div class="admin-shell" :class="{ collapsed: compact, dense: session.preferences.compact }">
    <aside class="sidebar" id="office-nav">
      <RouterLink class="brand-lockup" to="/" aria-label="小蜂助学后台首页">
        <img :src="beeIcon" class="brand-icon" alt=""><span>小蜂助学</span>
      </RouterLink>
      <nav aria-label="业务导航">
        <div v-for="group in groups" :key="group.title" class="nav-group">
          <p>{{ group.title }}</p>
          <RouterLink v-for="item in group.links" :key="item.path" :to="item.path"
            :title="item.label" :aria-label="item.label">
            <NavigationIcon :name="item.path" /><span>{{ item.label }}</span>
          </RouterLink>
        </div>
        <button type="button" aria-label="退出登录" title="退出登录" :disabled="busy" @click="logout">
          <NavigationIcon name="logout" /><span>退出登录</span>
        </button>
      </nav>
    </aside>
    <div class="workspace">
      <header class="site-header">
        <button type="button" class="toolbar-action" :aria-label="compact ? '展开导航' : '折叠导航'"
          :aria-expanded="!compact" aria-controls="office-nav" @click="compact = !compact">
          <NavigationIcon name="menu" />
        </button>
        <span class="breadcrumb">{{ session.roleName }}　/</span>
        <strong>{{ title }}</strong>
        <div class="session-controls">
          <button v-if="allowHelp && route.path !== '/help'" type="button" class="ask-bee" @click="helpOpen = true">
            <img :src="assistant" width="32" height="32" alt="">问小蜂
          </button>
          <RouterLink to="/messages" class="toolbar-action" aria-label="消息中心"><NavigationIcon name="/messages" /></RouterLink>
          <RouterLink to="/profile" class="toolbar-action" aria-label="个人主页">
            <span class="avatar">{{ session.actor?.displayName.slice(0, 1) }}</span>
            <span class="username">{{ session.actor?.displayName }}</span>
          </RouterLink>
        </div>
      </header>
      <main class="admin-main">
        <RouterView :key="route.fullPath" />
      </main>
    </div>
    <ElDrawer v-if="allowHelp" v-model="helpOpen" title="问小蜂" size="min(480px, 100%)" destroy-on-close>
      <HelpView embedded @visit="helpOpen = false" />
    </ElDrawer>
  </div>
</template>
