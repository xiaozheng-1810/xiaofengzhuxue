<script setup lang="ts">
import { downloadQualificationProof, listQualifications, qualificationDetail, qualificationLabels,
  reviewQualification, updateHardship, type Qualification, type QualificationStatus, type QualificationType } from '@xiaofeng/api'
import { ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElInput, ElMessageBox, ElOption,
  ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, ElTimeline, ElTimelineItem, vLoading } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useRequestFeedback } from '../useRequestFeedback'
import ReviewDrawer from '../components/ReviewDrawer.vue'
import { timeLabel } from '@xiaofeng/api/recruitment'

const { report } = useRequestFeedback()
const requestedType = useRoute().query.type
const type = ref<QualificationType | undefined>(requestedType === 'STUDENT' || requestedType === 'EMPLOYER' ? requestedType : undefined)
const status = ref<QualificationStatus>('PENDING')
const page = ref(1)
const total = ref(0)
const items = ref<Qualification[]>([])
const loading = ref(false)
const saving = ref(false)
const detailLoading = ref(false)
const error = ref('')
const detailError = ref('')
const dialog = ref(false)
const selected = ref<Qualification>()
const reason = ref('')
let sequence = 0
let detailSequence = 0
const typeLabels: Record<QualificationType, string> = { STUDENT: '在校认证', EMPLOYER: '单位入驻' }

async function load() {
  const current = ++sequence
  loading.value = true
  error.value = ''
  try {
    const { data } = await listQualifications({ page: page.value, pageSize: 20, type: type.value, status: status.value })
    if (current === sequence) {
      items.value = data.items
      total.value = data.total
    }
  } catch (failure) {
    if (current === sequence) {
      items.value = []
      total.value = 0
      error.value = report(failure)
    }
  } finally {
    if (current === sequence) loading.value = false
  }
}

function filter() {
  page.value = 1
  void load()
}

async function open(id: string) {
  const version = ++detailSequence
  reason.value = ''
  detailError.value = ''
  selected.value = undefined
  dialog.value = true
  detailLoading.value = true
  try {
    const { data } = await qualificationDetail(id)
    if (version === detailSequence) selected.value = data
  } catch (failure) {
    if (version === detailSequence) detailError.value = report(failure)
  } finally {
    if (version === detailSequence) detailLoading.value = false
  }
}

async function review(decision: 'APPROVE' | 'RETURN') {
  if (!selected.value || saving.value) return
  detailError.value = ''
  if (decision === 'RETURN' && !reason.value.trim()) {
    detailError.value = '请填写退回原因'
    return
  }
  saving.value = true
  try {
    selected.value = (await reviewQualification(selected.value.applicationId, decision, reason.value.trim())).data
    await load()
  } catch (failure) {
    detailError.value = report(failure)
  } finally {
    saving.value = false
  }
}

async function proof(id: string) {
  try {
    await downloadQualificationProof(id)
  } catch (failure) {
    detailError.value = report(failure)
  }
}

async function toggleHardship(application: Qualification) {
  if (saving.value || application.hardshipRecognized === undefined) return
  const next = !application.hardshipRecognized
  saving.value = true
  detailError.value = ''
  try {
    await ElMessageBox.confirm(next ? '确认该学生已完成家庭经济困难认定？' : '确认取消该学生的困难认定标记？', '更新困难认定')
    selected.value = (await updateHardship(application.applicationId, next)).data
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close') detailError.value = report(failure)
  } finally { saving.value = false }
}

onMounted(load)
</script>

<template>
  <section aria-labelledby="review-title">
    <div class="page-heading"><h1 id="review-title">资格审核</h1></div>
    <div class="content-panel">
      <div class="filters qualification-filters">
        <ElSelect v-model="type" aria-label="申请类型" placeholder="全部类型" clearable @change="filter">
          <ElOption v-for="(label, value) in typeLabels" :key="value" :label="label" :value="value" />
        </ElSelect>
        <ElSelect v-model="status" aria-label="审核状态" placeholder="全部状态" clearable @change="filter">
          <ElOption v-for="(label, value) in qualificationLabels" :key="value" :label="label" :value="value" />
        </ElSelect>
      </div>
      <div v-if="error" class="error-row">
        <ElAlert :title="error" type="error" show-icon :closable="false" />
        <ElButton @click="load">重试</ElButton>
      </div>
      <ElTable v-loading="loading" :data="items" row-key="applicationId" empty-text="暂无匹配的申请">
        <ElTableColumn label="申请类型" width="115">
          <template #default="{ row }">{{ typeLabels[row.type as QualificationType] }}</template>
        </ElTableColumn>
        <ElTableColumn label="学生或单位" min-width="180">
          <template #default="{ row }">{{ row.student?.fullName ?? row.employer?.unitName }}</template>
        </ElTableColumn>
        <ElTableColumn label="状态" width="104">
          <template #default="{ row }"><ElTag>{{ qualificationLabels[row.status as QualificationStatus] }}</ElTag></template>
        </ElTableColumn>
        <ElTableColumn label="提交时间" min-width="160"><template #default="{ row }">{{ timeLabel(row.submittedAt) }}</template></ElTableColumn>
        <ElTableColumn label="操作" width="110">
          <template #default="{ row }">
            <ElButton type="primary" link @click="open(row.applicationId)">查看申请</ElButton>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElPagination class="pagination" :current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="(value: number) => { page = value; load() }" />
    </div>

    <ReviewDrawer v-model="dialog" title="资格申请详情" size="min(600px, 96vw)" :saving="saving" :record="selected">
      <p v-if="detailLoading" role="status">正在读取申请</p>
      <ElAlert v-if="detailError" :title="detailError" type="error" :closable="false" show-icon class="form-error" />
      <template v-if="selected">
        <ElDescriptions :column="1" border>
          <ElDescriptionsItem label="状态">{{ qualificationLabels[selected.status] }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.student" label="姓名">{{ selected.student.fullName }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.student" label="学号">{{ selected.student.studentNo }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.student" label="学院">{{ selected.student.collegeName }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.hardshipRecognized !== undefined" label="困难认定">
            {{ selected.hardshipRecognized ? '已认定' : '未认定' }}
            <ElButton link type="primary" :disabled="saving" @click="toggleHardship(selected)">更新困难认定</ElButton>
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.employer" label="单位">{{ selected.employer.unitName }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.employer" label="类型">
            {{ selected.employer.unitTypeCode === 'CAMPUS_MERCHANT' ? '校内商户' : '学校用工部门' }}
          </ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.employer" label="经办人">
            {{ selected.employer.contactName }} · {{ selected.employer.contactPhone }}
          </ElDescriptionsItem>
        </ElDescriptions>
        <ElButton v-if="selected.employer?.hasProof" link type="primary" @click="proof(selected.applicationId)">下载经营证明</ElButton>
        <h3>审核历史</h3>
        <ElTimeline>
          <ElTimelineItem v-for="(event, index) in selected.history" :key="index" :timestamp="timeLabel(event.at)">
            {{ qualificationLabels[event.status] }} <span v-if="event.reason"> · {{ event.reason }}</span>
          </ElTimelineItem>
        </ElTimeline>
        <template v-if="selected.status === 'PENDING'">
          <label class="form-label" for="qualification-reason">审核意见（退回时必填）</label>
          <ElInput id="qualification-reason" v-model="reason" type="textarea" maxlength="1000" />
          <div class="dialog-actions">
            <ElButton :disabled="saving" @click="review('RETURN')">退回补充</ElButton>
            <ElButton type="primary" :loading="saving" @click="review('APPROVE')">审核通过</ElButton>
          </div>
        </template>
      </template>
    </ReviewDrawer>
  </section>
</template>
