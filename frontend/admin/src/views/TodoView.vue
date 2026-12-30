<script setup lang="ts">
import { ElAlert, ElButton, ElInput, ElSwitch } from 'element-plus'
import { computed, ref } from 'vue'
import NavigationIcon from '../components/NavigationIcon.vue'
import { useDashboard } from '../useDashboard'
import { useSession } from '../session'

const session = useSession()
const { entries, total, busy, error, load } = useDashboard(
  session.dashboardPath() === '/center-dashboard' ? 'CENTER' : 'EMPLOYER',
)
const keyword = ref('')
const pendingOnly = ref(false)
const visible = computed(() => entries.value.filter(item =>
  (!pendingOnly.value || item.count > 0) && item.label.includes(keyword.value.trim())))
</script>

<template>
  <section>
    <div class="page-heading">
      <h1>待办清单</h1>
      <ElButton :loading="busy" @click="load">刷新</ElButton>
    </div>
    <section class="content-panel">
      <div class="todo-tools">
        <h2 v-if="!busy && !error">待处理 {{ total }} 件</h2>
        <ElInput v-model="keyword" type="search" aria-label="搜索事项类型" placeholder="搜索事项类型" clearable />
        <ElSwitch v-model="pendingOnly" active-text="仅看有待办的类型" />
      </div>
      <p v-if="busy" role="status">正在读取待办</p>
      <ElAlert v-else-if="error" :title="error" type="error" :closable="false" />
      <p v-else-if="!visible.length" role="status">{{ !total && !keyword ? '暂无待处理事项' : '未找到符合条件的事项' }}</p>
      <template v-else>
        <RouterLink v-for="item in visible" :key="item.type" :to="item.path" class="todo-row">
          <span class="tile-icon"><NavigationIcon :name="item.icon" /></span>
          <strong>{{ item.label }}</strong>
          <span :class="{ count: item.count }">{{ item.count }} 件</span>
          <span class="todo-next">查看事项</span>
          <NavigationIcon name="next" />
        </RouterLink>
      </template>
    </section>
  </section>
</template>

<style scoped>
.todo-tools, .todo-row { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.todo-tools { margin-bottom: 18px; }
.todo-tools .el-input { max-width: 260px; margin-left: auto; }
.todo-row { padding: 15px 4px; border-top: 1px solid var(--border); color: var(--muted); text-decoration: none; }
.todo-row:hover { background: var(--mint); }
.todo-row strong { margin-right: auto; color: var(--ink); font-size: 15px; }
.count { background: #fff1c7; color: #784803; font-weight: 700; padding: 4px 9px; border-radius: 8px; }
.todo-next { margin-left: 6%; color: var(--primary); }
.dense .todo-row { padding-block: 6px; }
@media (max-width: 700px) {
  .todo-next { display: none; }
  .todo-tools .el-input { margin: 0; }
  .todo-row { gap: 6px; }
}
</style>
