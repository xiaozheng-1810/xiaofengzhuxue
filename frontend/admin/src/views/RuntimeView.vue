<script setup lang="ts">
import { onMounted, ref, computed } from 'vue'
import { ElButton, ElDialog, ElInput, ElMessage, ElOption, ElPagination, ElSelect, ElSwitch,
  ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import type { Page } from '@xiaofeng/api'
import { channels, createBackup, downloadBackup, getRestore, getRuntime, listBackups, restore, saveSettings,
  statuses, type Backup, type Runtime, type Job, type Channel } from '../api/operations'
import { localTime, useOperation } from '../useOperation'
import { useSession } from '../session'

const session = useSession()
const health = useOperation()
const runtime = ref<Runtime>()
const enabled = ref(false)
const preferredChannel = ref<Channel>('REMOTE')
const services = { UP: '正常', DEGRADED: '已降级', DOWN: '不可用' }
function check() {
  return health.run(async () => {
    runtime.value = (await getRuntime()).data
    enabled.value = runtime.value.ai.enabled
    preferredChannel.value = runtime.value.ai.preferredChannel
  })
}
function save() {
  return health.run(async () => {
    if (!runtime.value || !session.can('ai.manage')) return
    runtime.value.ai = (await saveSettings({ ...runtime.value.ai, enabled: enabled.value,
      preferredChannel: preferredChannel.value })).data
    ElMessage.success('问答设置已保存')
  })
}

const listing = useOperation()
const backups = ref<Page<Backup>>()
const filter = ref('')
const states: Backup['status'][] = ['QUEUED', 'RUNNING', 'READY', 'FAILED']
function load(page = 1) {
  return listing.run(async () => {
    backups.value = undefined
    backups.value = (await listBackups(page, filter.value)).data
  })
}
const note = ref('')
function create() {
  return listing.run(async () => {
    const backup = (await createBackup(note.value.trim())).data
    ElMessage.success('备份任务已提交，编号 ' + backup.backupId)
    note.value = ''
    filter.value = ''
    backups.value = (await listBackups(1, '')).data
  })
}

const target = ref<Backup>()
const reason = ref('')
const dialog = ref(false)
const recovery = useOperation()
const job = ref<Job>()
const jobId = ref('')
const pending = computed(() => job.value && ['QUEUED', 'RUNNING'].includes(job.value.status))
function confirmRestore(row: Backup) {
  target.value = row
  reason.value = ''
  recovery.error = ''
  dialog.value = true
}
function submitRestore() {
  return recovery.run(async () => {
    if (!target.value || !reason.value.trim() || pending.value) return
    job.value = (await restore(target.value.backupId, reason.value.trim())).data
    jobId.value = job.value.jobId
    dialog.value = false
    ElMessage.success('恢复任务已提交，请刷新进度核对结果')
  })
}
function refreshJob() {
  return recovery.run(async () => {
    if (!jobId.value.trim()) return
    job.value = (await getRestore(jobId.value.trim())).data
    if (!pending.value) await Promise.all([load(), check()])
  })
}
onMounted(() => { void check(); void load() })
</script>

<template>
  <div class="page-heading"><h1>运行维护</h1>
    <ElButton :loading="health.busy" @click="check">刷新服务状态</ElButton>
  </div>
  <section class="content-panel" v-loading="health.busy">
    <h2>服务状态</h2>
    <p v-if="health.error" role="alert">{{ health.error }}</p>
    <template v-if="runtime">
      <div class="section-actions">
        <ElTag v-for="service in runtime.services" :key="service.name"
          :type="service.status === 'UP' ? 'success' : service.status === 'DOWN' ? 'danger' : 'warning'">
          {{ service.name }} · {{ services[service.status] }}
        </ElTag>
        <small>检查于 {{ localTime(runtime.checkedAt) }}</small>
      </div>
      <h2>制度问答</h2>
      <p>当前{{ runtime.ai.enabled ? '已开启' : '已关闭' }}，{{ channels[runtime.ai.preferredChannel] }}优先。关闭后仍可查阅原文和本人已确认工时。</p>
      <ul>
        <li v-for="item in runtime.ai.channels" :key="item.channel">
          {{ channels[item.channel] }}通道 · {{ !item.enabled ? '未启用' : item.available ? '可用' : '不可用' }}
          {{ item.reason }}
        </li>
      </ul>
      <div v-if="session.can('ai.manage')" class="section-actions">
        <ElSwitch v-model="enabled" active-text="开启问答" aria-label="开启问答" />
        <ElSelect v-model="preferredChannel" aria-label="优先通道" style="width:140px">
          <ElOption v-for="(label, code) in channels" :key="code" :label="label+'优先'" :value="code" />
        </ElSelect>
        <ElButton type="primary" :disabled="health.busy" @click="save">保存问答设置</ElButton>
      </div>
    </template>
  </section>
  <section class="content-panel section-panel">
    <h2>备份与恢复</h2>
    <p>备份包含业务数据和制度资料。下载后请妥善保管。</p>
    <div class="section-actions">
      <ElInput v-model.trim="jobId" aria-label="恢复任务编号" placeholder="恢复任务编号" style="width:205px" :disabled="recovery.busy" />
      <ElButton :loading="recovery.busy" :disabled="!jobId" @click="refreshJob">查询恢复进度</ElButton>
    </div>
    <div v-if="job" class="job" role="status">
      恢复任务 {{ job.jobId }} · {{ statuses[job.status] }} · {{ localTime(job.finishedAt || job.submittedAt) }}
      {{ job.message }}
      <p v-if="job.status === 'SUCCEEDED'">请在隔离环境核对业务样例、已定稿月单、附件、制度原文和问答索引。</p>
    </div>
    <p v-if="!dialog && recovery.error" role="alert">{{ recovery.error }}</p>
    <div class="section-actions">
      <ElInput v-model="note" aria-label="备份备注" placeholder="备份备注（选填）" maxlength="500" class="wide-filter" :disabled="listing.busy" />
      <ElButton type="primary" :disabled="listing.busy || pending" @click="create">创建备份</ElButton>
      <ElSelect v-model="filter" aria-label="备份状态" placeholder="全部状态" clearable :disabled="listing.busy"
        style="width:135px" @change="load()">
        <ElOption v-for="state in states" :key="state" :value="state" :label="statuses[state]" />
      </ElSelect>
      <ElButton :loading="listing.busy" @click="load(backups?.page)">刷新备份列表</ElButton>
    </div>
    <p v-if="listing.error" role="alert">{{ listing.error }}</p>
    <ElTable v-loading="listing.busy" :data="backups?.items || []" empty-text="暂无符合条件的备份">
      <ElTableColumn prop="backupId" label="备份编号" min-width="110" />
      <ElTableColumn label="创建时间" min-width="155"><template #default="{ row }">{{ localTime(row.createdAt) }}</template></ElTableColumn>
      <ElTableColumn prop="note" label="备注" min-width="145" />
      <ElTableColumn label="状态" width="100"><template #default="{ row }: { row: Backup }">{{ statuses[row.status] }}</template></ElTableColumn>
      <ElTableColumn label="操作" width="165"><template #default="{ row }">
        <template v-if="row.status === 'READY'">
          <ElButton link type="primary" :disabled="listing.busy" @click="listing.run(() => downloadBackup(row.backupId))">下载</ElButton>
          <ElButton link type="danger" :disabled="pending || recovery.busy" @click="confirmRestore(row)">恢复备份</ElButton>
        </template>
      </template></ElTableColumn>
    </ElTable>
    <ElPagination v-if="backups" class="pagination" layout="prev, pager, next" hide-on-single-page
      :total="backups.total" :current-page="backups.page" :page-size="backups.pageSize" @current-change="load" />
  </section>
  <ElDialog v-model="dialog" title="确认恢复备份" width="min(480px, 94vw)" :before-close="done => !recovery.busy && done()">
    <p v-if="target">将把 {{ localTime(target.createdAt) }} 的备份（编号 {{ target.backupId }}）恢复至隔离环境。隔离库必须为空，当前业务数据保持不变。</p>
    <label>恢复原因（必填）<ElInput v-model="reason" type="textarea" maxlength="500" :disabled="recovery.busy" /></label>
    <p v-if="recovery.error" role="alert">{{ recovery.error }}</p>
    <template #footer>
      <ElButton :disabled="recovery.busy" @click="dialog=false">取消</ElButton>
      <ElButton type="primary" :loading="recovery.busy" :disabled="!reason.trim()" @click="submitRestore">确认隔离恢复</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
h2 { font-size:18px; margin:0 }
li,p { line-height:1.65; overflow-wrap:anywhere }
.job { background:#e8f5ef; padding:14px; border-radius:10px }
[role=alert] { color:#a7362a }
</style>
