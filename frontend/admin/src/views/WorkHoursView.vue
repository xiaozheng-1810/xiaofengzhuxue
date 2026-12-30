<script setup lang="ts">
import { ApiError } from '@xiaofeng/api'
import {
  auditWork, correctWork, getOvertime, getWork, resolveDispute, reviewWork, submitOvertime, workDetail, workLabels,
  type Extra, type ExtraReview, type OvertimeCase, type OvertimeInput, type TimeInterval, type WorkHours,
} from '@xiaofeng/api/attendance'
import { beijingInput, chinaTime, timeLabel } from '@xiaofeng/api/recruitment'
import { businessMonth } from '@xiaofeng/api/settlement'
import { ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElInput, ElInputNumber, ElOption,
  ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useSession } from '../session'
import { useRequestFeedback } from '../useRequestFeedback'
import ReviewDrawer from '../components/ReviewDrawer.vue'

interface ExtraInput {
  source: Extra
  decision: 'APPROVE' | 'REJECT'
  intervals: TimeInterval[]
  reason: string
}

const session = useSession()
const route = useRoute()
const { report } = useRequestFeedback()
const center = computed(() => session.can('center.work-hours'))
const role = computed(() => center.value ? 'center' : 'employer')
const requestedStatus = route.query.status
const overtimeStatus = route.query.overtimeStatus === 'PENDING' ? 'PENDING' : undefined
const pendingStatus = requestedStatus === 'PENDING_CENTER' || requestedStatus === 'PENDING_UNIT' ? requestedStatus : ''
const query = ref({ month: typeof route.query.month === 'string' && /^\d{4}-\d{2}$/.test(route.query.month) ? route.query.month : pendingStatus || overtimeStatus ? '' : businessMonth(), status: pendingStatus, unitId: '' })
const rows = ref<WorkHours[]>([])
const cases = ref<OvertimeCase[]>([])
const total = ref(0)
const page = ref(1)
const caseTotal = ref(0)
const casePage = ref(1)
const selected = ref<WorkHours[]>([])
const current = ref<WorkHours>()
const currentCase = ref<OvertimeCase>()
const declarations = ref<OvertimeInput[]>([])
const extras = ref<ExtraInput[]>([])
const corrected = ref<TimeInterval[]>([])
const revisionMode = ref(false)
const note = ref('')
const loading = ref(false)
const detailLoading = ref(false)
const saving = ref(false)
const detailOpen = ref(false)
const caseOpen = ref(false)
const error = ref('')
const formError = ref('')
const notice = ref('')
let sequence = 0
let detailSequence = 0

const historyLabels: Record<string, string> = {
  STUDENT_CONFIRM: '学生确认', WORK_DISPUTE: '提出异议', WORK_DISPUTE_RESOLVE: '异议处理',
  UNIT_AUDIT: '单位审核', CENTER_REVIEW: '中心复核', WORK_CORRECTION: '修订',
  CONFIRMED: '已确认', OPEN: '待处理', RESOLVED: '已处理', SUBMITTED: '已提交', RETURNED: '已退回', ...workLabels,
}
const label = (status: string) => workLabels[status] ?? status
const blankInterval = () => ({ startAt: '', endAt: '' })
const asError = (failure: unknown) => failure instanceof ApiError ? report(failure)
  : failure instanceof Error ? failure.message : report(failure)

function wireIntervals(intervals: TimeInterval[]) {
  if (intervals.some(value => !value.startAt || !value.endAt)) throw new Error('请填写完整的核定时段')
  return intervals.map(value => ({ startAt: chinaTime(value.startAt), endAt: chinaTime(value.endAt) }))
}

async function load() {
  const version = ++sequence
  loading.value = true
  error.value = ''
  try {
    const [work, overtime] = await Promise.all([
      overtimeStatus ? undefined : getWork(role.value, { ...query.value, page: page.value }),
      pendingStatus ? undefined : getOvertime(role.value, { month: query.value.month, status: overtimeStatus, unitId: center.value ? query.value.unitId : undefined, page: casePage.value }),
    ])
    if (version !== sequence) return
    rows.value = work?.data.items ?? []
    total.value = work?.data.total ?? 0
    cases.value = overtime?.data.items ?? []
    caseTotal.value = overtime?.data.total ?? 0
    selected.value = []
  } catch (failure) {
    if (version === sequence) error.value = report(failure)
  } finally { if (version === sequence) loading.value = false }
}

function filter() { page.value = 1; casePage.value = 1; void load() }

function setDetail(row: WorkHours) {
  current.value = row
  corrected.value = []
  revisionMode.value = false
  note.value = ''
  extras.value = row.extras.map(source => ({
    source,
    decision: source.employerDecision === 'REJECT' ? 'REJECT' : 'APPROVE',
    intervals: (source.approvedIntervals?.length ? source.approvedIntervals : [source])
      .map(value => ({ startAt: beijingInput(value.startAt), endAt: beijingInput(value.endAt) })),
    reason: '',
  }))
}

async function open(id: string) {
  const version = ++detailSequence
  detailOpen.value = true
  detailLoading.value = true
  formError.value = ''
  current.value = undefined
  try {
    const { data } = await workDetail(id)
    if (version === detailSequence) setDetail(data)
  } catch (failure) {
    if (version === detailSequence) formError.value = report(failure)
  } finally { if (version === detailSequence) detailLoading.value = false }
}

function reviewExtras(): ExtraReview[] {
  return extras.value.map(row => {
    if (row.decision === 'REJECT' && !row.reason.trim()) throw new Error('请逐项填写额外工时的驳回理由')
    if (row.decision === 'APPROVE' && !row.intervals.length) throw new Error('请填写额外工时的核定时段')
    return { extraId: row.source.extraId, decision: row.decision,
      approvedIntervals: row.decision === 'APPROVE' ? wireIntervals(row.intervals) : undefined,
      reason: row.reason.trim() || undefined }
  })
}

async function save(mode: 'audit' | 'resolve' | 'lock' | 'return' | 'correct') {
  const row = current.value
  if (!row || saving.value) return
  const reason = note.value.trim()
  formError.value = ''
  if (['return','resolve','correct'].includes(mode) && !reason) {
    formError.value = '请填写处理意见'
    return
  }
  saving.value = true
  try {
    let updated: WorkHours
    if (mode === 'audit') {
      updated = (await auditWork(row.workHoursId, reviewExtras(), reason || undefined)).data
    } else if (mode === 'resolve') {
      if (!row.dispute) throw new Error('该工时没有待处理异议')
      updated = (await resolveDispute(row.workHoursId, row.dispute.disputeId, {
        opinion: reason, correctedIntervals: corrected.value.length ? wireIntervals(corrected.value) : undefined,
      })).data
    } else if (mode === 'correct') {
      updated = (await correctWork(row.workHoursId, wireIntervals(corrected.value), reason)).data
    } else {
      const { data } = await reviewWork({ month: row.month, unitId: row.unitId, items: [{
        workHoursId: row.workHoursId, decision: mode === 'lock' ? 'LOCK' : 'RETURN',
        reason: reason || undefined, extraReviews: mode === 'lock' ? reviewExtras() : [],
      }] })
      const result = data[0]
      if (!result || result.code !== 'OK' || !result.data) throw new Error(result?.message ?? '复核未完成')
      updated = result.data
    }
    setDetail(updated)
    notice.value = '工时已保存 · ' + label(updated.status)
    await load()
  } catch (failure) { formError.value = asError(failure) }
  finally { saving.value = false }
}

async function batchReview() {
  const baseline = selected.value[0]
  if (!baseline || saving.value) return
  if (selected.value.some(row => row.month !== baseline.month || row.unitId !== baseline.unitId
      || row.status !== 'PENDING_CENTER' || row.extras.length > 0)) {
    error.value = '请选择同月同单位、待复核且无需逐项核实额外工时的记录'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const { data } = await reviewWork({ month: baseline.month, unitId: baseline.unitId,
      items: selected.value.map(row => ({ workHoursId: row.workHoursId, decision: 'LOCK', extraReviews: [] })),
    })
    notice.value = data.map(item => '工时 ' + item.key + ' · ' + (item.data ? label(item.data.status) : item.message)).join('。')
    await load()
  } catch (failure) { error.value = report(failure) }
  finally { saving.value = false }
}

function editCase(row: OvertimeCase) {
  currentCase.value = row
  declarations.value = row.items.map(item => ({ workHoursId: item.workHoursId, payableMinutes: item.payableMinutes ?? 0,
    approvedOverLimitMinutes: item.approvedOverLimitMinutes ?? 0, basis: item.basis ?? '' }))
  formError.value = ''
  caseOpen.value = true
}

async function saveCase() {
  if (!currentCase.value || saving.value) return
  saving.value = true
  formError.value = ''
  try {
    currentCase.value = (await submitOvertime(currentCase.value.caseId, declarations.value)).data
    notice.value = '本单位裁定已提交'
    await load()
  } catch (failure) { formError.value = report(failure) }
  finally { saving.value = false }
}

onMounted(() => {
  void load()
  if (typeof route.query.workHoursId === 'string') void open(route.query.workHoursId)
})
</script>

<template>
  <section aria-labelledby="work-title">
    <div class="page-heading"><h1 id="work-title">{{ center ? '工时复核' : '工时审核' }}</h1></div>
    <p v-if="notice" class="success-notice" role="status">{{ notice }}</p>
    <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton></div>
    <div class="content-panel">
      <div class="section-actions">
        <label for="work-month">所属月份</label><input id="work-month" v-model="query.month" type="month" class="date-field">
        <ElInput v-if="center" v-model="query.unitId" aria-label="单位 ID" placeholder="单位 ID" class="compact-filter" />
        <ElSelect v-if="!overtimeStatus" v-model="query.status" aria-label="工时状态" placeholder="全部状态" clearable class="compact-filter">
          <ElOption v-for="(name,value) in workLabels" :key="value" :value="value" :label="name" />
        </ElSelect>
        <ElButton type="primary" @click="filter">查询</ElButton>
        <ElButton v-if="center" :disabled="!selected.length" :loading="saving" @click="batchReview">批量复核</ElButton>
      </div>
      <ElTable v-if="!overtimeStatus" v-loading="loading" :data="rows" row-key="workHoursId" empty-text="暂无工时记录"
        @selection-change="(value: WorkHours[]) => selected = value">
        <ElTableColumn v-if="center" type="selection" width="42" />
        <ElTableColumn prop="month" label="月份" min-width="100" />
        <ElTableColumn prop="studentId" label="学生 ID" min-width="100" />
        <ElTableColumn prop="shiftId" label="班次 ID" min-width="100" />
        <ElTableColumn prop="inShiftMinutes" label="班内分钟" min-width="105" />
        <ElTableColumn prop="extraMinutes" label="额外分钟" min-width="105" />
        <ElTableColumn label="状态" min-width="130"><template #default="{row}"><ElTag>{{ label(row.status) }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="操作" width="105"><template #default="{row}"><ElButton link type="primary" @click="open(row.workHoursId)">查看工时</ElButton></template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="total > 20" class="pagination" v-model:current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
      <template v-if="!pendingStatus">
      <h2 class="overtime-title" id="overtime">{{ center ? '超额裁定结果' : '超额工时裁定' }}</h2>
      <ElTable v-loading="loading" :data="cases" empty-text="暂无超额裁定">
        <ElTableColumn prop="studentId" label="学生 ID" min-width="100" />
        <ElTableColumn prop="unitId" label="单位 ID" min-width="100" />
        <ElTableColumn prop="limitMinutes" label="月上限（分钟）" min-width="130" />
        <ElTableColumn label="状态" min-width="100"><template #default="{row}">{{ row.status === 'PENDING' ? '待裁定' : '已提交' }}</template></ElTableColumn>
        <ElTableColumn label="操作" width="112"><template #default="{row}">
          <ElButton link type="primary" @click="editCase(row)">{{ !center && row.status === 'PENDING' ? '录入裁定' : '查看裁定' }}</ElButton>
        </template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="caseTotal > 20" class="pagination" v-model:current-page="casePage" :page-size="20" :total="caseTotal"
        layout="total, prev, pager, next" @current-change="load" />
      </template>
    </div>

    <ReviewDrawer v-model="detailOpen" title="工时详情" size="min(760px,96vw)" :saving="saving" :record="current">
      <p v-if="detailLoading" role="status">正在读取工时</p>
      <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
      <template v-if="current">
        <ElDescriptions :column="2" border>
          <ElDescriptionsItem label="状态">{{ label(current.status) }}</ElDescriptionsItem>
          <ElDescriptionsItem label="版本 ID">{{ current.revisionId }}</ElDescriptionsItem>
          <ElDescriptionsItem label="班内">{{ current.inShiftMinutes }} 分钟</ElDescriptionsItem>
          <ElDescriptionsItem label="额外">{{ current.extraMinutes }} 分钟</ElDescriptionsItem>
          <ElDescriptionsItem label="计薪">{{ current.finalPayableMinutes == null ? '—' : current.finalPayableMinutes + ' 分钟' }}</ElDescriptionsItem>
        </ElDescriptions>
        <p v-if="current.dispute">学生异议 {{ current.dispute.reason }}</p>
        <section v-if="current.history.length" class="work-history" aria-label="处理记录">
          <h3>处理记录</h3>
          <ol>
            <li v-for="history in current.history" :key="history.at + history.action">
              <div class="history-heading">
                <strong>{{ historyLabels[history.action] || history.action }}</strong>
                <span>{{ historyLabels[history.conclusion] || history.conclusion }}</span>
                <time :datetime="history.at">{{ timeLabel(history.at) }}</time>
              </div>
              <p v-if="history.reason">{{ history.reason }}</p>
            </li>
          </ol>
        </section>
        <template v-if="(!center && current.status === 'PENDING_UNIT') || (center && current.status === 'PENDING_CENTER')">
          <fieldset v-for="row in extras" :key="row.source.extraId" class="shift-fields">
            <legend>额外工时 {{ timeLabel(row.source.startAt) }} 至 {{ timeLabel(row.source.endAt) }}</legend>
            <p>{{ row.source.reason }}</p>
            <ElSelect v-model="row.decision" aria-label="额外工时结果" class="compact-filter"><ElOption label="核实通过" value="APPROVE" /><ElOption label="驳回" value="REJECT" /></ElSelect>
            <template v-if="row.decision === 'APPROVE'">
              <div v-for="(interval,index) in row.intervals" :key="index" class="section-actions">
                <label>开始 <input v-model="interval.startAt" type="datetime-local" step="0.001" class="date-field"></label>
                <label>结束 <input v-model="interval.endAt" type="datetime-local" step="0.001" class="date-field"></label>
                <ElButton link type="danger" @click="row.intervals.splice(index,1)">移除</ElButton>
              </div>
              <ElButton @click="row.intervals.push(blankInterval())">增加核定时段</ElButton>
            </template>
            <ElInput v-else v-model="row.reason" aria-label="额外工时驳回理由" placeholder="填写驳回理由" />
          </fieldset>
        </template>
        <template v-if="(!center && current.status === 'DISPUTED') || revisionMode">
          <h3>修正班内区间（北京时间）</h3>
          <div v-for="(interval,index) in corrected" :key="index" class="section-actions">
            <label>开始 <input v-model="interval.startAt" type="datetime-local" class="date-field"></label>
            <label>结束 <input v-model="interval.endAt" type="datetime-local" class="date-field"></label>
            <ElButton link type="danger" @click="corrected.splice(index,1)">移除</ElButton>
          </div>
          <ElButton @click="corrected.push(blankInterval())">增加修正时段</ElButton>
        </template>
        <div v-if="['PENDING_UNIT','PENDING_CENTER','DISPUTED'].includes(current.status) || revisionMode" class="section-panel">
          <label for="work-note" class="form-label">处理意见</label>
          <ElInput id="work-note" v-model="note" type="textarea" maxlength="1000" />
        </div>
        <div class="dialog-actions">
          <ElButton v-if="!center && current.status === 'PENDING_UNIT'" type="primary" :loading="saving" @click="save('audit')">提交单位审核</ElButton>
          <ElButton v-if="!center && current.status === 'DISPUTED'" type="primary" :loading="saving" @click="save('resolve')">处理异议</ElButton>
          <template v-if="center && current.status === 'PENDING_CENTER'">
            <ElButton :disabled="saving" @click="save('return')">退回单位</ElButton>
            <ElButton type="primary" :loading="saving" @click="save('lock')">复核工时</ElButton>
          </template>
          <ElButton v-if="center && current.status === 'LOCKED' && !revisionMode" @click="revisionMode = true; corrected = [blankInterval()]">新建修正版</ElButton>
          <ElButton v-if="revisionMode" type="primary" :loading="saving" :disabled="!corrected.length" @click="save('correct')">保存修正版</ElButton>
        </div>
      </template>
    </ReviewDrawer>

    <ReviewDrawer v-model="caseOpen" title="超额计薪裁定" size="min(700px,96vw)" :saving="saving" :record="currentCase">
      <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
      <template v-if="currentCase">
        <p>{{ currentCase.month }} · 上限 {{ currentCase.limitMinutes }} 分钟</p>
        <template v-if="!center && currentCase.status === 'PENDING'">
          <fieldset v-for="(row,index) in declarations" :key="row.workHoursId" class="shift-fields">
            <legend>工时 {{ row.workHoursId }} · 核实 {{ currentCase.items[index]?.verifiedMinutes }} 分钟</legend>
            <label>最终计薪分钟 <ElInputNumber v-model="row.payableMinutes" :min="0" :max="currentCase.items[index]?.verifiedMinutes" :precision="0" /></label>
            <label>批准超额分钟 <ElInputNumber v-model="row.approvedOverLimitMinutes" :min="0" :max="row.payableMinutes" :precision="0" /></label>
            <ElInput v-model="row.basis" aria-label="制度依据" placeholder="批准超额计薪时填写制度依据" maxlength="1000" />
          </fieldset>
          <ElButton type="primary" :loading="saving" @click="saveCase">提交本单位裁定</ElButton>
        </template>
        <ElTable v-else :data="currentCase.items">
          <ElTableColumn prop="workHoursId" label="工时 ID" min-width="95" />
          <ElTableColumn prop="verifiedMinutes" label="核实分钟" min-width="105" />
          <ElTableColumn prop="payableMinutes" label="计薪分钟" min-width="105" />
          <ElTableColumn prop="approvedOverLimitMinutes" label="超额批准" min-width="110" />
          <ElTableColumn prop="basis" label="依据" min-width="130" />
        </ElTable>
      </template>
    </ReviewDrawer>
  </section>
</template>

<style scoped>
.overtime-title { margin:28px 0 14px; font-size:17px }
.work-history { margin:24px 0 }
.work-history h3 { margin-bottom:18px; font-size:16px }
.work-history ol { margin:0 0 0 6px; padding:0; list-style:none }
.work-history li { position:relative; padding:0 0 20px 20px; border-left:2px solid var(--border) }
.work-history li:last-child { padding-bottom:0; border-color:transparent }
.work-history li::before { content:""; position:absolute; top:6px; left:-6px; width:10px; height:10px; background:#19685b; border-radius:50%; box-shadow:0 0 0 3px var(--mint) }
.history-heading { display:flex; flex-wrap:wrap; align-items:center; gap:8px }
.history-heading span { background:var(--mint); color:#15594b; padding:3px 8px; border-radius:6px; font-size:13px }
.history-heading time { margin-left:auto; color:var(--muted); font-size:13px; font-variant-numeric:tabular-nums }
.work-history p { margin:8px 0 0; white-space:pre-wrap; overflow-wrap:anywhere; line-height:1.7; background:#f6f8f6; padding:10px 14px; border-radius:8px }
</style>
