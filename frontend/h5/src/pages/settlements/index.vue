<script setup lang="ts">
import { ApiError, currentUser, errorMessage } from '@xiaofeng/api'
import { appealLabels, businessMonth, getAppeal, getAppeals, getSettlements, getStatement, sendAppeal, settlementLabels, unitReviewAppeal,
  type Appeal, type Publication, type Settlement, type SettlementLine } from '@xiaofeng/api/settlement'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const employer = ref(false)
const reviewId = ref('')
const month = ref(businessMonth())
const items = ref<Settlement[]>([])
const appeals = ref<Appeal[]>([])
const error = ref('')
const feedback = ref('')
const busy = ref(false)
const saving = ref(false)
const submitting = ref<{ publicationId: string; lineId: string }>()
const reason = ref('')
const page = ref(1)
const total = ref(0)
const focused = ref<{ statementId?: string; appealId?: string }>()
let sequence = 0

async function load() {
  const request = ++sequence
  busy.value = true
  error.value = ''
  items.value = []
  appeals.value = []
  submitting.value = undefined
  reviewId.value = ''
  total.value = 0
  try {
    if (employer.value) {
      const actor = (await currentUser()).data
      if (request !== sequence) return
      if (!actor.roles.includes('EMPLOYER') || !actor.permissions.includes('employer.settlement')) {
        error.value = '无权核实单位结算申诉'
        return
      }
      if (focused.value?.appealId) {
        const { data } = await getAppeal(focused.value.appealId)
        if (request !== sequence) return
        appeals.value = [data]
        total.value = 1
      } else {
        const { data } = await getAppeals({ status: 'PENDING_UNIT', page: page.value })
        if (request !== sequence) return
        appeals.value = data.items
        total.value = data.total
      }
      return
    }
    if (focused.value) {
      const specific = focused.value.appealId ? (await getAppeal(focused.value.appealId)).data : undefined
      if (request !== sequence) return
      const id = specific?.statementId ?? focused.value.statementId!
      const [statement, reports] = await Promise.all([getStatement(id), getAppeals({ statementId: id })])
      if (request !== sequence) return
      items.value = [statement.data]; total.value = 1; appeals.value = reports.data.items
      if (specific && !appeals.value.some(item => item.appealId === specific.appealId)) appeals.value.unshift(specific)
      return
    }
    const [statement, reports] = await Promise.all([getSettlements('me',{month:month.value,page:page.value}),getAppeals({month:month.value})])
    if (request !== sequence) return
    items.value = statement.data.items; total.value = statement.data.total; appeals.value = reports.data.items
  } catch (failure) {
    if (request !== sequence) return
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { if (request === sequence) busy.value = false }
}

function hasPending(lineId: string) {
  return appeals.value.some(row => row.lineId === lineId && row.status !== 'DECIDED')
}

function showDetails(id: string) {
  uni.navigateTo({ url: '/pages/settlements/index?statementId=' + encodeURIComponent(id) })
}

function portions(item: Settlement) {
  return [
    { key: 'main-' + item.statementId, label: '首次公示', status: item.status, lines: item.lines, publication: item.publication },
    ...item.supplements.map(row => ({key:'supplement-' + row.supplementId,label:'补结公示',status:row.status,lines:row.lines,publication:row.publication})),
  ]
}

function withinWindow(publication?: Publication) {
  const now = Date.now()
  return !!publication && now >= Date.parse(publication.publishedAt) && now < Date.parse(publication.appealDeadlineAt)
}

function begin(publication: Publication, line: SettlementLine) {
  error.value = feedback.value = ''
  submitting.value = {publicationId:publication.publicationId,lineId:line.lineId}
  reason.value = ''
}

async function submit() {
  if (saving.value || !submitting.value) return
  if (!reason.value.trim()) { error.value = '请填写申诉原因'; return }
  saving.value = true
  try {
    await sendAppeal(submitting.value.publicationId,submitting.value.lineId,reason.value.trim())
    submitting.value = undefined
    feedback.value = '已提交结算申诉'
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { saving.value = false }
}

async function review() {
  if (saving.value || !reviewId.value) return
  if (!reason.value.trim()) { error.value = '请填写核实意见'; return }
  saving.value = true
  try {
    await unitReviewAppeal(reviewId.value, reason.value.trim())
    reviewId.value = ''
    feedback.value = '单位核实意见已提交'
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { saving.value = false }
}

useH5PageQuery('/pages/settlements/index', query => {
  employer.value = query.appealStatus === 'PENDING_UNIT'
  if (query.month && /^\d{4}-\d{2}$/.test(query.month)) month.value = query.month
  page.value = 1
  feedback.value = ''
  items.value = []
  appeals.value = []
  reviewId.value = ''
  focused.value = query.statementId || query.appealId ? { statementId: query.statementId, appealId: query.appealId } : undefined
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ employer ? '单位结算申诉' : focused ? '结算明细' : '个人结算' }}</h1></view><StudentNav :employer="employer" />
    <main class="mobile-content">
      <navigator v-if="employer" class="mobile-link" url="/pages/dashboard/index" open-type="redirect">返回工作台</navigator>
      <navigator v-else-if="focused" class="mobile-link mobile-stack" url="/pages/settlements/index" open-type="redirect">查看全部结算</navigator>
      <NativeForm v-else class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="month-query">
          <view class="mobile-field"><text>结算月份</text><NativeTextInput v-model="month" type="month" aria-label="结算月份" class="mobile-input" /></view>
          <NativeActionButton class="mobile-primary" type="submit">查询结算</NativeActionButton>
        </view>
      </NativeForm>
      <p v-if="error && !submitting && !reviewId" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="busy" role="status">正在读取结算</p>
      <p v-else-if="employer && !appeals.length && !error" role="status">暂无待核实申诉</p>
      <p v-else-if="!employer && !items.length && !error" role="status">暂无已公示的结算</p>
      <view v-for="item in items" :key="item.statementId" class="mobile-card mobile-stack settlement-card">
        <view class="record-head">
          <h2 class="mobile-card-title">{{ item.month }} 月结单</h2>
          <text class="mobile-status">{{ settlementLabels[item.status] }}</text>
        </view>
        <view class="statement-total">
          <text class="mobile-value">{{ item.totals.amount }} 元</text>
          <text class="mobile-hint">计薪 {{ item.totals.payableMinutes }} 分钟</text>
        </view>
        <view class="money-line"><text>工时酬金</text><text>{{ item.totals.wages }} 元</text></view>
        <view class="money-line"><text>补贴</text><text>{{ item.totals.subsidyAmount }} 元</text></view>
        <NativeActionButton v-if="!focused" class="mobile-choice statement-link" @click="showDetails(item.statementId)">查看结算明细</NativeActionButton>
        <view v-for="part in (focused ? portions(item) : [])" :key="part.key" class="mobile-subsection">
          <h3 class="mobile-card-subtitle">{{ part.label }} · {{ settlementLabels[part.status] }}</h3>
          <p v-if="part.publication" class="mobile-hint">申诉截止 {{ timeLabel(part.publication.appealDeadlineAt) }}（北京时间）</p>
          <view v-for="line in part.lines" :key="line.lineId" class="mobile-subsection">
            <strong>{{ line.postTitle }}</strong>
            <p>计薪 {{ line.payableMinutes }} 分钟 · {{ line.hourlyRate }} 元/小时</p>
            <view class="money-line"><text>工时酬金</text><text>{{ line.wages }} 元</text></view>
            <view class="money-line"><text>补贴</text><text>{{ line.subsidyAmount }} 元</text></view>
            <view class="money-line subtotal"><text>本条合计</text><text>{{ line.amount }} 元</text></view>
            <p v-if="hasPending(line.lineId)" class="mobile-status">已提交申诉</p>
            <NativeActionButton v-else-if="part.publication && part.status === 'PUBLISHED' && withinWindow(part.publication) && submitting?.lineId !== line.lineId" class="mobile-choice" :disabled="saving"
              @click="begin(part.publication,line)">对本条明细申诉</NativeActionButton>
            <p v-else-if="part.publication && !withinWindow(part.publication)" class="mobile-hint">不在公示申诉期内</p>
            <NativeForm v-if="submitting?.lineId === line.lineId" class="mobile-subsection" @submit.prevent="submit">
              <view class="mobile-field"><text>申诉原因</text>
                <textarea v-model="reason" aria-label="申诉原因" class="mobile-input opinion" :maxlength="1000" />
              </view>
              <view v-if="error" role="alert" class="mobile-error">{{ error }}</view>
              <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">提交申诉</NativeActionButton>
              <NativeActionButton class="mobile-link" :disabled="saving" @click="submitting = undefined; error = ''">取消</NativeActionButton>
            </NativeForm>
          </view>
        </view>
        <template v-if="focused">
          <view v-for="change in item.adjustments" :key="change.adjustmentId" class="mobile-subsection">
            <strong>{{ change.before.postTitle }} · 结算调整</strong>
            <p>{{ change.before.amount }} 元 → {{ change.after.amount }} 元</p>
            <p>{{ timeLabel(change.adjustedAt) }} · {{ change.reason }}</p>
          </view>
        </template>
      </view>
      <view v-if="appeals.length" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">结算申诉</h2>
        <view v-for="appeal in appeals" :key="appeal.appealId" class="mobile-subsection">
          <p class="mobile-status">{{ appealLabels[appeal.status] }}</p>
          <p>结算明细 {{ appeal.lineId }} · {{ timeLabel(appeal.submittedAt) }}</p>
          <NativeActionButton v-if="!employer && !focused" class="mobile-link" @click="showDetails(appeal.statementId)">查看原结算单</NativeActionButton>
          <p>{{ appeal.reason }}</p>
          <p v-if="appeal.unitOpinion">单位核实意见 {{ appeal.unitOpinion }}</p>
          <template v-if="employer && appeal.status === 'PENDING_UNIT'">
            <NativeActionButton v-if="reviewId !== appeal.appealId" class="mobile-choice" :disabled="saving"
              @click="reviewId = appeal.appealId; reason = ''; error = ''">核实申诉</NativeActionButton>
            <NativeForm v-else class="mobile-stack" @submit.prevent="review">
              <view class="mobile-field"><text>核实意见</text>
                <textarea v-model="reason" aria-label="核实意见" class="mobile-input opinion" :maxlength="1000" />
              </view>
              <view v-if="error" role="alert" class="mobile-error">{{ error }}</view>
              <NativeActionButton type="submit" class="mobile-primary" :disabled="saving">提交单位核实意见</NativeActionButton>
              <NativeActionButton class="mobile-link" :disabled="saving" @click="reviewId = ''; error = ''">取消</NativeActionButton>
            </NativeForm>
          </template>
          <p v-if="appeal.decisionReason">裁定 {{ appeal.decisionReason }}</p>
          <p v-if="appeal.adjustment">调整差额 {{ appeal.adjustment.deltaAmount }} 元</p>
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
.settlement-card { position:relative; font-variant-numeric:tabular-nums }
.statement-total,.money-line { display:flex; justify-content:space-between; align-items:baseline; flex-wrap:wrap; gap:4px; margin:6px 0 }
.statement-total { margin:12px 0; padding-bottom:12px; border-bottom:1px dashed #d9e0d9 }
.money-line { color:#415950; font-size:14px }
.subtotal { font-weight:700; color:#135b4d; margin:8px 0 14px }
.statement-link { margin-top:10px; width:100% }
.opinion { min-height:96px; padding-block:10px }
.statement-link::after { content: ''; position: absolute; inset: 0; }
</style>
