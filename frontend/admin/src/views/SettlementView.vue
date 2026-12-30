<script setup lang="ts">
import { getWork, type WorkHours } from '@xiaofeng/api/attendance'
import {
  addSupplement, appealLabels, businessMonth, decideAppeal, downloadSettlement, finalizeStatements, getAppeal,
  generateStatements, getAppeals, getSettlements, getStatement, publishStatements, settlementLabels, unitReviewAppeal,
  type Appeal, type Deferred, type Settlement, type Target,
} from '@xiaofeng/api/settlement'
import { timeLabel, type BatchItem } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElDialog, ElInput, ElInputNumber, ElMessageBox, ElOption, ElPagination,
  ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useSession } from '../session'
import { useRequestFeedback } from '../useRequestFeedback'
import ReviewDrawer from '../components/ReviewDrawer.vue'

const session = useSession()
const route = useRoute()
const requestedAppealStatus = route.query.appealStatus
const appealStatus = requestedAppealStatus === 'PENDING_UNIT' || requestedAppealStatus === 'PENDING_CENTER'
  ? requestedAppealStatus : undefined
const { report } = useRequestFeedback()
const center = computed(() => session.can('center.settlement'))
const role = computed(() => center.value ? 'center' : 'employer')
const filters = ref({ month: businessMonth(), status: '', studentId: '', unitId: '' })
const rows = ref<Settlement[]>([])
const appeals = ref<Appeal[]>([])
const total = ref(0)
const page = ref(1)
const appealPage = ref(1)
const appealTotal = ref(0)
const selected = ref<Settlement[]>([])
const drafts = computed(() => selected.value.filter(row => row.status === 'DRAFT'))
const published = computed(() => selected.value.filter(row => row.status === 'PUBLISHED'))
const staleSelection = computed(() => selected.value.some(row => row.month !== filters.value.month))
const current = ref<Settlement>()
const currentAppeal = ref<Appeal>()
const choices = ref<WorkHours[]>([])
const dates = ref<number>()
const loading = ref(false)
const saving = ref(false)
const detailLoading = ref(false)
const detailOpen = ref(false)
const generateOpen = ref(false)
const supplementOpen = ref(false)
const appealOpen = ref(false)
const studentIds = ref<string[]>([])
const manualStudents = ref('')
const revisions = ref<string[]>([])
const manualRevisions = ref('')
const reason = ref('')
const error = ref('')
const formError = ref('')
const notice = ref('')
let sequence = 0
let detailSequence = 0

const deferredLabels: Record<string, string> = {
  ATTENDANCE_PENDING: '考勤待核实',
  WORK_HOURS_NOT_LOCKED: '工时未锁定',
  OVERTIME_PENDING: '超额计薪待裁定',
  OVERTIME_BASIS_INCOMPLETE: '超额计薪依据不足',
}

const studentChoices = computed(() => [...new Set(choices.value.map(row => row.studentId))])
const revisionChoices = computed(() => choices.value.filter(row =>
  row.studentId === current.value?.studentId && row.status === 'LOCKED'))
const ids = (values: string[], text: string) => [...new Set([...values, ...text.split(/[\s,，]+/).filter(Boolean)])]

function describe<T>(result: BatchItem<T | Deferred>, success: string) {
  if (result.code === 'OK') return result.key + ' · ' + success
  const data = result.data
  const reasons = data && typeof data === 'object' && 'reasons' in data && Array.isArray(data.reasons)
    ? data.reasons.map(reason => deferredLabels[reason] ?? reason).join('、') : ''
  return result.key + ' · ' + result.message + (reasons ? ' · ' + reasons : '')
}

async function load() {
  const version = ++sequence
  loading.value = true
  error.value = ''
  try {
    const [statements, complaints] = await Promise.all([
      appealStatus ? undefined : getSettlements(role.value, { ...filters.value, page: page.value }),
      getAppeals({month: appealStatus ? undefined : filters.value.month, status: appealStatus, page: appealPage.value}),
    ])
    if (version !== sequence) return
    rows.value = statements?.data.items ?? []
    total.value = statements?.data.total ?? 0
    appeals.value = complaints.data.items
    appealTotal.value = complaints.data.total
    selected.value = []
  } catch (failure) { if (version === sequence) error.value = report(failure) }
  finally { if (version === sequence) loading.value = false }
}

function filter() { page.value = 1; appealPage.value = 1; void load() }

async function detail(id: string) {
  const version = ++detailSequence
  detailLoading.value = true
  detailOpen.value = true
  formError.value = ''
  current.value = undefined
  try {
    const { data } = await getStatement(id)
    if (version === detailSequence) current.value = data
  } catch (failure) { if (version === detailSequence) formError.value = report(failure) }
  finally { if (version === detailSequence) detailLoading.value = false }
}

async function findChoices(month: string) {
  try { choices.value = (await getWork('center', { month, pageSize: 100 })).data.items }
  catch (failure) { formError.value = report(failure) }
}

function openGenerate() {
  choices.value = []
  studentIds.value = []
  manualStudents.value = ''
  formError.value = ''
  generateOpen.value = true
  void findChoices(filters.value.month)
}

async function generate() {
  const requested = ids(studentIds.value, manualStudents.value)
  if (saving.value) return
  if (!requested.length) { formError.value = '请选择或填写学生 ID'; return }
  saving.value = true
  formError.value = ''
  try {
    const { data } = await generateStatements(filters.value.month, requested)
    notice.value = data.map(item => describe(item,'草稿已生成')).join('。')
    generateOpen.value = false
    await load()
  } catch (failure) { formError.value = report(failure) }
  finally { saving.value = false }
}

function openSupplement() {
  if (!current.value) return
  choices.value = []
  revisions.value = []
  manualRevisions.value = ''
  reason.value = ''
  formError.value = ''
  supplementOpen.value = true
  void findChoices(current.value.month)
}

async function supplement() {
  const row = current.value
  if (!row || saving.value) return
  const requested = ids(revisions.value, manualRevisions.value)
  if (!requested.length || !reason.value.trim()) { formError.value = '请填写工时版本及补结理由'; return }
  saving.value = true
  formError.value = ''
  try {
    await addSupplement(row.statementId,requested,reason.value.trim())
    supplementOpen.value = false
    current.value = (await getStatement(row.statementId)).data
    notice.value = '补结草稿已生成'
    await load()
  } catch (failure) { formError.value = report(failure) }
  finally { saving.value = false }
}

async function change(action: 'publish'|'finalize', targets: Target[], month = filters.value.month) {
  if (saving.value || !targets.length) return
  saving.value = true
  error.value = ''
  formError.value = ''
  try {
    const scope = month + '，共 ' + targets.length + ' 份。'
    const period = dates.value ? '公示 ' + dates.value + ' 天。' : '按默认公示期执行。'
    await ElMessageBox.confirm(scope + (action === 'publish' ? period + '公示后开始计算各自的申诉期。' : '定稿后原明细将保持只读。'),
      action === 'publish' ? '确认公示' : '确认定稿')
    const output = action === 'publish'
      ? (await publishStatements(month, targets, dates.value)).data.map(item => describe(item,'已公示'))
      : (await finalizeStatements(month, targets)).data.map(item => describe(item,'已定稿'))
    notice.value = output.join('。')
    if (current.value) current.value = (await getStatement(current.value.statementId)).data
    await load()
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close') {
      if (detailOpen.value) formError.value = report(failure)
      else error.value = report(failure)
    }
  } finally { saving.value = false }
}

const originalTarget = (row: Settlement): Target => ({ kind: 'STATEMENT', id: row.statementId })

function batch(action: 'publish'|'finalize') {
  if (staleSelection.value || loading.value) return
  const targets = (action === 'publish' ? drafts.value : published.value).map(originalTarget)
  if (!targets.length) { error.value = action === 'publish' ? '请勾选待公示月结单' : '请勾选已公示月结单'; return }
  void change(action, targets)
}

function openAppeal(value: Appeal) {
  currentAppeal.value = value
  reason.value = ''
  manualRevisions.value = ''
  formError.value = ''
  appealOpen.value = true
}

async function saveAppeal(decision?: 'UPHOLD'|'ADJUST') {
  const complaint = currentAppeal.value
  if (!complaint || saving.value) return
  const note = reason.value.trim()
  if (!note) { formError.value = '请填写处理意见'; return }
  const versions = ids([],manualRevisions.value)
  if (decision === 'ADJUST' && !versions.length) { formError.value = '请填写核定的工时版本 ID'; return }
  saving.value = true
  formError.value = ''
  try {
    const result = decision ? await decideAppeal(complaint.appealId,{
      decision,reason:note,workHourRevisionIds:decision === 'ADJUST' ? versions : undefined,
    }) : await unitReviewAppeal(complaint.appealId,note)
    currentAppeal.value = result.data
    notice.value = '申诉处理已保存'
    await load()
  } catch (failure) { formError.value = report(failure) }
  finally { saving.value = false }
}

async function exportList() {
  try { await downloadSettlement(filters.value.month, center.value ? filters.value.unitId || undefined : undefined) }
  catch (failure) { error.value = report(failure) }
}

onMounted(async () => {
  await load()
  if (typeof route.query.appealId === 'string') {
    try { openAppeal((await getAppeal(route.query.appealId)).data) }
    catch (failure) { error.value = report(failure) }
  } else if (typeof route.query.statementId === 'string') await detail(route.query.statementId)
})
</script>

<template>
  <section aria-labelledby="settlements-title">
    <div class="page-heading"><h1 id="settlements-title">{{ center ? '结算与公示' : '本单位结算' }}</h1></div>
    <p v-if="notice" class="success-notice" role="status">{{ notice }}</p>
    <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton></div>
    <div v-if="!appealStatus" class="content-panel">
      <div class="section-actions">
        <label for="settlement-month">结算月份</label><input id="settlement-month" v-model="filters.month" type="month" class="date-field">
        <ElSelect v-model="filters.status" aria-label="状态" placeholder="全部状态" clearable class="compact-filter">
          <ElOption v-for="(label,value) in settlementLabels" :key="value" :label="label" :value="value" />
        </ElSelect>
        <ElInput v-if="center" v-model="filters.studentId" aria-label="学生 ID" placeholder="学生 ID" class="compact-filter" />
        <ElInput v-if="center" v-model="filters.unitId" aria-label="单位 ID" placeholder="单位 ID" class="compact-filter" />
        <ElButton type="primary" @click="filter">查询</ElButton>
        <ElButton @click="exportList">导出定稿清单</ElButton>
      </div>
      <div class="statement-heading">
        <h2>月结单 <span>{{ total }} 份</span></h2>
        <ElButton v-if="center" type="primary" @click="openGenerate">生成月结单</ElButton>
      </div>
      <div v-if="center" class="batch-bar">
        <strong aria-live="polite">已选 {{ selected.length }} 份</strong>
        <label for="publish-days">本次公示天数</label><ElInputNumber id="publish-days" v-model="dates" :precision="0" :min="1" placeholder="按默认规则" />
        <ElButton :disabled="!drafts.length || staleSelection || loading" :loading="saving" @click="batch('publish')">批量公示（{{ drafts.length }}）</ElButton>
        <ElButton :disabled="!published.length || staleSelection || loading" :loading="saving" @click="batch('finalize')">批量定稿（{{ published.length }}）</ElButton>
        <span v-if="staleSelection" role="alert">月份已更改，请重新查询并选择月结单。</span>
      </div>
      <ElTable v-loading="loading" :data="rows" row-key="statementId" empty-text="暂无月结单"
        @selection-change="(items: Settlement[]) => selected = items">
        <ElTableColumn v-if="center" type="selection" width="44" :selectable="(row: Settlement) => row.status !== 'FINALIZED'" />
        <ElTableColumn prop="statementId" label="月结单 ID" min-width="110" />
        <ElTableColumn prop="studentId" label="学生 ID" min-width="104" />
        <ElTableColumn prop="month" label="月份" min-width="104" />
        <ElTableColumn label="计薪（分钟）" min-width="122" align="right"><template #default="{row}">{{ row.totals.payableMinutes }}</template></ElTableColumn>
        <ElTableColumn label="金额（元）" min-width="123" align="right"><template #default="{row}"><strong>{{ row.totals.amount }}</strong></template></ElTableColumn>
        <ElTableColumn label="状态" min-width="108"><template #default="{row}"><ElTag>{{ settlementLabels[row.status as Settlement['status']] }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="操作" width="100"><template #default="{row}"><ElButton link type="primary" @click="detail(row.statementId)">查看明细</ElButton></template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="total > 20" class="pagination" v-model:current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
    </div>
    <div class="content-panel" :class="{ 'section-panel': !appealStatus }">
      <h2 class="appeal-heading" id="appeals">{{ appealStatus ? appealLabels[appealStatus] : '' }}结算申诉 <span>{{ appealTotal }} 件</span></h2>
      <ElTable v-loading="loading" :data="appeals" empty-text="暂无申诉">
        <ElTableColumn prop="studentId" label="月结单 ID" min-width="112"><template #default="{row}">{{ row.statementId }}</template></ElTableColumn>
        <ElTableColumn prop="reason" label="申诉原因" min-width="208" />
        <ElTableColumn label="提交时间" min-width="157"><template #default="{row}">{{ timeLabel(row.submittedAt) }}</template></ElTableColumn>
        <ElTableColumn label="状态" min-width="123"><template #default="{row}">{{ appealLabels[row.status as Appeal['status']] }}</template></ElTableColumn>
        <ElTableColumn label="操作" min-width="104"><template #default="{row}"><ElButton link type="primary" @click="openAppeal(row)">查看申诉</ElButton></template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="appealTotal > 20" class="pagination" v-model:current-page="appealPage" :page-size="20" :total="appealTotal"
        layout="total, prev, pager, next" @current-change="load" />
    </div>

    <ElDialog v-model="detailOpen" title="月结明细" width="min(860px,94vw)" :close-on-click-modal="!saving">
      <p v-if="detailLoading" role="status">正在读取月结明细</p>
      <ElAlert v-if="formError && !supplementOpen" :title="formError" type="error" :closable="false" class="form-error" />
      <template v-if="current">
        <div class="statement-summary">
          <div><strong>{{ current.month }} 月结单</strong><ElTag>{{ settlementLabels[current.status] }}</ElTag></div>
          <div>计薪 <strong>{{ current.totals.payableMinutes }} 分钟</strong></div>
          <div>合计 <strong class="statement-amount">{{ current.totals.amount }} 元</strong></div>
        </div>
        <p v-if="current.publication">个人申诉截止 {{ timeLabel(current.publication.appealDeadlineAt) }}（北京时间）</p>
        <ElTable :data="current.lines" empty-text="暂无原单明细">
          <ElTableColumn prop="postTitle" label="岗位" min-width="150" />
          <ElTableColumn align="right" prop="payableMinutes" label="计薪分钟" min-width="105" />
          <ElTableColumn align="right" prop="wages" label="酬金（元）" min-width="104" />
          <ElTableColumn align="right" prop="subsidyAmount" label="补贴（元）" min-width="104" />
          <ElTableColumn align="right" prop="amount" label="金额（元）" min-width="104" />
        </ElTable>
        <div v-if="center" class="section-actions">
          <ElButton v-if="current.status === 'DRAFT'" type="primary" :loading="saving" @click="change('publish',[originalTarget(current)],current.month)">公示原单</ElButton>
          <ElButton v-if="current.status === 'PUBLISHED'" type="primary" :loading="saving" @click="change('finalize',[originalTarget(current)],current.month)">定稿原单</ElButton>
          <ElButton v-if="current.status === 'FINALIZED' && current.supplements.every(row => row.status === 'FINALIZED')" @click="openSupplement">新建补结</ElButton>
        </div>
        <div v-for="row in current.supplements" :key="row.supplementId" class="section-panel">
          <h3>补结 {{ row.supplementId }} · {{ settlementLabels[row.status] }}</h3>
          <p>{{ row.reason }} · 合计 {{ row.totals.amount }} 元</p>
          <p v-if="row.publication">申诉截止 {{ timeLabel(row.publication.appealDeadlineAt) }}</p>
          <ElTable :data="row.lines" empty-text="暂无补结明细">
            <ElTableColumn prop="postTitle" label="岗位" min-width="145" />
            <ElTableColumn align="right" prop="payableMinutes" label="计薪分钟" min-width="110" />
            <ElTableColumn align="right" prop="amount" label="补结金额（元）" min-width="126" />
          </ElTable>
          <div v-if="center" class="section-actions">
            <ElButton v-if="row.status === 'DRAFT'" :loading="saving" @click="change('publish',[{kind:'SUPPLEMENT',id:row.supplementId}],current.month)">公示补结</ElButton>
            <ElButton v-if="row.status === 'PUBLISHED'" :loading="saving" @click="change('finalize',[{kind:'SUPPLEMENT',id:row.supplementId}],current.month)">定稿补结</ElButton>
          </div>
        </div>
        <div v-if="current.adjustments.length" class="section-panel">
          <h3>裁定调整</h3>
          <p v-for="adjustment in current.adjustments" :key="adjustment.adjustmentId">
            明细 {{ adjustment.lineId }} · {{ adjustment.before.amount }} 元 → {{ adjustment.after.amount }} 元 · {{ adjustment.reason }}
          </p>
        </div>
      </template>
    </ElDialog>

    <ElDialog v-model="generateOpen" title="生成月结单" width="min(590px,90vw)">
      <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
      <p>结算月份 {{ filters.month }}</p>
      <ElSelect v-model="studentIds" aria-label="从本月工时选取学生" placeholder="从本月工时选取学生" multiple class="full-width">
        <ElOption v-for="id in studentChoices" :key="id" :label="'学生 ' + id" :value="id" />
      </ElSelect>
      <div class="section-panel">
        <label for="settlement-students" class="form-label">补充学生 ID（空格或逗号分隔）</label>
        <ElInput id="settlement-students" v-model="manualStudents" type="textarea" />
      </div>
      <div class="dialog-actions"><ElButton type="primary" :loading="saving" @click="generate">生成月结单</ElButton></div>
    </ElDialog>

    <ElDialog v-model="supplementOpen" title="新建补结" width="min(590px,90vw)">
      <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
      <ElSelect v-model="revisions" aria-label="已锁定工时版本" placeholder="选择已锁定工时版本" multiple class="full-width">
        <ElOption v-for="row in revisionChoices" :key="row.revisionId" :value="row.revisionId"
          :label="'版本 ' + row.revisionId + ' · 班次 ' + row.shiftId + ' · ' + row.finalPayableMinutes + ' 分钟'" />
      </ElSelect>
      <div class="section-panel">
        <label for="supplement-versions" class="form-label">补充工时版本 ID</label>
        <ElInput id="supplement-versions" v-model="manualRevisions" />
      </div>
      <div class="section-panel">
        <label for="supplement-note" class="form-label">补结理由</label>
        <ElInput id="supplement-note" v-model="reason" type="textarea" maxlength="1000" />
      </div>
      <div class="dialog-actions"><ElButton type="primary" :loading="saving" @click="supplement">保存补结</ElButton></div>
    </ElDialog>

    <ReviewDrawer v-model="appealOpen" title="结算申诉" size="min(620px,96vw)" :saving="saving" :record="currentAppeal">
      <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
      <template v-if="currentAppeal">
        <p>{{ appealLabels[currentAppeal.status] }} · 明细 {{ currentAppeal.lineId }}</p>
        <p>{{ currentAppeal.reason }}</p>
        <p v-if="currentAppeal.unitOpinion">单位意见 {{ currentAppeal.unitOpinion }}</p>
        <p v-if="currentAppeal.decisionReason">中心裁定 {{ currentAppeal.decisionReason }}</p>
        <p v-if="currentAppeal.adjustment">调整差额 {{ currentAppeal.adjustment.deltaAmount }} 元</p>
        <template v-if="(!center && currentAppeal.status === 'PENDING_UNIT') || (center && currentAppeal.status === 'PENDING_CENTER')">
          <label for="appeal-note" class="form-label">处理意见</label><ElInput id="appeal-note" v-model="reason" type="textarea" maxlength="1000" />
          <template v-if="center">
            <div class="section-panel">
              <label for="appeal-revisions" class="form-label">调整时填写已锁定工时版本 ID（空格或逗号分隔）</label>
              <ElInput id="appeal-revisions" v-model="manualRevisions" />
            </div>
            <div class="dialog-actions">
              <ElButton :loading="saving" @click="saveAppeal('UPHOLD')">维持原结算</ElButton>
              <ElButton type="primary" :loading="saving" @click="saveAppeal('ADJUST')">确认调整</ElButton>
            </div>
          </template>
          <div v-else class="dialog-actions"><ElButton type="primary" :loading="saving" @click="saveAppeal()">提交单位核实意见</ElButton></div>
        </template>
      </template>
    </ReviewDrawer>
  </section>
</template>

<style scoped>
.statement-heading,.batch-bar,.statement-summary { display:flex; align-items:center; flex-wrap:wrap; gap:12px; margin-bottom:14px }
.statement-heading,.statement-summary { justify-content:space-between }
.statement-heading h2,.appeal-heading { margin:0; font-size:17px }
.appeal-heading { margin-bottom:16px; scroll-margin-top:86px }
h2 span { margin-left:6px; color:var(--muted); font-size:14px; font-weight:400 }
.batch-bar,.statement-summary { padding:14px 16px; border-radius:12px; background:#f3f7f4 }
.batch-bar strong { margin-right:auto }
.batch-bar .el-button { margin:0 }
.batch-bar [role=alert] { color:#973914; width:100% }
.statement-summary .el-tag { margin-left:10px }
.statement-summary strong { font-variant-numeric:tabular-nums }
.statement-amount { font-size:23px; color:#155948 }
</style>
