<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElButton, ElForm, ElFormItem, ElOption, ElPagination, ElSelect, ElTable, ElTableColumn } from 'element-plus'
import type { Page } from '@xiaofeng/api'
import { listLogs, type QaLog } from '../api/operations'
import { localTime, useOperation } from '../useOperation'

const outcomes: Record<string, string> = {
  ANSWERED: '已回答', NO_EVIDENCE: '无依据', UNAVAILABLE: '不可用', DISABLED: '已关闭',
  REJECTED: '已拒答', INTERRUPTED: '已中断',
}
const ratings = { HELPFUL: '有帮助', UNHELPFUL: '没帮助' }
const query = useOperation()
const logs = ref<Page<QaLog>>()
const draft = reactive({ rating: '', outcome: '', from: '', to: '' })
let filters = { ...draft }
function load(page = 1) {
  return query.run(async () => {
    if (page === 1) filters = { ...draft, from: draft.from && draft.from + ':00+08:00', to: draft.to && draft.to + ':00+08:00' }
    logs.value = undefined
    logs.value = (await listLogs(page, filters)).data
  })
}
</script>

<template>
  <section class="content-panel section-panel">
    <h2>问答日志</h2>
    <ElForm class="filters" @submit.prevent="load()">
      <ElFormItem label="起始时间（北京时间）" for="qa-start"><input id="qa-start" v-model="draft.from" type="datetime-local" class="date-field"></ElFormItem>
      <ElFormItem label="截止时间" for="qa-end"><input id="qa-end" v-model="draft.to" type="datetime-local" :min="draft.from" class="date-field"></ElFormItem>
      <ElFormItem label="结果"><ElSelect v-model="draft.outcome" placeholder="全部" clearable>
        <ElOption v-for="(label, code) in outcomes" :key="code" :label="label" :value="code" />
      </ElSelect></ElFormItem>
      <ElFormItem label="反馈"><ElSelect v-model="draft.rating" placeholder="全部" clearable>
        <ElOption v-for="(label, code) in ratings" :key="code" :label="label" :value="code" />
      </ElSelect></ElFormItem>
      <ElButton native-type="submit" :loading="query.busy">查询日志</ElButton>
    </ElForm>
    <p v-if="query.error" role="alert">{{ query.error }}</p>
    <template v-if="logs">
      <ElTable :data="logs.items" empty-text="暂无符合条件的记录">
        <ElTableColumn label="提问时间" min-width="145"><template #default="{ row }">{{ localTime(row.createdAt) }}</template></ElTableColumn>
        <ElTableColumn prop="questionMasked" label="问题（脱敏）" min-width="160" />
        <ElTableColumn label="回答（脱敏）" min-width="210"><template #default="{ row }">
          {{ row.answerMasked }}<br>引用片段 {{ row.chunkIds?.join('、') || '无' }}
        </template></ElTableColumn>
        <ElTableColumn label="结果与反馈" width="120"><template #default="{ row }: { row: QaLog }">
          {{ outcomes[row.outcome] || row.outcome }}<br>{{ row.rating ? ratings[row.rating] : '暂无反馈' }}
        </template></ElTableColumn>
        <ElTableColumn label="首字 / 总耗时（毫秒）" width="175"><template #default="{ row }">{{ row.firstTokenMs ?? '—' }} / {{ row.durationMs }}</template></ElTableColumn>
      </ElTable>
      <ElPagination class="pagination" layout="prev, pager, next" hide-on-single-page :total="logs.total"
        :current-page="logs.page" :page-size="logs.pageSize" @current-change="load" />
    </template>
  </section>
</template>

<style scoped>
h2 { font-size:18px; margin:0 0 16px }
[role=alert] { color:#a7362a }
</style>
