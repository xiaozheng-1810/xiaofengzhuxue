<script setup lang="ts">
import { myQualification, qualificationLabels, type Qualification } from '@xiaofeng/api'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ElButton, ElSwitch } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useSession } from '../session'
import { useLogout } from '../useLogout'
import { useRequestFeedback } from '../useRequestFeedback'

const props = defineProps<{ settings?: boolean }>()
const session = useSession()
const { logout, busy } = useLogout()
const { report } = useRequestFeedback()
const application = ref<Qualification>()
const error = ref('')
const loading = ref(false)

function masked(id: string) {
  return session.preferences.mask ? '已隐藏' : '••••' + (id.length > 2 ? id.slice(-2) : '')
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    application.value = (await myQualification()).data
  } catch (failure) { error.value = report(failure) }
  finally { loading.value = false }
}

onMounted(() => {
  if (!props.settings && session.can('employer.qualification')) void load()
})
</script>

<template>
  <section v-if="session.actor" class="account">
    <div class="page-heading">
      <h1>{{ settings ? '账号设置' : '个人主页' }}</h1>
      <RouterLink :to="settings ? '/profile' : '/settings'">{{ settings ? '个人主页' : '账号设置' }}</RouterLink>
    </div>
    <div v-if="!settings" class="campus-banner profile-head">
      <span class="avatar">{{ session.actor.displayName.slice(0, 1) }}</span>
      <div><h2>{{ session.actor.displayName }}</h2>{{ session.roleName }}</div>
    </div>
    <div class="profile-grid">
      <section v-if="settings" class="content-panel">
        <h2>显示与交互</h2>
        <div class="info"><label for="motion">减少动态效果</label>
          <ElSwitch id="motion" v-model="session.preferences.reducedMotion" /></div>
        <div class="info"><label for="density">紧凑列表</label>
          <ElSwitch id="density" v-model="session.preferences.compact" /></div>
        <div class="info"><label for="mask">隐藏个人主页编号</label>
          <ElSwitch id="mask" v-model="session.preferences.mask" /></div>
        <p class="form-hint">设置立即生效，刷新或退出后恢复默认。</p>
      </section>
      <section v-else class="content-panel">
        <h2>个人信息</h2>
        <div class="info">显示名称<strong>{{ session.actor.displayName }}</strong></div>
        <div v-if="session.loginName" class="info">登录账号<strong>{{ session.loginName }}</strong></div>
        <div class="info">账号编号<strong>{{ masked(session.actor.accountId) }}</strong></div>
        <div class="info">角色<strong>{{ session.roleName }}</strong></div>
        <div v-if="session.actor.unitId" class="info">单位编号<strong>{{ masked(session.actor.unitId) }}</strong></div>
        <p v-if="loading" role="status">正在读取单位信息</p>
        <div v-if="error" class="error-row" role="alert">{{ error }}<ElButton @click="load">重试</ElButton></div>
        <template v-if="application?.employer">
          <div class="info">所属单位<strong>{{ application.employer.unitName }}</strong></div>
          <div class="info">经办人<strong>{{ application.employer.contactName }}</strong></div>
          <div class="info">入驻状态<RouterLink to="/qualification">{{ qualificationLabels[application.status] }}</RouterLink></div>
        </template>
      </section>
      <section class="content-panel">
        <h2>当前会话</h2>
        <div class="info">登录状态<strong>已登录</strong></div>
        <div class="info">到期时间<strong>{{ timeLabel(session.actor.expiresAt) }}</strong></div>
        <div class="info"><ElButton type="danger" plain :loading="busy" @click="logout">退出登录</ElButton></div>
      </section>
    </div>
  </section>
</template>

<style scoped>
.account { max-width: 900px; margin: auto; }
.profile-head { display: flex; align-items: center; gap: 16px; margin-bottom: 20px; }
.profile-head h2 { font-size: 22px; margin: 0 0 4px; overflow-wrap: anywhere; }
.avatar { width: 66px; height: 66px; color: white; background: var(--primary); font-size: 26px; border: 3px solid white; }
.profile-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr)); gap: 18px; align-items: start; }
.info { display: flex; gap: 16px; align-items: center; justify-content: space-between; padding: 14px 0; border-bottom: 1px solid var(--border); }
.info:last-child { border-bottom: 0; padding-bottom: 0; }
.info strong { text-align: right; max-width: 67%; overflow-wrap: anywhere; }
</style>
