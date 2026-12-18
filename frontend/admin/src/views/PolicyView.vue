<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElButton, ElCheckbox, ElCheckboxGroup, ElDialog, ElForm, ElFormItem, ElInput, ElMessage,
  ElOption, ElPagination, ElSelect, ElTable, ElTableColumn, vLoading } from 'element-plus'
import type { Page } from '@xiaofeng/api'
import type { Chunk, Policy, PolicyInput } from '../../../shared/src/help'
import { channels, getRebuild, listChunks, listPolicies, rebuild, statuses, updatePolicy, upload,
  type Channel, type Rebuild } from '../api/operations'
import { useOperation } from '../useOperation'
import QaLogs from './QaLogs.vue'

const labels = { DRAFT: '草稿', ACTIVE: '已发布', RETIRED: '已下线' }
const formats = { MARKDOWN: 'Markdown', WORD: 'Word', PDF: 'PDF' }
const listing = useOperation()
const docs = ref<Page<Policy>>()
const draft = reactive({ keyword: '', status: '' })
let filters = { ...draft }
function load(page = 1) {
  return listing.run(async () => {
    if (page === 1) filters = { keyword: draft.keyword.trim(), status: draft.status }
    docs.value = undefined
    docs.value = (await listPolicies(page, filters)).data
  })
}
const editing = useOperation()
const dialog = ref(false)
const blank = (): PolicyInput => ({ policyCode: '', title: '', documentType: 'MARKDOWN', version: '', effectiveDate: '', originalUrl: '' })
const input = ref(blank())
const file = ref<File>()
const existing = ref<Policy>()
const action = ref<Policy['status']>('DRAFT')
const title = computed(() => !existing.value ? '上传制度版本' : { DRAFT: '修改生效日期', ACTIVE: '发布制度', RETIRED: '下线制度' }[action.value])
function edit(row?: Policy, status?: Policy['status']) {
  existing.value = status ? row : undefined
  action.value = status || 'DRAFT'
  input.value = row ? { ...blank(), policyCode: row.policyCode, title: row.title, documentType: row.documentType,
    version: status ? row.version : '', effectiveDate: status ? row.effectiveDate : '' } : blank()
  file.value = undefined
  editing.error = ''
  dialog.value = true
}
function selectFile(event: Event) {
  const selected = (event.target as HTMLInputElement).files?.[0]
  file.value = selected
  if (selected) input.value.documentType = /\.pdf$/i.test(selected.name) ? 'PDF' : /\.docx?$/i.test(selected.name) ? 'WORD' : 'MARKDOWN'
}
function save() {
  return editing.run(async () => {
    if (existing.value) {
      await updatePolicy(existing.value.documentId, action.value, input.value.effectiveDate)
      ElMessage.success('制度版本已更新')
    } else {
      if (!file.value && !input.value.originalUrl) { editing.error = '请上传原文或填写公开链接'; return }
      await upload(input.value, file.value)
      draft.keyword = input.value.title
      draft.status = ''
      ElMessage.success('草稿已保存，请核对条款后发布')
    }
    dialog.value = false
    await load()
  })
}
const reading = useOperation()
const preview = ref<Policy>()
const showPreview = ref(false)
const chunks = ref<Page<Chunk>>()
function read(page = 1) {
  return reading.run(async () => {
    if (!preview.value) return
    chunks.value = undefined
    chunks.value = (await listChunks(preview.value.documentId, page)).data
  })
}
function openPreview(row: Policy) {
  preview.value = row
  showPreview.value = true
  void read()
}

const indexing = useOperation()
const selected = ref<Channel[]>(['REMOTE'])
const job = ref<Rebuild>()
const pending = computed(() => job.value && ['RUNNING','QUEUED'].includes(job.value.status))
function build() {
  return indexing.run(async () => { job.value = (await rebuild(selected.value)).data })
}
function refresh() {
  return indexing.run(async () => {
    if (job.value) job.value = (await getRebuild(job.value.jobId)).data
  })
}
onMounted(() => load())
</script>

<template>
  <div class="page-heading"><h1>制度资料</h1>
    <ElButton type="primary" :disabled="listing.busy" @click="edit()">上传制度</ElButton>
  </div>
  <section class="content-panel">
    <ElForm class="filters" @submit.prevent="load()">
      <ElFormItem label="制度关键词"><ElInput v-model="draft.keyword" placeholder="制度名称" clearable /></ElFormItem>
      <ElFormItem label="版本状态"><ElSelect v-model="draft.status" placeholder="全部" clearable>
        <ElOption v-for="(label, code) in labels" :key="code" :label="label" :value="code" />
      </ElSelect></ElFormItem>
      <ElButton native-type="submit" :loading="listing.busy">查询制度</ElButton>
    </ElForm>
    <p v-if="listing.error" role="alert">{{ listing.error }}</p>
    <ElTable v-loading="listing.busy" :data="docs?.items || []" empty-text="暂无符合条件的制度">
      <ElTableColumn label="制度名称与编号" min-width="195"><template #default="{ row }">
        <strong>{{ row.title }}</strong><br>{{ row.policyCode }}
      </template></ElTableColumn>
      <ElTableColumn prop="version" label="版本" min-width="90" />
      <ElTableColumn label="类型" width="110"><template #default="{ row }: { row: Policy }">{{ formats[row.documentType] }}</template></ElTableColumn>
      <ElTableColumn prop="effectiveDate" label="生效日期" width="115" />
      <ElTableColumn label="状态" width="86"><template #default="{ row }: { row: Policy }">{{ labels[row.status] }}</template></ElTableColumn>
      <ElTableColumn label="操作" min-width="242"><template #default="{ row }">
        <ElButton link type="primary" :disabled="reading.busy" @click="openPreview(row)">查看条款</ElButton>
        <ElButton link type="primary" @click="edit(row)">上传新版</ElButton>
        <template v-if="row.status === 'DRAFT'">
          <ElButton link type="primary" @click="edit(row,'DRAFT')">改日期</ElButton>
          <ElButton link type="primary" @click="edit(row,'ACTIVE')">发布</ElButton>
        </template>
        <ElButton v-if="row.status === 'ACTIVE'" link type="danger" @click="edit(row,'RETIRED')">下线</ElButton>
      </template></ElTableColumn>
    </ElTable>
    <ElPagination v-if="docs" class="pagination" layout="prev, pager, next" hide-on-single-page
      :total="docs.total" :current-page="docs.page" :page-size="docs.pageSize" @current-change="load" />
  </section>

  <section class="content-panel section-panel">
    <h2>问答索引</h2>
    <p>更新制度后，请为使用的通道分别重建索引。仅已生效的公开版本可用于回答。</p>
    <div class="section-actions">
      <ElCheckboxGroup v-model="selected" aria-label="重建通道" :disabled="indexing.busy || pending">
        <ElCheckbox v-for="(label, code) in channels" :key="code" :value="code">{{ label }}通道</ElCheckbox>
      </ElCheckboxGroup>
      <ElButton :disabled="!selected.length || indexing.busy || pending" @click="build">重建索引</ElButton>
      <ElButton v-if="job" :loading="indexing.busy" @click="refresh">刷新进度</ElButton>
    </div>
    <p v-if="job" role="status">任务 {{ job.jobId }} · {{ statuses[job.status] }}
      <span v-for="part in job.channels" :key="part.channel"> · {{ channels[part.channel] }} {{ statuses[part.status] || part.status }}</span>
      {{ job.message }}
    </p>
    <p v-if="indexing.error" role="alert">{{ indexing.error }}</p>
  </section>
  <QaLogs />

  <ElDialog v-model="dialog" destroy-on-close :title="title" width="min(540px, 94vw)" :before-close="done => !editing.busy && done()">
    <ElForm label-position="top" :disabled="editing.busy" @submit.prevent="save">
      <template v-if="!existing">
        <ElFormItem label="制度编号（同一制度沿用原编号）">
          <ElInput v-model.trim="input.policyCode" required maxlength="64" pattern="[A-Za-z0-9_\-]+" placeholder="英文、数字、下划线或短横线" />
        </ElFormItem>
        <ElFormItem label="制度名称"><ElInput v-model.trim="input.title" required maxlength="200" /></ElFormItem>
        <ElFormItem label="版本"><ElInput v-model.trim="input.version" required maxlength="40" /></ElFormItem>
        <ElFormItem label="原文文件" for="source-file">
          <input id="source-file" type="file" accept=".pdf,.doc,.docx,.md,.markdown" @change="selectFile">
          <p class="form-hint">上传文件可生成条款切片。仅填写公开链接时可供查阅原文。</p>
        </ElFormItem>
        <ElFormItem label="文档类型"><ElSelect v-model="input.documentType">
          <ElOption v-for="(label, code) in formats" :key="code" :label="label" :value="code" />
        </ElSelect></ElFormItem>
        <ElFormItem label="公开原文链接"><ElInput v-model.trim="input.originalUrl" type="url" placeholder="https://" pattern="https://.+" maxlength="1000" /></ElFormItem>
      </template>
      <p v-else>{{ existing.title }} · {{ existing.version }}</p>
      <p v-if="action === 'ACTIVE'">新版按生效日期公开，同日生效的旧版会下线。</p>
      <p v-if="action === 'RETIRED'">下线后该版本将退出公开查阅和问答引用。</p>
      <ElFormItem v-else label="生效日期" for="effective">
        <input id="effective" v-model="input.effectiveDate" class="date-field" type="date" required>
      </ElFormItem>
      <p v-if="editing.error" role="alert">{{ editing.error }}</p>
      <div class="dialog-actions">
        <ElButton @click="dialog=false">取消</ElButton>
        <ElButton native-type="submit" :type="action==='RETIRED' ? 'danger' : 'primary'" :loading="editing.busy">
          {{ existing ? '确认' + title : '保存草稿' }}
        </ElButton>
      </div>
    </ElForm>
  </ElDialog>
  <ElDialog v-model="showPreview" title="条款切片" width="min(680px, 94vw)">
    <p v-if="preview">{{ preview.title }} · {{ preview.version }} · {{ preview.effectiveDate }} 生效 · {{ formats[preview.documentType] }}</p>
    <p v-if="reading.error" role="alert">{{ reading.error }}</p>
    <p v-if="reading.busy">读取中…</p>
    <template v-if="chunks">
      <p v-if="!chunks.items.length">该版本暂无条款切片。</p>
      <article v-for="item in chunks.items" :key="item.chunkId">
        <strong>{{ item.articleNo }}</strong><p>{{ item.excerpt }}</p>
      </article>
      <ElPagination layout="prev, pager, next" hide-on-single-page :total="chunks.total"
        :current-page="chunks.page" :page-size="chunks.pageSize" @current-change="read" />
    </template>
  </ElDialog>
</template>

<style scoped>
h2 { font-size:18px; margin:0 }
p { line-height:1.65; overflow-wrap:anywhere }
article { border-top:1px solid #d5dfda; padding-top:12px; white-space:pre-wrap }
[role=alert] { color:#a7362a }
</style>
