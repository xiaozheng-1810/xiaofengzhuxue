<script setup lang="ts">
import { errorMessage } from '@xiaofeng/api'
import { ElButton, ElMessage } from 'element-plus'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import beeIcon from '../../../shared/brand/bee-app-icon.png'
import { useSession } from '../session'

const session = useSession()
const router = useRouter()
const busy = ref(false)
const routePermissions: Record<string, string | string[]> = {
  '/dictionaries/colleges': 'dictionary.read',
  '/policy-documents': 'center.knowledge',
  '/runtime': 'runtime.manage',
  '/audit-logs': 'audit.read',
  '/qualifications': 'center.qualification',
  '/qualification': 'employer.qualification',
  '/locations': 'dictionary.read',
  '/business-rules': 'center.rules',
  '/posts': 'employer.recruitment',
  '/post-reviews': 'center.recruitment',
  '/attendance': 'employer.attendance',
  '/work-hours': ['center.work-hours', 'employer.work-hours'],
  '/settlements': ['center.settlement', 'employer.settlement'],
}
const menus = computed(() => (session.actor?.menus ?? []).filter((menu) => {
  const permission = routePermissions[menu.path]
  return Array.isArray(permission) ? permission.some(session.can) : permission && session.can(permission)
}))

async function logout() {
  busy.value = true
  try {
    await session.logout()
    await router.replace('/login')
  } catch (error) {
    ElMessage.error(errorMessage(error))
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-shell">
    <header class="site-header">
      <RouterLink class="brand-lockup" to="/" aria-label="小蜂助学后台首页">
        <img :src="beeIcon" class="brand-icon" width="37" height="37" alt="">
        小蜂助学
      </RouterLink>
      <div class="session-controls">
        <RouterLink v-if="session.actor?.roles.includes('EMPLOYER')" to="/help">帮助中心</RouterLink>
        <RouterLink to="/messages">消息</RouterLink>
        <span>{{ session.actor?.displayName }}</span>
        <ElButton size="small" plain :loading="busy" @click="logout">退出登录</ElButton>
      </div>
    </header>
    <aside v-if="menus.length" class="sidebar">
      <nav aria-label="业务导航">
        <p>{{ session.actor?.roles.includes('ADMIN') ? '系统管理' : '业务办理' }}</p>
        <RouterLink v-if="session.dashboardPath()" :to="session.dashboardPath()">工作台</RouterLink>
        <RouterLink v-for="menu in menus" :key="menu.code" :to="menu.path">{{ menu.label }}</RouterLink>
        <RouterLink v-if="session.can('center.settlement')" to="/reports">业务台账与报表</RouterLink>
      </nav>
    </aside>
    <main class="admin-main">
      <RouterView :key="$route.fullPath" />
    </main>
  </div>
</template>
