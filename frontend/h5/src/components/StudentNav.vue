<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ref } from 'vue'

const currentPath = ref('')
const personalPaths = ['/pages/attendance/index', '/pages/work-hours/index', '/pages/settlements/index', '/pages/messages/index']
onShow(() => {
  const pages = getCurrentPages()
  currentPath.value = '/' + (pages[pages.length - 1]?.route || '')
})
</script>

<template>
  <view class="student-nav" aria-label="学生业务">
    <navigator v-for="item in [
      { label: '首页', path: '/pages/dashboard/index' },
      { label: '岗位', path: '/pages/jobs/index' },
      { label: '我的班次', path: '/pages/my-shifts/index' },
      { label: '我的', path: '/pages/qualification/index' },
    ]" :key="item.path" :url="item.path" open-type="redirect"
      class="nav-item" :class="{ active: currentPath === item.path || (item.label === '我的' && personalPaths.includes(currentPath)) }"
      :aria-current="currentPath === item.path ? 'page' : undefined">{{ item.label }}</navigator>
  </view>
</template>

<style scoped>
.student-nav {
  position: fixed;
  z-index: 5;
  inset: auto 0 0;
  display: flex;
  gap: 4px;
  margin-inline: auto;
  max-width: 490px;
  padding: 6px 10px calc(6px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid #d5dfda;
}
.nav-item { display: flex; flex: 1; align-items: center; justify-content: center; min-width: 0; min-height: 44px; border-radius: 10px; color: #71877d; font-size: 13px; }
.nav-item.active { background: #e7f4e9; color: #12655f; font-weight: 700; }
</style>
