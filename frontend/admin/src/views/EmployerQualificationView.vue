<script setup lang="ts">
import { downloadQualificationProof, myQualification, qualificationLabels, type Qualification } from '@xiaofeng/api'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElTag, ElTimeline, ElTimelineItem } from 'element-plus'
import { onMounted, ref } from 'vue'
import EmployerQualificationForm from '../components/EmployerQualificationForm.vue'
import { useRequestFeedback } from '../useRequestFeedback'

const { report } = useRequestFeedback()
const application = ref<Qualification>()
const busy = ref(true)
const error = ref('')

async function load() {
  busy.value = true
  error.value = ''
  try {
    application.value = (await myQualification()).data
  } catch (failure) {
    error.value = report(failure)
  } finally {
    busy.value = false
  }
}

async function download(id: string) {
  try {
    await downloadQualificationProof(id)
  } catch (failure) {
    error.value = report(failure)
  }
}

onMounted(load)
</script>

<template>
  <section class="content-panel qualification-card" aria-labelledby="qualification-title" :aria-busy="busy">
    <h1 id="qualification-title">入驻进度</h1>
    <div v-if="error" class="error-row">
      <ElAlert :title="error" type="error" show-icon :closable="false" />
      <ElButton @click="load">重试</ElButton>
    </div>
    <p v-if="busy" role="status">正在读取申请</p>
    <template v-if="application">
      <ElDescriptions :column="1" border>
        <ElDescriptionsItem label="单位名称">{{ application.employer?.unitName }}</ElDescriptionsItem>
        <ElDescriptionsItem label="经办人">{{ application.employer?.contactName }}</ElDescriptionsItem>
        <ElDescriptionsItem label="联系方式">{{ application.employer?.contactPhone }}</ElDescriptionsItem>
        <ElDescriptionsItem label="审核状态">
          <ElTag :type="application.status === 'APPROVED' ? 'success' : 'warning'">
            {{ qualificationLabels[application.status] }}
          </ElTag>
        </ElDescriptionsItem>
      </ElDescriptions>
      <ElButton v-if="application.employer?.hasProof" link type="primary" @click="download(application.applicationId)">下载经营证明</ElButton>
      <h2>审核历史</h2>
      <ElTimeline>
        <ElTimelineItem v-for="(event, index) in application.history" :key="index" :timestamp="timeLabel(event.at)">
          {{ qualificationLabels[event.status] }} <span v-if="event.reason"> · {{ event.reason }}</span>
        </ElTimelineItem>
      </ElTimeline>
      <template v-if="application.status === 'RETURNED'">
        <h2>补交资料</h2>
        <EmployerQualificationForm :key="application.applicationId" :previous="application" @saved="application = $event" />
      </template>
    </template>
  </section>
</template>
