<script setup lang="ts">
import { timeLabel } from '@xiaofeng/api/recruitment'
import { businessMonth, downloadReport, getReport, reportLabels,
  type Report, type ReportFilters, type ReportType } from '@xiaofeng/api/settlement'
import { ElAlert, ElButton, ElInput, ElOption, ElPagination, ElSelect, ElTable, ElTableColumn } from 'element-plus'
import { onMounted, reactive, ref } from 'vue'
import { useRequestFeedback } from '../useRequestFeedback'

const { report: describe } = useRequestFeedback()
const type = ref<ReportType>('student-work-hours')
const filters = reactive<ReportFilters>({ month: businessMonth(), unitId: '', postId: '', studentId: '' })
const applied = ref({ type: type.value, filters: { ...filters } })
const result = ref<Report>()
const busy = ref(false)
const exporting = ref(false)
const error = ref('')

async function load(page: number) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try { result.value = (await getReport(applied.value.type, applied.value.filters, page)).data }
  catch (failure) { result.value = undefined; error.value = describe(failure) }
  finally { busy.value = false }
}

function search() {
  applied.value = { type: type.value, filters: { ...filters } }
  void load(1)
}

async function exportRows() {
  if (!result.value || busy.value || exporting.value) return
  exporting.value = true
  error.value = ''
  try { await downloadReport(applied.value.type, applied.value.filters) }
  catch (failure) { error.value = describe(failure) }
  finally { exporting.value = false }
}

onMounted(search)
</script>

<template>
  <section>
    <div class="page-heading"><h1>业务台账与报表</h1></div>
    <div class="content-panel">
      <form class="section-actions report-filters" @submit.prevent="search">
        <label>报表类型
          <ElSelect v-model="type" aria-label="报表类型" class="compact-filter">
            <ElOption v-for="(label, key) in reportLabels" :key="key" :value="key" :label="label" />
          </ElSelect>
        </label>
        <label>月份 <input v-model="filters.month" type="month" class="date-field" required></label>
        <label>单位编号 <ElInput v-model.trim="filters.unitId" aria-label="单位编号" maxlength="20" class="compact-filter" clearable /></label>
        <label>岗位编号 <ElInput v-model.trim="filters.postId" aria-label="岗位编号" maxlength="20" class="compact-filter" clearable /></label>
        <label>学生编号 <ElInput v-model.trim="filters.studentId" aria-label="学生编号" maxlength="20" class="compact-filter" clearable /></label>
        <ElButton native-type="submit" type="primary" :loading="busy">查询</ElButton>
      </form>
      <ElAlert v-if="error" :title="error" type="error" :closable="false" />
      <template v-if="result">
        <div class="section-actions">
          <h2>{{ result.month }} {{ reportLabels[applied.type] }}</h2>
          <ElButton :loading="exporting" :disabled="busy" @click="exportRows">导出查询结果</ElButton>
        </div>
        <p v-if="applied.type === 'student-work-hours'">
          核定 {{ result.summary.verifiedMinutes }} 分钟 · 计薪 {{ result.summary.payableMinutes }} 分钟
        </p>
        <p v-else-if="applied.type === 'unit-employment'">
          录用 {{ result.summary.hiredCount }} 人次 · 核定 {{ result.summary.verifiedMinutes }} 分钟
        </p>
        <p v-else>工时酬金 {{ result.summary.wages }} 元 · 补贴 {{ result.summary.subsidyAmount }} 元 · 合计 {{ result.summary.amount }} 元</p>
        <ElTable :key="applied.type" :data="result.rows.items" empty-text="暂无符合当前筛选的记录">
          <ElTableColumn prop="unitName" label="单位" min-width="145" />
          <ElTableColumn prop="postTitle" label="岗位" min-width="145" />
          <template v-if="applied.type === 'student-work-hours'">
            <ElTableColumn prop="studentName" label="学生" min-width="110" />
            <ElTableColumn prop="verifiedMinutes" label="核定分钟" width="100" align="right" />
            <ElTableColumn prop="payableMinutes" label="计薪分钟" width="100" align="right" />
          </template>
          <template v-else-if="applied.type === 'unit-employment'">
            <ElTableColumn label="班次时间" min-width="225">
              <template #default="{ row }">{{ timeLabel(row.startAt) }} 至 {{ timeLabel(row.endAt) }}</template>
            </ElTableColumn>
            <ElTableColumn prop="hiredCount" label="录用人数" width="100" align="right" />
            <ElTableColumn prop="verifiedMinutes" label="核定分钟" width="100" align="right" />
          </template>
          <template v-else>
            <ElTableColumn prop="payableMinutes" label="计薪分钟" width="100" align="right" />
            <ElTableColumn prop="wages" label="工时酬金（元）" width="135" align="right" />
            <ElTableColumn prop="subsidyAmount" label="补贴（元）" width="110" align="right" />
            <ElTableColumn prop="amount" label="合计（元）" width="110" align="right" />
          </template>
        </ElTable>
        <ElPagination v-if="result.rows.total > result.rows.pageSize" class="section-actions"
          :current-page="result.rows.page" :page-size="result.rows.pageSize" :total="result.rows.total"
          layout="prev, pager, next, total" :disabled="busy" @current-change="load" />
      </template>
    </div>
  </section>
</template>

<style scoped>
.report-filters { align-items: end; }
.report-filters label { display: grid; gap: 6px; }
</style>
