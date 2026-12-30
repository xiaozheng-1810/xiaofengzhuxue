<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { auditWork, getOvertime, getWork, locationIssues, resolveDispute, shiftAttendance, submitOvertime, workDetail, workLabels,
  type Attendance, type Extra, type ExtraReview, type OvertimeCase, type TimeInterval, type WorkHours } from '@xiaofeng/api/attendance'
import { beijingInput, chinaTime, shiftPeriod, timeLabel } from '@xiaofeng/api/recruitment'
import { businessMonth } from '@xiaofeng/api/settlement'
import { ref } from 'vue'
import HoursBreakdown from '../../components/HoursBreakdown.vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

interface ExtraInput { source: Extra; decision: 'APPROVE'|'REJECT'; intervals: TimeInterval[]; reason: string }
interface MinutesInput { id: string; payable: string; approved: string; basis: string }
const items = ref<WorkHours[]>([])
const cases = ref<OvertimeCase[]>([])
const month = ref(businessMonth())
const todo = ref('')
const focused = ref('')
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const saving = ref(false)
const error = ref('')
const feedback = ref('')
const editing = ref<WorkHours>()
const attendance = ref<Attendance>()
const evidenceNote = ref('')
const currentCase = ref<OvertimeCase>()
const extras = ref<ExtraInput[]>([])
const correction = ref<TimeInterval[]>([])
const declarations = ref<MinutesInput[]>([])
const opinion = ref('')
let sequence = 0

const blank = () => ({ startAt: '', endAt: '' })

function describe(failure: unknown) {
  if (failure instanceof ApiError) {
    if (failure.code === 'UNAUTHENTICATED') uni.reLaunch({ url: '/pages/login/index' })
    else if (failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({ url: '/pages/qualification/index' })
    return errorMessage(failure)
  }
  return failure instanceof Error ? failure.message : errorMessage(failure)
}
async function load() {
  const version = ++sequence
  busy.value = true
  error.value = ''
  editing.value = undefined
  currentCase.value = undefined
  attendance.value = undefined
  evidenceNote.value = ''
  items.value = []
  cases.value = []
  total.value = 0
  try {
    if (focused.value) {
      const { data } = await workDetail(focused.value)
      if (version === sequence) {
        items.value = [data]; cases.value = []; total.value = 1
        // 用工方只能读取本单位班次考勤，按当前工时对应的分配查找证据；分页查完避免大班次漏项。
        try {
          let pageNo = 1
          let found: Attendance | undefined
          for (;;) {
            const { data: page } = await shiftAttendance(data.shiftId, { page: pageNo, pageSize: 100 })
            if (version !== sequence) return
            found = page.items.find(row => row.assignmentId === data.assignmentId)
            if (found || pageNo * page.pageSize >= page.total) break
            pageNo++
          }
          if (version !== sequence) return
          attendance.value = found
          if (!found) evidenceNote.value = '未找到对应的考勤记录'
        } catch (failure) {
          if (version === sequence) evidenceNote.value = '无法读取考勤依据。' + describe(failure)
        }
      }
    } else if (todo.value === 'OVERTIME') {
      const { data } = await getOvertime('employer', { month: month.value, status: 'PENDING', page: page.value })
      if (version === sequence) { items.value = []; cases.value = data.items; total.value = data.total }
    } else if (todo.value === 'PENDING_UNIT' || todo.value === 'DISPUTED') {
      const { data } = await getWork('employer', { month: month.value, status: todo.value, page: page.value })
      if (version === sequence) { items.value = data.items; cases.value = []; total.value = data.total }
    } else {
      const [work, overtime] = await Promise.all([
        getWork('employer', { month: month.value, page: page.value }),
        getOvertime('employer', { month: month.value }),
      ])
      if (version === sequence) { items.value = work.data.items; cases.value = overtime.data.items; total.value = work.data.total }
    }
  } catch (failure) { if (version === sequence) error.value = describe(failure) }
  finally { if (version === sequence) busy.value = false }
}
function review(row: WorkHours) {
  error.value = ''
  editing.value = row
  currentCase.value = undefined
  opinion.value = ''
  correction.value = []
  extras.value = row.extras.map(source => ({
    source, decision: 'APPROVE', reason: '',
    intervals: (source.approvedIntervals?.length ? source.approvedIntervals : [source])
      .map(value => ({ startAt: beijingInput(value.startAt), endAt: beijingInput(value.endAt) })),
  }))
}
function editOvertime(row: OvertimeCase) {
  editing.value = undefined
  error.value = ''
  currentCase.value = row
  declarations.value = row.items.map(item => ({ id: item.workHoursId, payable: String(item.payableMinutes ?? 0),
    approved: String(item.approvedOverLimitMinutes ?? 0), basis: item.basis ?? '' }))
}
function wire(intervals: TimeInterval[]) {
  if (intervals.some(part => !part.startAt || !part.endAt)) throw new Error('请填写核实的起止时间')
  if (intervals.some(part => Date.parse(chinaTime(part.endAt)) <= Date.parse(chinaTime(part.startAt)))) {
    throw new Error('核实结束时间须晚于开始时间')
  }
  return intervals.map(part => ({ startAt: chinaTime(part.startAt), endAt: chinaTime(part.endAt) }))
}
async function run(action: () => Promise<string>) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    feedback.value = await action()
    editing.value = undefined
    currentCase.value = undefined
    await load()
  } catch (failure) { error.value = describe(failure) }
  finally { saving.value = false }
}
function save() {
  const row = editing.value
  if (!row) return
  void run(async () => {
    if (row.status === 'DISPUTED' && row.dispute) {
      if (!opinion.value.trim()) throw new Error('请填写核实意见')
      await resolveDispute(row.workHoursId, row.dispute.disputeId, {
        opinion: opinion.value.trim(), correctedIntervals: correction.value.length ? wire(correction.value) : undefined,
      })
      return '异议已处理，请学生重新确认'
    }
    const decisions: ExtraReview[] = extras.value.map(item => {
      if (item.decision === 'REJECT' && !item.reason.trim()) throw new Error('请填写驳回理由')
      if (item.decision === 'APPROVE' && !item.intervals.length) throw new Error('请填写核定时段')
      return { extraId: item.source.extraId, decision: item.decision, reason: item.reason.trim() || undefined,
        approvedIntervals: item.decision === 'APPROVE' ? wire(item.intervals) : undefined }
    })
    await auditWork(row.workHoursId, decisions, opinion.value.trim() || undefined)
    return '已提交中心复核'
  })
}
function saveOvertime() {
  const row = currentCase.value
  if (!row || row.status !== 'PENDING') return
  void run(async () => {
    if (declarations.value.some(item => !/^\d+$/.test(item.payable) || !/^\d+$/.test(item.approved)))
      throw new Error('计薪和批准分钟须填写非负整数')
    await submitOvertime(row.caseId, declarations.value.map(item => ({
      workHoursId: item.id, payableMinutes: Number(item.payable), approvedOverLimitMinutes: Number(item.approved), basis: item.basis.trim(),
    })))
    return '本单位超额计薪裁定已提交'
  })
}

useH5PageQuery('/pages/employer-work-hours/index', query => {
  focused.value = query.workHoursId ?? ''
  todo.value = query.status ?? ''
  page.value = 1
  feedback.value = ''
  month.value = query.month && /^\d{4}-\d{2}$/.test(query.month) ? query.month : todo.value ? '' : businessMonth()
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ focused ? '工时详情' : todo === 'OVERTIME' ? '待裁定超额工时' : todo === 'PENDING_UNIT' ? '待审核工时' : todo === 'DISPUTED' ? '工时异议' : '工时审核' }}</h1></view>
    <StudentNav employer />
    <main class="mobile-content">
      <view class="review-links">
        <navigator class="mobile-link" url="/pages/employer-shifts/index" open-type="redirect">返回用工方班次</navigator>
        <NativeActionButton v-if="focused" class="mobile-link" @click="focused = ''; todo = ''; load()">查看本单位全部工时</NativeActionButton>
      </view>
      <NativeForm v-if="!focused" class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="month-query">
          <view class="mobile-field"><text>月份</text><NativeTextInput v-model="month" type="month" aria-label="月份" class="mobile-input" /></view>
          <NativeActionButton type="submit" class="mobile-primary" :disabled="busy || saving">查询工时</NativeActionButton>
          <view class="filter-tabs">
            <NativeActionButton v-for="filter in [{key:'',name:'全部'},{key:'PENDING_UNIT',name:'待审核'},{key:'DISPUTED',name:'异议'},{key:'OVERTIME',name:'超额'}]" :key="filter.name"
              class="mobile-choice" :class="{chosen: todo === filter.key}" :aria-pressed="todo === filter.key" :disabled="busy || saving" @click="todo = filter.key; page = 1; load()">{{ filter.name }}</NativeActionButton>
          </view>
        </view>
      </NativeForm>
      <p v-if="busy" role="status">正在读取工时</p>
      <p v-if="error && !editing && !currentCase" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="!busy && !items.length && !cases.length && !error" role="status">{{ todo === 'OVERTIME' ? '暂无待裁定事项' : '暂无工时记录' }}</p>
      <view v-for="item in items" :key="item.workHoursId" class="mobile-card mobile-stack">
        <view class="record-head">
          <h2 class="mobile-card-title">班次 {{ item.shiftId }} · 学生 {{ item.studentId }}</h2>
          <text class="mobile-status">{{ workLabels[item.status] }}</text>
        </view>
        <view v-if="focused && evidenceNote" class="evidence-note" role="alert">
          {{ evidenceNote }}
          <NativeActionButton v-if="!editing" class="mobile-link" @click="load">重新读取考勤</NativeActionButton>
        </view>
        <template v-if="focused && attendance">
          <h3 class="mobile-card-subtitle">考勤依据</h3>
          <p>排班 {{ shiftPeriod(attendance.startAt, attendance.endAt) }}</p>
          <p>有效签到 {{ attendance.effectiveCheckInAt ? timeLabel(attendance.effectiveCheckInAt) : '暂无记录' }}</p>
          <p>有效签退 {{ attendance.effectiveCheckOutAt ? timeLabel(attendance.effectiveCheckOutAt) : '暂无记录' }}</p>
          <p v-if="locationIssues(attendance)" class="evidence-note">定位异常 · {{ locationIssues(attendance) }}</p>
          <p v-if="attendance.locationReview" class="mobile-hint">单位核实 · {{ timeLabel(attendance.locationReview.reviewedAt) }} · {{ attendance.locationReview.opinion }}</p>
        </template>
        <HoursBreakdown :item="item" />
        <p v-if="item.dispute" class="mobile-hint">学生异议 {{ item.dispute.reason }}</p>
        <navigator v-if="!focused" class="mobile-link record-link" :url="'/pages/employer-work-hours/index?workHoursId=' + item.workHoursId">查看工时详情</navigator>
        <NativeActionButton v-if="editing?.workHoursId !== item.workHoursId && (item.status === 'PENDING_UNIT' || item.status === 'DISPUTED')" class="mobile-choice"
          :disabled="saving" @click="review(item)">{{ item.status === 'DISPUTED' ? '处理异议' : '审核工时' }}</NativeActionButton>
        <NativeForm v-if="editing?.workHoursId === item.workHoursId" class="mobile-subsection" @submit.prevent="save">
          <h3 class="mobile-card-subtitle">{{ item.status === 'DISPUTED' ? '处理学生异议' : '单位审核' }}</h3>
          <view v-for="extra in (item.status === 'DISPUTED' ? [] : extras)" :key="extra.source.extraId" class="mobile-subsection">
            <h3 class="mobile-card-subtitle">额外工时 {{ shiftPeriod(extra.source.startAt, extra.source.endAt) }}</h3>
            <p>{{ extra.source.reason }}</p>
            <view class="review-label">额外工时核实结果</view>
            <!-- #ifdef H5 -->
            <select v-model="extra.decision" aria-label="额外工时核实结果" class="mobile-input">
              <option value="APPROVE">通过</option><option value="REJECT">驳回</option>
            </select>
            <!-- #endif -->
            <!-- #ifdef MP-WEIXIN -->
            <picker :range="['通过', '驳回']" @change="extra.decision = Number($event.detail.value) === 0 ? 'APPROVE' : 'REJECT'"><view class="mobile-input">{{ extra.decision === 'APPROVE' ? '通过' : '驳回' }}</view></picker>
            <!-- #endif -->
            <template v-if="extra.decision === 'APPROVE'">
              <view v-for="(part,index) in extra.intervals" :key="index" class="mobile-subsection">
                <view class="mobile-field"><text>核定开始时间</text><NativeTextInput v-model="part.startAt" type="datetime-local" step="0.001" aria-label="核定开始时间" class="mobile-input" /></view>
                <view class="mobile-field"><text>核定结束时间</text><NativeTextInput v-model="part.endAt" type="datetime-local" step="0.001" aria-label="核定结束时间" class="mobile-input" /></view>
                <NativeActionButton class="mobile-link" @click="extra.intervals.splice(index,1)">移除这一时段</NativeActionButton>
              </view>
              <NativeActionButton class="mobile-choice" @click="extra.intervals.push(blank())">增加核定时段</NativeActionButton>
            </template>
            <view v-else class="mobile-field"><text>驳回理由</text><NativeTextInput v-model="extra.reason" aria-label="驳回理由" class="mobile-input" maxlength="1000" /></view>
          </view>
          <template v-if="item.status === 'DISPUTED'">
            <h3 class="mobile-card-subtitle">修正时段（北京时间）</h3>
            <view v-for="(part,index) in correction" :key="index" class="mobile-subsection">
              <view class="mobile-field"><text>修正开始时间</text><NativeTextInput v-model="part.startAt" type="datetime-local" aria-label="修正开始时间" class="mobile-input" /></view>
              <view class="mobile-field"><text>修正结束时间</text><NativeTextInput v-model="part.endAt" type="datetime-local" aria-label="修正结束时间" class="mobile-input" /></view>
              <NativeActionButton class="mobile-link" @click="correction.splice(index,1)">移除这一时段</NativeActionButton>
            </view>
            <NativeActionButton class="mobile-choice" @click="correction.push(blank())">增加修正时段</NativeActionButton>
          </template>
          <view class="mobile-field mobile-subsection">
            <text>{{ item.status === 'DISPUTED' ? '处理意见' : '处理意见（选填）' }}</text>
            <textarea v-model="opinion" aria-label="处理意见" class="mobile-input opinion" :maxlength="1000" placeholder="说明核对依据和处理结果" />
          </view>
          <view v-if="error" role="alert" class="mobile-error">{{ error }}</view>
          <NativeActionButton type="submit" class="mobile-primary" :disabled="saving">{{ item.status === 'DISPUTED' ? '保存异议处理' : '提交单位审核' }}</NativeActionButton>
          <NativeActionButton class="mobile-link" :disabled="saving" @click="editing = undefined; error = ''">取消</NativeActionButton>
        </NativeForm>
      </view>
      <view v-if="cases.length" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">超额计薪裁定</h2>
        <view v-for="row in cases" :key="row.caseId" class="mobile-subsection">
          <p>学生 {{ row.studentId }} · 本月上限 {{ row.limitMinutes }} 分钟</p>
          <p>{{ row.status === 'PENDING' ? '待裁定' : '已提交' }}</p>
          <NativeActionButton v-if="row.status === 'PENDING'" class="mobile-choice" @click="editOvertime(row)">录入裁定</NativeActionButton>
          <p v-else v-for="part in row.items" :key="part.workHoursId" class="mobile-hint">班次 {{ part.shiftId }} · 实绩 {{ part.verifiedMinutes }} 分钟 · 计薪 {{ part.payableMinutes }} 分钟</p>
          <NativeForm v-if="currentCase?.caseId === row.caseId" class="mobile-subsection" @submit.prevent="saveOvertime">
            <view v-for="(item,index) in declarations" :key="item.id" class="mobile-subsection">
              <h3 class="mobile-card-subtitle">工时 {{ item.id }} · 核实 {{ row.items[index]?.verifiedMinutes }} 分钟</h3>
              <view class="mobile-field"><text>最终计薪分钟</text><NativeTextInput v-model="item.payable" type="number" min="0" class="mobile-input" aria-label="最终计薪分钟" /></view>
              <view class="mobile-field"><text>批准超额分钟</text><NativeTextInput v-model="item.approved" type="number" min="0" class="mobile-input" aria-label="批准超额分钟" /></view>
              <view class="mobile-field"><text>制度依据</text><NativeTextInput v-model="item.basis" class="mobile-input" aria-label="制度依据" maxlength="1000" /></view>
            </view>
            <view v-if="error" role="alert" class="mobile-error">{{ error }}</view>
            <NativeActionButton type="submit" class="mobile-primary" :disabled="saving">提交超额裁定</NativeActionButton>
            <NativeActionButton class="mobile-link" :disabled="saving" @click="currentCase = undefined; error = ''">取消</NativeActionButton>
          </NativeForm>
        </view>
      </view>
      <view v-if="total > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
      </view>
    </main>
  </view>
</template>

<style scoped>
.review-links { display:flex; flex-wrap:wrap; justify-content:space-between; margin:-10px 0 6px }
.review-links .mobile-link { margin:0; padding:0 3px; font-size:14px }
.review-label { margin:12px 0 6px; font-weight:600 }
.evidence-note { padding:10px 12px; border-radius:10px; background:#fff5de; color:#804907; overflow-wrap:anywhere }
.opinion { min-height:96px; padding-block:10px }
</style>
