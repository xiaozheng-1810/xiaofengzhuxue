<script setup lang="ts">
import { listMessages, markMessageRead, type Message } from '@xiaofeng/api'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElPagination, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRoute, useRouter, type RouteLocationRaw } from 'vue-router'
import { useRequestFeedback } from '../useRequestFeedback'
import { useSession } from '../session'

const router = useRouter()
const session = useSession()
const { report } = useRequestFeedback()
const rows = ref<Message[]>([])
const page = ref(1)
const total = ref(0)
const unread = ref(useRoute().query.unread === 'true')
const busy = ref(false)
const active = ref('')
const error = ref('')
let sequence = 0

async function load() {
  const version = ++sequence
  busy.value = true
  error.value = ''
  try {
    const { data } = await listMessages({ page: page.value, unread: unread.value ? true : undefined })
    if (version === sequence) { rows.value = data.items; total.value = data.total }
  } catch (failure) { if (version === sequence) error.value = report(failure) }
  finally { if (version === sequence) busy.value = false }
}

function route(target: NonNullable<Message['target']>): RouteLocationRaw | undefined {
  if (target.type === 'QUALIFICATION' && session.canVisit('employer.qualification')) return '/qualification'
  if (target.type === 'ATTENDANCE' && target.shiftId && session.canVisit('employer.attendance')) {
    return { path: '/attendance', query: { shiftId: target.shiftId } }
  }
  if (target.type === 'WORK_HOURS' && session.canVisit('employer.work-hours')) {
    return { path: '/work-hours', query: { workHoursId: target.id } }
  }
  if (session.canVisit('employer.settlement')) {
    if (target.type === 'SETTLEMENT') return { path: '/settlements', query: { statementId: target.id } }
    if (target.type === 'APPEAL') return { path: '/settlements', query: { appealId: target.id } }
  }
  if (session.canVisit('employer.recruitment')) {
    if (target.type === 'POST') return { path: '/posts', query: { postId: target.id } }
    if (target.shiftId && ['APPLICATION', 'INVITATION', 'LEAVE_REQUEST', 'SHIFT_CHANGE'].includes(target.type)) {
      return { path: '/posts', query: { shiftId: target.shiftId } }
    }
  }
  return undefined
}

async function open(message: Message, go: boolean) {
  if (active.value) return
  active.value = message.messageId
  try {
    const { data } = await markMessageRead(message.messageId)
    const next = go && data.target ? route(data.target) : undefined
    if (next) await router.push(next)
    else await load()
  } catch (failure) { error.value = report(failure) }
  finally { active.value = '' }
}

onMounted(load)
</script>

<template>
  <section aria-labelledby="message-title">
    <div class="page-heading"><h1 id="message-title">消息</h1></div>
    <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton></div>
    <div class="content-panel">
      <div class="section-actions">
        <ElButton :type="!unread ? 'primary' : 'default'" :aria-pressed="!unread" @click="unread = false; page = 1; load()">全部消息</ElButton>
        <ElButton :type="unread ? 'primary' : 'default'" :aria-pressed="unread" @click="unread = true; page = 1; load()">仅未读</ElButton>
      </div>
      <ElTable v-loading="busy" :data="rows" row-key="messageId" empty-text="暂无消息">
        <ElTableColumn prop="title" label="通知" min-width="145" />
        <ElTableColumn prop="summary" label="说明" min-width="230" />
        <ElTableColumn label="时间" width="160"><template #default="{row}">{{ timeLabel(row.createdAt) }}</template></ElTableColumn>
        <ElTableColumn label="状态" width="72"><template #default="{row}"><ElTag :type="row.readAt ? 'info' : 'warning'">{{ row.readAt ? '已读' : '未读' }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="操作" width="110"><template #default="{row}">
          <ElButton v-if="row.target && route(row.target)" link type="primary" :disabled="!!active" @click="open(row,true)">查看事项</ElButton>
          <ElButton v-else-if="!row.readAt" link type="primary" :disabled="!!active" @click="open(row,false)">标记已读</ElButton>
        </template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="total > 20" class="pagination" v-model:current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
    </div>
  </section>
</template>
