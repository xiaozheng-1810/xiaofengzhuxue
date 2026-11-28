<script setup lang="ts">
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput, ElOption, ElPagination, ElSelect,
  ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { listAuditLogs, type AuditFilters, type AuditLog } from '../api/audit'
import { useRequestFeedback } from '../useRequestFeedback'

const route = useRoute()
const { report } = useRequestFeedback()
const draft = reactive<AuditFilters>({ operatorId: '', action: '', traceId: '', from: '', to: '' })
const filters = ref({ ...draft })
const page = ref(1)
const pageSize = 20
const total = ref(0)
const entries = ref<AuditLog[]>([])
const pending = ref(true)
const error = ref('')
let requestSequence = 0
const actionLabels: Record<string, string> = {
  LOGIN: '登录', LOGOUT: '退出登录', DICTIONARY_ITEM_CREATE: '新增学院', DICTIONARY_ITEM_UPDATE: '修改学院',
}
const typeLabels: Record<string, string> = { COLLEGE: '学院', ACCOUNT: '账号' }

async function load() {
  const sequence = ++requestSequence
  pending.value = true
  error.value = ''
  try {
    const { data } = await listAuditLogs(page.value, pageSize, filters.value)
    if (sequence !== requestSequence) return
    entries.value = data.items
    total.value = data.total
  } catch (failure) {
    if (sequence !== requestSequence) return
    entries.value = []
    total.value = 0
    error.value = report(failure)
  } finally {
    if (sequence === requestSequence) pending.value = false
  }
}

function shanghaiTime(value: string) {
  return value ? value + ':00+08:00' : ''
}

function search() {
  page.value = 1
  filters.value = {
    ...draft,
    operatorId: draft.operatorId.trim(),
    traceId: draft.traceId.trim(),
    from: shanghaiTime(draft.from),
    to: shanghaiTime(draft.to),
  }
  void load()
}

function formatTime(time: string) {
  return new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    dateStyle: 'short',
    timeStyle: 'medium',
  }).format(new Date(time))
}

watch(() => route.query.traceId, (traceId) => {
  draft.traceId = typeof traceId === 'string' ? traceId : ''
  search()
}, { immediate: true })
</script>

<template>
  <section aria-labelledby="audit-title">
    <div class="page-heading"><h1 id="audit-title">操作日志</h1></div>
    <div class="content-panel">
      <ElForm class="filters audit-filters" @submit.prevent="search">
        <ElFormItem label="操作人 ID" for="operator-id">
          <ElInput id="operator-id" v-model="draft.operatorId" maxlength="19" clearable />
        </ElFormItem>
        <ElFormItem label="操作" for="audit-action">
          <ElSelect id="audit-action" v-model="draft.action" placeholder="全部操作" clearable>
            <ElOption v-for="(label, action) in actionLabels" :key="action" :label="label" :value="action" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="追踪编号" for="audit-trace">
          <ElInput id="audit-trace" v-model="draft.traceId" maxlength="64" clearable />
        </ElFormItem>
        <ElFormItem label="起始时间（北京时间）" for="audit-from">
          <input id="audit-from" v-model="draft.from" type="datetime-local" class="date-field">
        </ElFormItem>
        <ElFormItem label="截止时间（北京时间）" for="audit-to">
          <input id="audit-to" v-model="draft.to" type="datetime-local" class="date-field">
        </ElFormItem>
        <ElButton type="primary" native-type="submit">查询</ElButton>
      </ElForm>
      <div v-if="error" class="error-row">
        <ElAlert :title="error" type="error" show-icon :closable="false" />
        <ElButton plain :loading="pending" @click="load">重试</ElButton>
      </div>
      <ElTable v-loading="pending" :data="entries" row-key="logId" empty-text="暂无匹配的操作日志">
        <ElTableColumn label="操作时间" min-width="165">
          <template #default="{ row }">{{ formatTime(row.occurredAt) }}</template>
        </ElTableColumn>
        <ElTableColumn label="操作人 ID" min-width="100">
          <template #default="{ row }">{{ row.operatorId ?? '—' }}</template>
        </ElTableColumn>
        <ElTableColumn label="操作" min-width="125">
          <template #default="{ row }">{{ actionLabels[row.action] ?? row.action }}</template>
        </ElTableColumn>
        <ElTableColumn label="对象" min-width="110">
          <template #default="{ row }">{{ typeLabels[row.targetType] ?? row.targetType }} {{ row.targetId }}</template>
        </ElTableColumn>
        <ElTableColumn label="结果" min-width="160">
          <template #default="{ row }">
            <ElTag :type="row.result === 'OK' ? 'success' : 'danger'" effect="light">
              {{ row.result === 'OK' ? '成功' : row.reason || row.result }}
            </ElTag>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="traceId" label="追踪编号" min-width="210" show-overflow-tooltip />
      </ElTable>
      <ElPagination class="pagination" :current-page="page" :page-size="pageSize" :total="total"
        layout="total, prev, pager, next" @current-change="(value: number) => { page = value; load() }" />
    </div>
  </section>
</template>
