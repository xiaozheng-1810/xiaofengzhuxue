<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { appealLabels, businessMonth, getAppeal, getAppeals, getSettlements, getStatement, sendAppeal, settlementLabels,
  type Appeal, type Publication, type Settlement, type SettlementLine } from '@xiaofeng/api/settlement'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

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

useH5PageQuery('/pages/settlements/index', query => {
  focused.value = query.statementId || query.appealId ? { statementId: query.statementId, appealId: query.appealId } : undefined
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1>个人结算</h1></view><StudentNav />
    <main class="mobile-content">
      <NativeActionButton v-if="focused" class="mobile-link mobile-stack" @click="focused = undefined; load()">查看全部结算</NativeActionButton>
      <NativeForm v-else class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="mobile-field"><text>结算月份</text><NativeTextInput v-model="month" type="month" aria-label="结算月份" class="mobile-input" /></view>
        <NativeActionButton class="mobile-primary" type="submit">查询结算</NativeActionButton>
      </NativeForm>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="busy" role="status">正在读取结算</p>
      <p v-else-if="!items.length && !error" role="status">本月暂无已公示的结算</p>
      <view v-for="item in items" :key="item.statementId" class="mobile-card mobile-stack">
        <h2>{{ item.month }} 月结单</h2>
        <p><strong>{{ item.totals.amount }} 元</strong> · 计薪 {{ item.totals.payableMinutes }} 分钟</p>
        <view v-for="part in portions(item)" :key="part.key" class="mobile-subsection">
          <h3>{{ part.label }} · {{ settlementLabels[part.status] }}</h3>
          <p v-if="part.publication" class="mobile-hint">申诉截止 {{ timeLabel(part.publication.appealDeadlineAt) }}（北京时间）</p>
          <view v-for="line in part.lines" :key="line.lineId" class="mobile-subsection">
            <strong>{{ line.postTitle }}</strong>
            <p>工时酬金 {{ line.wages }} 元 · 补贴 {{ line.subsidyAmount }} 元 · 合计 {{ line.amount }} 元</p>
            <NativeActionButton v-if="part.publication && part.status === 'PUBLISHED' && withinWindow(part.publication)" class="mobile-choice"
              @click="begin(part.publication,line)">对本条明细申诉</NativeActionButton>
            <NativeForm v-if="submitting?.lineId === line.lineId" class="mobile-subsection" @submit.prevent="submit">
              <view class="mobile-field"><text>申诉原因</text><NativeTextInput v-model="reason" aria-label="申诉原因" class="mobile-input" maxlength="1000" /></view>
              <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">提交申诉</NativeActionButton>
            </NativeForm>
          </view>
        </view>
      </view>
      <view v-if="appeals.length" class="mobile-card mobile-stack">
        <h2>结算申诉</h2>
        <view v-for="appeal in appeals" :key="appeal.appealId" class="mobile-subsection">
          <p class="mobile-status">{{ appealLabels[appeal.status] }}</p>
          <p>{{ appeal.reason }}</p>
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
