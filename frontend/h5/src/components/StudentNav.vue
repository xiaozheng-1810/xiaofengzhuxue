<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ref } from 'vue'

const currentPath = ref('')
onShow(() => {
  const pages = getCurrentPages()
  currentPath.value = '/' + (pages[pages.length - 1]?.route || '')
})
</script>

<template>
  <nav class="student-nav" aria-label="学生业务">
    <navigator v-for="item in [
      { label: '岗位', path: '/pages/jobs/index' },
      { label: '我的班次', path: '/pages/my-shifts/index' },
      { label: '考勤', path: '/pages/attendance/index' },
      { label: '工时', path: '/pages/work-hours/index' },
      { label: '结算', path: '/pages/settlements/index' },
      { label: '消息', path: '/pages/messages/index' },
      { label: '我的', path: '/pages/qualification/index' },
    ]" :key="item.path" :url="item.path" open-type="redirect" :class="{ active: currentPath === item.path }"
      :aria-current="currentPath === item.path ? 'page' : undefined">{{ item.label }}</navigator>
  </nav>
</template>

<style scoped>
.student-nav {
  display: flex;
  overflow-x: auto;
  gap: 4px;
  padding: 8px 12px;
  background: #fff;
  border-bottom: 1px solid #d5dfda;
}
.student-nav navigator { display: grid; flex: none; place-items: center; min-height: 44px; padding: 0 13px; border-radius: 10px; color: #546b67; font-size: 14px; }
.student-nav navigator.active { background: #d8efdf; color: #12655f; font-weight: 700; }
</style>
