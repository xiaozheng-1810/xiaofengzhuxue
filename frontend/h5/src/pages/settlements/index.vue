<script setup lang="ts">
import { ApiError, currentUser, errorMessage, isDemoMode } from '@xiaofeng/api'
import { appealLabels, businessMonth, getAppeal, getAppeals, getSettlements, getStatement, sendAppeal, settlementLabels, unitReviewAppeal,
  type Appeal, type Publication, type Settlement, type SettlementLine } from '@xiaofeng/api/settlement'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const employer = ref(false)
const demo = isDemoMode()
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

async function load() {
  busy.value = true
  error.value = ''
  try {
    if (employer.value) {
      const actor = (await currentUser()).data
      if (!actor.roles.includes('EMPLOYER') || !actor.permissions.includes('employer.settlement')) {
        error.value = '无权核实单位结算申诉'
        return
      }
      if (focused.value?.appealId) {
        appeals.value = [(await getAppeal(focused.value.appealId)).data]
        total.value = 1
      } else {
        const { data } = await getAppeals({ status: 'PENDING_UNIT', page: page.value })
        appeals.value = data.items
        total.value = data.total
      }
      return
    }
    if (focused.value) {
      const id = focused.value.statementId ?? (await getAppeal(focused.value.appealId!)).data.statementId
      const [statement, reports] = await Promise.all([getStatement(id), getAppeals({ statementId: id })])
      items.value = [statement.data]; total.value = 1; appeals.value = reports.data.items
      return
    }
    const [statement, reports] = await Promise.all([getSettlements('me',{month:month.value,page:page.value}),getAppeals({month:month.value})])
    items.value = statement.data.items; total.value = statement.data.total; appeals.value = reports.data.items
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { busy.value = false }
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
    feedback.value = demo ? '已模拟中心裁定，学生可在消息中查看结果' : '单位核实意见已提交'
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { saving.value = false }
}

useH5PageQuery('/pages/settlements/index', query => {
  employer.value = query.appealStatus === 'PENDING_UNIT'
  items.value = []
  appeals.value = []
  reviewId.value = ''
  focused.value = query.statementId || query.appealId ? { statementId: query.statementId, appealId: query.appealId } : undefined
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ employer ? '单位结算申诉' : '个人结算' }}</h1></view><StudentNav v-if="!employer" />
    <main class="mobile-content">
      <navigator v-if="employer" class="mobile-link" url="/pages/dashboard/index" open-type="redirect">返回工作台</navigator>
      <NativeActionButton v-else-if="focused" class="mobile-link mobile-stack" @click="focused = undefined; load()">查看全部结算</NativeActionButton>
      <NativeForm v-else class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="mobile-field"><text>结算月份</text><NativeTextInput v-model="month" type="month" aria-label="结算月份" class="mobile-input" /></view>
        <NativeActionButton class="mobile-primary" type="submit">查询结算</NativeActionButton>
      </NativeForm>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="busy" role="status">正在读取结算</p>
      <p v-else-if="employer && !appeals.length && !error" role="status">暂无待核实申诉</p>
      <p v-else-if="!employer && !items.length && !error" role="status">本月暂无已公示的结算</p>
      <view v-for="item in items" :key="item.statementId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ item.month }} 月结单</h2>
        <p><strong>{{ item.totals.amount }} 元</strong> · 计薪 {{ item.totals.payableMinutes }} 分钟</p>
        <view v-for="part in portions(item)" :key="part.key" class="mobile-subsection">
          <h3 class="mobile-card-subtitle">{{ part.label }} · {{ settlementLabels[part.status] }}</h3>
          <p v-if="part.publication" class="mobile-hint">申诉截止 {{ timeLabel(part.publication.appealDeadlineAt) }}（北京时间）</p>
          <view v-for="line in part.lines" :key="line.lineId" class="mobile-subsection">
            <strong>{{ line.postTitle }}</strong>
            <p>工时酬金 {{ line.wages }} 元 · 补贴 {{ line.subsidyAmount }} 元 · 合计 {{ line.amount }} 元</p>
            <NativeActionButton v-if="part.publication && part.status === 'PUBLISHED' && withinWindow(part.publication) && !(demo && appeals.some(row => row.lineId === line.lineId))" class="mobile-choice"
              @click="begin(part.publication,line)">对本条明细申诉</NativeActionButton>
            <NativeForm v-if="submitting?.lineId === line.lineId" class="mobile-subsection" @submit.prevent="submit">
              <view class="mobile-field"><text>申诉原因</text><NativeTextInput v-model="reason" aria-label="申诉原因" class="mobile-input" maxlength="1000" /></view>
              <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">提交申诉</NativeActionButton>
            </NativeForm>
          </view>
        </view>
      </view>
      <view v-if="appeals.length" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">结算申诉</h2>
        <view v-for="appeal in appeals" :key="appeal.appealId" class="mobile-subsection">
          <p class="mobile-status">{{ appealLabels[appeal.status] }}</p>
          <p v-if="employer">结算明细 {{ appeal.lineId }} · {{ timeLabel(appeal.submittedAt) }}</p>
          <p>{{ appeal.reason }}</p>
          <p v-if="appeal.unitOpinion">单位核实意见 {{ appeal.unitOpinion }}</p>
          <template v-if="employer && appeal.status === 'PENDING_UNIT'">
            <NativeActionButton v-if="reviewId !== appeal.appealId" class="mobile-choice" :disabled="saving"
              @click="reviewId = appeal.appealId; reason = ''">核实申诉</NativeActionButton>
            <NativeForm v-else class="mobile-stack" @submit.prevent="review">
              <view class="mobile-field"><text>核实意见</text><NativeTextInput v-model="reason" aria-label="核实意见" maxlength="1000" class="mobile-input" /></view>
              <NativeActionButton type="submit" class="mobile-primary" :disabled="saving">提交单位核实意见</NativeActionButton>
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
