<script setup lang="ts">
import { locationIssues, reviewLocation, attendanceLabels, listMakeups, markNoShow, reviewMakeup, shiftAttendance,
  type Attendance, type Makeup } from '@xiaofeng/api/attendance'
import { getEmployerShifts, getRoster, timeLabel, type Shift } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElMessageBox, ElOption, ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useRequestFeedback } from '../useRequestFeedback'

const { report } = useRequestFeedback()
const route = useRoute()
const pendingMakeups = route.query.makeupStatus === 'PENDING'
const shifts = ref<Shift[]>([])
const shiftId = ref('')
const rows = ref<Attendance[]>([])
const requests = ref<Makeup[]>([])
const filters = ref({ status: '', flag: '' })
const page = ref(1)
const total = ref(0)
const makeupPage = ref(1)
const makeupTotal = ref(0)
const loading = ref(true)
const saving = ref(false)
const error = ref('')
const notice = ref('')
let sequence = 0

async function load() {
  if (!shiftId.value && !pendingMakeups) return
  const id = ++sequence
  loading.value = true
  error.value = ''
  try {
    if (pendingMakeups) {
      const { data } = await listMakeups({ status: 'PENDING', page: makeupPage.value })
      if (id !== sequence) return
      requests.value = data.items
      makeupTotal.value = data.total
      return
    }
    const [attendance, makeup] = await Promise.all([
      shiftAttendance(shiftId.value, { page: page.value, ...filters.value }),
      listMakeups({ shiftId: shiftId.value, page: makeupPage.value }),
    ])
    if (id !== sequence) return
    rows.value = attendance.data.items
    total.value = attendance.data.total
    requests.value = makeup.data.items
    makeupTotal.value = makeup.data.total
  } catch (failure) {
    if (id === sequence) {
      rows.value = []; requests.value = []; total.value = 0; makeupTotal.value = 0
      error.value = report(failure)
    }
  } finally {
    if (id === sequence) loading.value = false
  }
}

async function prepare() {
  if (pendingMakeups) return load()
  loading.value = true
  error.value = ''
  try {
    shifts.value = (await getEmployerShifts({ pageSize: 100 })).data.items
    const focused = route.query.shiftId
    if (typeof focused === 'string' && !shifts.value.some(item => item.shiftId === focused)) {
      shifts.value.push((await getRoster(focused)).data.shift)
    }
    shiftId.value = typeof focused === 'string' ? focused : shifts.value[0]?.shiftId ?? ''
    await load()
  } catch (failure) { error.value = report(failure) }
  finally { loading.value = false }
}

function filter() {
  page.value = 1
  makeupPage.value = 1
  void load()
}

async function reason(prompt: string, title: string) {
  const { value } = await ElMessageBox.prompt(prompt, title, {
    inputValidator: (value: string) => !!value?.trim() || '请填写理由',
  })
  return value.trim()
}

async function run(action: () => Promise<string>) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  notice.value = ''
  try { notice.value = await action(); await load() }
  catch (failure) { if (failure !== 'cancel' && failure !== 'close') error.value = report(failure) }
  finally { saving.value = false }
}

function decide(item: Makeup, decision: 'APPROVE' | 'REJECT') {
  void run(async () => {
    let note: string | undefined
    if (decision === 'APPROVE') await ElMessageBox.confirm('确认补报时间已经核实？', '核实补报')
    else note = await reason('填写驳回理由。', '驳回补报')
    await reviewMakeup(item.makeupId, decision, note)
    return '补报处理结果已保存'
  })
}

function verifyLocation(item: Attendance) {
  void run(async () => {
    const note=await reason('请核对现场出勤并记录意见。保留原始打卡时间。','核实定位异常')
    await reviewLocation(item.assignmentId,note)
    return '定位核实意见已保存'
  })
}

function noShow(item: Attendance) {
  void run(async () => {
    await markNoShow(item.assignmentId, await reason('确认未到岗后，该班以零工时进入确认流程。', '核实未到岗'))
    return '已核实未到岗'
  })
}

function format(value?: string) { return value ? timeLabel(value) : '—' }
onMounted(prepare)
</script>

<template>
  <section aria-labelledby="attendance-title">
    <div class="page-heading"><h1 id="attendance-title">{{ pendingMakeups ? '待核实补卡' : '现场考勤' }}</h1></div>
    <p v-if="notice" class="success-notice" role="status">{{ notice }}</p>
    <div v-if="error" class="error-row">
      <ElAlert :title="error" type="error" :closable="false" /><ElButton @click="shiftId ? load() : prepare()">重试</ElButton>
    </div>
    <div class="content-panel">
      <template v-if="!pendingMakeups">
      <div class="section-actions">
        <ElSelect v-model="shiftId" aria-label="班次" placeholder="选择班次" class="wide-filter" @change="filter">
          <ElOption v-for="item in shifts" :key="item.shiftId" :value="item.shiftId"
            :label="timeLabel(item.startAt) + ' 至 ' + timeLabel(item.endAt) + ' · 班次 ' + item.shiftId" />
        </ElSelect>
        <ElSelect v-model="filters.status" aria-label="考勤状态" placeholder="全部状态" clearable class="compact-filter" @change="filter">
          <ElOption v-for="value in ['PENDING','PARTIAL','NEEDS_REVIEW','VERIFIED','NO_SHOW','VOID']" :key="value" :value="value" :label="attendanceLabels[value]" />
        </ElSelect>
        <ElSelect v-model="filters.flag" aria-label="异常标记" placeholder="全部异常" clearable class="compact-filter" @change="filter">
          <ElOption v-for="value in ['LATE','EARLY_LEAVE','MISSING_IN','MISSING_OUT','LOCATION_ABNORMAL']" :key="value" :value="value" :label="attendanceLabels[value]" />
        </ElSelect>
      </div>
      <ElTable v-loading="loading" :data="rows" empty-text="暂无符合条件的考勤记录">
        <ElTableColumn prop="displayName" label="学生" min-width="115" />
        <ElTableColumn label="状态" min-width="122"><template #default="{row}"><ElTag>{{ attendanceLabels[row.status] }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="有效签到" min-width="157"><template #default="{row}">{{ format(row.effectiveCheckInAt) }}</template></ElTableColumn>
        <ElTableColumn label="有效签退" min-width="157"><template #default="{row}">{{ format(row.effectiveCheckOutAt) }}</template></ElTableColumn>
        <ElTableColumn label="异常" min-width="122"><template #default="{row}">{{ row.flags.filter((flag: string) => !flag.includes('LOCATION')).map((flag: string) => attendanceLabels[flag]||flag).join(' · ') }}
          <div v-if="locationIssues(row)">定位异常 · {{ locationIssues(row) }}</div>
          <div v-if="row.locationReview">{{format(row.locationReview.reviewedAt)}} 核实 · {{row.locationReview.opinion}}</div>
          <span v-if="!row.flags.length && !locationIssues(row)">—</span></template></ElTableColumn>
        <ElTableColumn label="操作" min-width="112"><template #default="{row}">
          <ElButton v-if="locationIssues(row) && !row.locationReview" link type="primary" :disabled="saving" @click="verifyLocation(row)">核实定位异常</ElButton>
          <ElButton v-if="row.status === 'NEEDS_REVIEW' && Date.now() >= Date.parse(row.makeupDeadlineAt)" link type="primary"
            :disabled="saving" @click="noShow(row)">核实未到岗</ElButton>
        </template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="total > 20" class="pagination" v-model:current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
      </template>
      <h2 id="makeups">{{ pendingMakeups ? '本单位待核实补报' : '补报申请' }}</h2>
      <ElTable v-loading="loading" :data="requests" empty-text="暂无补报">
        <ElTableColumn prop="assignmentId" label="排班 ID" min-width="105" />
        <ElTableColumn label="动作" min-width="96"><template #default="{row}">{{ row.action === 'CHECK_IN' ? '补签到' : '补签退' }}</template></ElTableColumn>
        <ElTableColumn label="实际时间" min-width="150"><template #default="{row}">{{ format(row.occurredAt) }}</template></ElTableColumn>
        <ElTableColumn prop="reason" label="补报原因" min-width="160" />
        <ElTableColumn label="状态" min-width="94"><template #default="{row}">
          {{ row.status === 'PENDING' ? '待核实' : row.status === 'APPROVED' ? '已核实' : '已驳回' }}
        </template></ElTableColumn>
        <ElTableColumn label="操作" min-width="130"><template #default="{row}">
          <ElButton v-if="row.status === 'PENDING'" link type="primary" :disabled="saving" @click="decide(row,'APPROVE')">核实通过</ElButton>
          <ElButton v-if="row.status === 'PENDING'" link type="danger" :disabled="saving" @click="decide(row,'REJECT')">驳回</ElButton>
        </template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="makeupTotal > 20" class="pagination" v-model:current-page="makeupPage" :page-size="20" :total="makeupTotal"
        layout="total, prev, pager, next" @current-change="load" />
    </div>
  </section>
</template>
