<script setup lang="ts">
import type { DictionaryItem } from '@xiaofeng/api'
import NavigationIcon from '../components/NavigationIcon.vue'
import { addShifts, cancelShift, chinaTime, createPost, decideApplication, decideLeave, getCategories,
  getEmployerPost, getEmployerPosts, getEmployerShifts, getLocations, getRoster, listApplications, listLeaves, listShiftChanges, proposeShiftChange,
  sendInvitations, setPublication, shiftChangeLabels, submitPost, timeLabel, updatePost,
  type Application, type Assignment, type LeaveRequest, type Location, type Post, preparePostDraft, type Shift, type ShiftChange, type Subsidy } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElInputNumber, ElMessageBox,
  ElOption, ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { getShiftTodoItems, getTodoShifts, shiftTodo, todoLabels } from '@xiaofeng/api/dashboard'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useRequestFeedback } from '../useRequestFeedback'

const { report } = useRequestFeedback()
const route = useRoute()
const todo = ref(shiftTodo(route.query.todo))
const detailPage = ref(1)
const detailTotal = ref(0)
const posts = ref<Post[]>([])
const categories = ref<DictionaryItem[]>([])
const locations = ref<Location[]>([])
const page = ref(1)
const total = ref(0)
const keyword = ref('')
const status = ref(route.query.status === 'PUBLISHED' ? 'PUBLISHED' : '')
const shiftPanel = ref<HTMLElement>()
const detailHeading = ref<HTMLElement>()
const shiftPage = ref(1)
const shiftTotal = ref(0)
const listBusy = ref(false)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const feedback = ref('')
const selected = ref<Post>()
const shifts = ref<Shift[]>([])
const shift = ref<Shift>()
const candidates = ref<Application[]>([])
const roster = ref<Assignment[]>([])
const leaves = ref<LeaveRequest[]>([])
const changes = ref<ShiftChange[]>([])
const shiftLoading = ref(false)
const allShifts = ref<Shift[]>([])
const moveAssignment = ref<Assignment>()
const targetShift = ref('')
const moveOpen = ref(false)
const editOpen = ref(false)
const editId = ref<string>()
const errors = ref('')
const times = ref([{ startAt: '', endAt: '', applicationDeadlineAt: '', capacity: 1 }])
const repeatWeeks = ref(1)
const scheduleOpen = ref(false)
const form = reactive({ title: '', description: '', eligibility: '', categoryId: '', locationId: '', hourlyRate: '',
  amount: '', condition: 'FULL_SHIFT' as Subsidy['condition'], thresholdMinutes: undefined as number | undefined })
const statusNames = { DRAFT: '草稿', PENDING_REVIEW: '待审核', RETURNED: '已退回', PUBLISHED: '已发布', UNPUBLISHED: '已下架' }
const applicationNames = { PENDING: '待录用', WAITLISTED: '候补', HIRED: '已录用', REJECTED: '已拒绝', WITHDRAWN: '已撤回', CLOSED: '已关闭' }
let changeNo = 0
let listSequence = 0

function filter() {
  page.value = 1
  selected.value = undefined
  shift.value = undefined
  void load()
}

async function load() {
  const sequence = ++listSequence
  loading.value = true
  error.value = ''
  try {
    if (todo.value) {
      const { data } = await getTodoShifts(todo.value, page.value)
      if (sequence !== listSequence) return
      shifts.value = data.items
      total.value = data.total
      return
    }
    const [{ data }, categoriesResponse, locationsResponse] = await Promise.all([
      getEmployerPosts({ page: page.value, keyword: keyword.value.trim(), status: status.value }), getCategories(), getLocations({pageSize:100}),
    ])
    if (sequence !== listSequence) return
    posts.value = data.items
    total.value = data.total
    categories.value = categoriesResponse.data
    locations.value = locationsResponse.data.items
    const active = posts.value.find(item => item.postId === selected.value?.postId)
    if (active) selected.value = active
  } catch (failure) { if (sequence === listSequence) error.value = report(failure) }
  finally { if (sequence === listSequence) loading.value = false }
}

async function view(post: Post, requestedPage = 1) {
  selected.value = post
  const current = ++changeNo
  shiftPage.value = requestedPage
  shiftTotal.value = 0
  listBusy.value = true
  shiftLoading.value = false
  shift.value = undefined
  shifts.value = []
  await nextTick()
  shiftPanel.value?.scrollIntoView({ block: 'start' })
  try {
    const { data } = await getEmployerShifts({ postId: post.postId, page: requestedPage, pageSize: 20 })
    if (current === changeNo) {
      shifts.value = data.items
      shiftTotal.value = data.total
    }
  } catch (failure) { if (current === changeNo) error.value = report(failure) }
  finally { if (current === changeNo) listBusy.value = false }
}

const attempted = ref(false)
const checked = computed(() => preparePostDraft(form))
const issues = computed(() => attempted.value ? checked.value.issues : {})

function edit(post?: Post) {
  attempted.value = false
  const draft = post?.draft
  editId.value = post?.postId
  Object.assign(form, { title: draft?.title ?? '', description: draft?.description ?? '', eligibility: draft?.eligibility ?? '',
    categoryId: draft?.categoryId ?? '', locationId: draft?.locationId ?? '', hourlyRate: draft?.hourlyRate ?? '',
    amount: draft?.subsidy?.amount ?? '', condition: draft?.subsidy?.condition ?? 'FULL_SHIFT',
    thresholdMinutes: draft?.subsidy?.thresholdMinutes })
  errors.value = ''
  editOpen.value = true
}

async function save() {
  if (saving.value) return
  attempted.value = true
  errors.value = ''
  const input = checked.value.draft
  if (!input) {
    await nextTick()
    document.querySelector<HTMLElement>('.post-fields .is-error :is(input, textarea)')?.focus()
    return
  }
  saving.value = true
  try {
    const result = editId.value ? await updatePost(editId.value, input) : await createPost(input)
    editOpen.value = false
    if (!editId.value) {
      page.value = 1
      keyword.value = ''
      status.value = ''
    }
    await load()
    await view(result.data)
    feedback.value = '岗位资料已保存'
  } catch (failure) { errors.value = report(failure) }
  finally { saving.value = false }
}

async function postAction(post: Post, action: 'submit' | 'publish' | 'unpublish') {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    if (action === 'unpublish') {
      await ElMessageBox.confirm('下架后将关闭未录用的报名和补位邀请，已录用排班保留。', '确认下架岗位', {
        confirmButtonText: '确认下架', cancelButtonText: '取消', type: 'warning',
      })
    }
    if (action === 'submit') await submitPost(post.postId)
    else await setPublication(post.postId, action === 'publish')
    feedback.value = action === 'submit' ? '已送交资助管理中心审核' : action === 'publish' ? '岗位已重新上架' : '岗位已下架'
    await load()
    if (selected.value?.postId === post.postId) {
      await view((await getEmployerPost(post.postId)).data, shiftPage.value)
    }
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close') error.value = report(failure)
  }
  finally { saving.value = false }
}

function newSchedule() {
  times.value = [{ startAt: '', endAt: '', applicationDeadlineAt: '', capacity: 1 }]
  repeatWeeks.value = 1
  errors.value = ''
  scheduleOpen.value = true
}

async function saveSchedule() {
  if (!selected.value || saving.value) return
  saving.value = true
  errors.value = ''
  try {
    if (!Number.isInteger(repeatWeeks.value) || repeatWeeks.value < 1 || repeatWeeks.value > 52
        || times.value.length * repeatWeeks.value > 200) {
      errors.value = '重复周数须为 1 至 52，展开后每批最多 200 个班次'
      return
    }
    const expanded = Array.from({ length: repeatWeeks.value }, (_, week) => times.value.map(item => ({
      startAt: weeklyTime(item.startAt, week), endAt: weeklyTime(item.endAt, week),
      capacity: item.capacity, applicationDeadlineAt: weeklyTime(item.applicationDeadlineAt, week),
    }))).flat()
    await addShifts(selected.value.postId, expanded)
    scheduleOpen.value = false
    await view(selected.value)
    feedback.value = '班次已保存'
  } catch (failure) { errors.value = report(failure) }
  finally { saving.value = false }
}

function weeklyTime(localTime: string, week: number) {
  const timestamp = Date.parse(chinaTime(localTime))
  if (Number.isNaN(timestamp)) throw new Error('请填写完整的班次日期和时间')
  const offset = (week * 7 * 24 + 8) * 3600000
  return new Date(timestamp + offset).toISOString().slice(0, 19) + '+08:00'
}

async function openShift(item: Shift, requestedPage = 1) {
  detailPage.value = requestedPage
  shift.value = item
  const current = ++changeNo
  shiftLoading.value = true
  error.value = ''
  candidates.value = []; roster.value = []; leaves.value = []; changes.value = []
  await nextTick()
  detailHeading.value?.scrollIntoView({ block: 'start' })
  try {
    if (todo.value) {
      const data = await getShiftTodoItems(todo.value, item.shiftId, requestedPage)
      if (current !== changeNo) return
      if (data.kind === 'APPLICATION' || data.kind === 'WAITLIST') candidates.value = data.items
      if (data.kind === 'LEAVE_REVIEW') leaves.value = data.items
      if (data.kind === 'SHIFT_CHANGE') changes.value = data.items
      detailTotal.value = data.total
      return
    }
    const [a, r, l, c] = await Promise.all([
      listApplications(item.shiftId),
      getRoster(item.shiftId),
      listLeaves({shiftId:item.shiftId}),
      listShiftChanges({shiftId:item.shiftId}),
    ])
    if (current === changeNo) {
      candidates.value = a.data.items
      roster.value = r.data.roster.items
      leaves.value = l.data.items
      changes.value = c.data.items
      shift.value = r.data.shift
      shifts.value = shifts.value.map(row => row.shiftId === item.shiftId ? r.data.shift : row)
    }
  } catch (failure) { if (current === changeNo) error.value = report(failure) }
  finally { if (current === changeNo) shiftLoading.value = false }
}

async function work(action: () => Promise<string>) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    feedback.value = await action()
    if (todo.value) {
      const id = shift.value?.shiftId
      await load()
      shift.value = shifts.value.find(row => row.shiftId === id)
    }
    if (shift.value) await openShift(shift.value)
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close') error.value = report(failure)
  } finally { saving.value = false }
}

function decide(item: Application, decision: 'HIRE' | 'REJECT') {
  void work(async () => {
    await ElMessageBox.confirm('确认此报名的处理结果？', decision === 'HIRE' ? '确认录用' : '确认拒绝')
    const { data } = await decideApplication(item.applicationId, decision)
    const warnings = data.warnings.map(w => w.month + ' 预计 ' + w.projectedMinutes + ' 分钟，超过上限 ' + w.limitMinutes + ' 分钟')
    return decision === 'HIRE' ? ['已录用', ...warnings].join('。') : '已拒绝报名'
  })
}

function invite(item: Application) {
  void work(async () => {
    const { data } = await sendInvitations(item.shiftId, [item.applicationId])
    const result = data[0]
    return result?.code === 'OK' ? '补位邀请已发送' : result?.message ?? '补位邀请未发送'
  })
}

function reviewLeave(item: LeaveRequest, decision: 'APPROVE' | 'REJECT') {
  void work(async () => {
    await ElMessageBox.confirm('确认处理该请假申请？', decision === 'APPROVE' ? '批准请假并释放名额' : '拒绝请假')
    await decideLeave(item.requestId, decision)
    return '请假申请已处理'
  })
}

function cancel() {
  if (!shift.value) return
  const id = shift.value.shiftId
  void work(async () => {
    const { value } = await ElMessageBox.prompt('取消会释放排班并通知已录用学生。', '整班取消', {
      inputPlaceholder: '填写取消原因', inputValidator: (value: string) => !!value.trim() || '请填写原因',
    })
    const { data } = await cancelShift(id, value.trim())
    shifts.value = shifts.value.map(item => item.shiftId === id ? data : item)
    return '班次已取消'
  })
}

async function prepareMove(item: Assignment) {
  moveAssignment.value = item
  targetShift.value = ''
  try {
    allShifts.value = (await getEmployerShifts({status:'OPEN',pageSize:100})).data.items
    moveOpen.value = true
  } catch (failure) { error.value = report(failure) }
}

function move() {
  if (!moveAssignment.value || !targetShift.value) return
  const source = moveAssignment.value.assignmentId
  void work(async () => {
    await proposeShiftChange(source, targetShift.value)
    moveOpen.value = false
    return '已发送调班请求'
  })
}

onMounted(async () => {
  await load()
  if (todo.value) return
  if (route.query.create === '1' && !error.value) edit()
  try {
    const shiftId = route.query.shiftId
    const postId = route.query.postId
    if (typeof shiftId === 'string') {
      const { shift } = (await getRoster(shiftId)).data
      await view((await getEmployerPost(shift.postId)).data)
      await openShift(shift)
    } else if (typeof postId === 'string') {
      await view((await getEmployerPost(postId)).data)
    }
  } catch (failure) { error.value = report(failure) }
})
</script>

<template>
  <section>
    <div class="page-heading">
      <h1>{{ todo ? todoLabels[todo] : '岗位管理' }}</h1>
      <ElButton v-if="!todo" type="primary" size="large" :disabled="loading" @click="edit()">
        <NavigationIcon name="add" />新增岗位
      </ElButton>
      <RouterLink v-else to="/todos">返回待办清单</RouterLink>
    </div>
    <div v-if="feedback" class="success-notice" role="status">{{ feedback }}</div>
    <div v-if="error" class="error-row"><ElAlert :title="error" type="error" show-icon :closable="false" /><ElButton @click="load">重试</ElButton></div>
    <div v-if="!todo" class="content-panel">
      <ElForm class="filters" @submit.prevent="filter">
        <ElFormItem label="关键词" for="post-keyword"><ElInput id="post-keyword" v-model="keyword" placeholder="岗位名称或编号" clearable /></ElFormItem>
        <ElFormItem label="状态" for="post-status">
          <ElSelect id="post-status" v-model="status" clearable placeholder="全部状态" @change="filter">
            <ElOption v-for="(label, value) in statusNames" :key="value" :value="value" :label="label" />
          </ElSelect>
        </ElFormItem>
        <ElButton type="primary" native-type="submit">查询</ElButton>
      </ElForm>
      <ElTable v-loading="loading" :data="posts" row-key="postId" empty-text="暂无岗位">
        <ElTableColumn prop="postNo" label="岗位编号" min-width="128" />
        <ElTableColumn label="岗位名称" min-width="180"><template #default="{ row }">{{ row.draft.title }}</template></ElTableColumn>
        <ElTableColumn prop="status" label="状态" width="100">
          <template #default="{ row }"><ElTag>{{ statusNames[row.status as Post['status']] }}</ElTag></template>
        </ElTableColumn>
        <ElTableColumn label="操作" min-width="278">
          <template #default="{ row }">
            <ElButton link type="primary" @click="view(row)">查看班次</ElButton>
            <ElButton v-if="row.status !== 'PENDING_REVIEW'" link type="primary" @click="edit(row)">编辑</ElButton>
            <ElButton v-if="!row.approvedTerms || !row.currentReviewId" link type="primary" :disabled="saving || row.status === 'PENDING_REVIEW'" @click="postAction(row,'submit')">提交审核</ElButton>
            <ElButton v-if="row.status === 'PUBLISHED'" link type="danger" :disabled="saving" @click="postAction(row,'unpublish')">下架</ElButton>
            <ElButton v-if="row.status === 'UNPUBLISHED'" link type="primary" :disabled="saving" @click="postAction(row,'publish')">重新上架</ElButton>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElPagination class="pagination" :current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next"
        @current-change="(value: number) => { page = value; selected = undefined; load() }" />
    </div>

    <div v-if="todo || selected" ref="shiftPanel" class="content-panel section-panel" style="scroll-margin-top: 80px">
      <template v-if="selected && !todo">
      <h2>{{ selected.draft.title }} · 班次</h2>
      <div class="section-actions">
        <ElButton type="primary" :disabled="saving || selected.status === 'PENDING_REVIEW'" @click="newSchedule">配置班次</ElButton>
        <ElButton v-if="!selected.approvedTerms || !selected.currentReviewId"
          :disabled="saving || selected.status === 'PENDING_REVIEW' || listBusy || (!selected.approvedTerms && !shiftTotal)"
          @click="postAction(selected, 'submit')">提交审核</ElButton>
        <span v-if="selected.status === 'PENDING_REVIEW'">正在审核，审核结束后可继续排班。</span>
        <span v-else-if="!selected.approvedTerms && !listBusy && !shiftTotal">首次提交审核前，请先配置班次。</span>
      </div>
      </template>
      <h2 v-else>待办班次</h2>
      <ElTable v-loading="loading || listBusy" :data="shifts" empty-text="暂无班次">
        <ElTableColumn v-if="todo" label="班次编号" prop="shiftId" width="110" />
        <ElTableColumn label="开始" min-width="153"><template #default="{ row }">{{ timeLabel(row.startAt) }}</template></ElTableColumn>
        <ElTableColumn label="结束" min-width="153"><template #default="{ row }">{{ timeLabel(row.endAt) }}</template></ElTableColumn>
        <ElTableColumn label="报名截止" min-width="153"><template #default="{ row }">{{ timeLabel(row.applicationDeadlineAt) }}</template></ElTableColumn>
        <ElTableColumn label="空缺" prop="remainingSeats" width="84" />
        <ElTableColumn label="状态" width="85"><template #default="{ row }">{{ row.status === 'CANCELLED' ? '已取消' : row.status === 'ENDED' ? '已结束' : '开放' }}</template></ElTableColumn>
        <ElTableColumn label="操作" min-width="140"><template #default="{ row }"><ElButton link type="primary" @click="openShift(row)">{{ todo ? '查看待办' : '查看报名与排班' }}</ElButton></template></ElTableColumn>
      </ElTable>
      <ElPagination v-if="todo" class="pagination" :current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next"
        @current-change="(value: number) => { page = value; shift = undefined; load() }" />
      <ElPagination v-else-if="shiftTotal > 20" class="pagination" :current-page="shiftPage" :page-size="20" :total="shiftTotal"
        layout="total, prev, pager, next" @current-change="(value: number) => selected && view(selected, value)" />
      <template v-if="shift">
        <h2 ref="detailHeading" style="scroll-margin-top: 80px">班次 {{ shift.shiftId }} · {{ timeLabel(shift.startAt) }}</h2>
        <template v-if="!todo || todo === 'APPLICATION' || todo === 'WAITLIST'">
        <div class="section-actions"><h3>报名与候补</h3><ElButton v-if="!todo && shift.status === 'OPEN'" type="danger" plain :disabled="saving" @click="cancel">整班取消</ElButton></div>
        <ElTable v-loading="shiftLoading" :data="candidates" empty-text="暂无报名">
          <ElTableColumn label="学生" min-width="140"><template #default="{ row }">{{ row.student?.displayName }}</template></ElTableColumn>
          <ElTableColumn label="状态" width="100"><template #default="{ row }">{{ applicationNames[row.status as Application['status']] }}</template></ElTableColumn>
          <ElTableColumn label="冲突" width="95"><template #default="{ row }">{{ row.hasTimeConflict ? '时间冲突' : '无' }}</template></ElTableColumn>
          <ElTableColumn label="操作" min-width="160">
            <template #default="{ row }">
              <ElButton v-if="row.status === 'PENDING'" link type="primary" :disabled="saving || row.hasTimeConflict" @click="decide(row,'HIRE')">录用</ElButton>
              <ElButton v-if="row.status === 'PENDING'" link type="danger" :disabled="saving" @click="decide(row,'REJECT')">拒绝</ElButton>
              <ElButton v-if="row.status === 'WAITLISTED'" link type="primary" :disabled="saving || shift.remainingSeats < 1" @click="invite(row)">发补位邀请</ElButton>
            </template>
          </ElTableColumn>
        </ElTable>
        </template>
        <template v-if="!todo">
        <h3>已录用名单</h3>
        <ElTable :data="roster" empty-text="暂无录用">
          <ElTableColumn prop="displayName" label="学生" min-width="140" />
          <ElTableColumn prop="hourlyRate" label="录用时薪" min-width="100" />
          <ElTableColumn label="操作" min-width="110"><template #default="{row}">
            <ElButton v-if="row.status === 'ACTIVE' && shift.status === 'OPEN'" link type="primary" @click="prepareMove(row)">发起调班</ElButton>
          </template></ElTableColumn>
        </ElTable>
        </template>
        <template v-if="!todo || todo === 'LEAVE_REVIEW'">
        <h3>请假申请</h3>
        <ElTable :data="leaves" empty-text="暂无请假申请">
          <ElTableColumn prop="reason" label="请假原因" min-width="180" />
          <ElTableColumn label="操作" min-width="130"><template #default="{row}">
            <ElButton v-if="row.status === 'PENDING'" link type="primary" :disabled="saving" @click="reviewLeave(row,'APPROVE')">批准</ElButton>
            <ElButton v-if="row.status === 'PENDING'" link type="danger" :disabled="saving" @click="reviewLeave(row,'REJECT')">拒绝</ElButton>
          </template></ElTableColumn>
        </ElTable>
        </template>
        <template v-if="!todo || todo === 'SHIFT_CHANGE'">
        <h3>调班请求</h3>
        <ElTable :data="changes" empty-text="暂无调班请求">
          <ElTableColumn label="原班" min-width="150"><template #default="{row}">{{ timeLabel(row.fromShift.startAt) }}</template></ElTableColumn>
          <ElTableColumn label="目标班" min-width="150"><template #default="{row}">{{ timeLabel(row.toShift.startAt) }}</template></ElTableColumn>
          <ElTableColumn label="答复" min-width="102"><template #default="{row}">{{ shiftChangeLabels[row.status as ShiftChange['status']] }}</template></ElTableColumn>
          <ElTableColumn label="答复时间" min-width="150"><template #default="{row}">{{ row.respondedAt ? timeLabel(row.respondedAt) : '—' }}</template></ElTableColumn>
        </ElTable>
        </template>
        <ElPagination v-if="todo && detailTotal > 20" class="pagination" :current-page="detailPage" :page-size="20"
          :total="detailTotal" layout="total, prev, pager, next" @current-change="(value: number) => shift && openShift(shift, value)" />
      </template>
    </div>

    <ElDialog v-model="editOpen" :title="editId ? '编辑岗位' : '新增岗位'" width="min(720px, 94vw)" top="5vh" :close-on-click-modal="false">
      <ElForm class="post-fields" label-position="top" @submit.prevent="save">
        <p v-if="!editId" class="draft-guide">保存后可配置班次，提交审核并通过后开放报名。</p>
        <ElFormItem label="岗位名称" for="edit-post-title" :error="issues.title"><ElInput id="edit-post-title" v-model="form.title" maxlength="160" /></ElFormItem>
        <div class="post-pair">
        <ElFormItem label="岗位类别" for="edit-post-category" :error="issues.categoryId"><ElSelect id="edit-post-category" v-model="form.categoryId" class="full-width">
          <ElOption v-for="item in categories" :key="item.itemId" :label="item.name" :value="item.itemId" />
        </ElSelect></ElFormItem>
        <ElFormItem label="工作地点" for="edit-post-location" :error="issues.locationId"><ElSelect id="edit-post-location" v-model="form.locationId" class="full-width">
          <ElOption v-for="item in locations" :key="item.locationId" :label="item.name" :value="item.locationId" />
        </ElSelect></ElFormItem>
        </div>
        <ElFormItem label="工作内容" for="edit-post-description" :error="issues.description"><ElInput id="edit-post-description" v-model="form.description" type="textarea" :rows="3" maxlength="16000" placeholder="说明主要任务和工作要求" /></ElFormItem>
        <ElFormItem label="报名资格（选填）" for="edit-post-eligibility"><ElInput id="edit-post-eligibility" v-model="form.eligibility" type="textarea" maxlength="16000" /></ElFormItem>
        <h3 class="pay-title">薪酬与补贴</h3>
        <div class="post-pair">
        <ElFormItem label="时薪（元）" for="edit-post-rate" :error="issues.hourlyRate"><ElInput id="edit-post-rate" v-model="form.hourlyRate" placeholder="20.00" /></ElFormItem>
        <ElFormItem label="每班补贴（元，可留空）" for="edit-post-subsidy" :error="issues.amount"><ElInput id="edit-post-subsidy" v-model="form.amount" /></ElFormItem>
        <ElFormItem v-if="form.amount" label="补贴条件" for="edit-post-condition"><ElSelect id="edit-post-condition" v-model="form.condition">
          <ElOption value="FULL_SHIFT" label="完成整班" /><ElOption value="HAS_APPROVED_MINUTES" label="有核定工时" />
          <ElOption value="MIN_APPROVED_MINUTES" label="达到指定分钟数" />
        </ElSelect></ElFormItem>
        <ElFormItem v-if="form.amount && form.condition === 'MIN_APPROVED_MINUTES'" label="指定分钟数" for="edit-post-threshold" :error="issues.thresholdMinutes">
          <ElInputNumber id="edit-post-threshold" v-model="form.thresholdMinutes" :min="1" :precision="0" />
        </ElFormItem>
        </div>
        <ElAlert v-if="errors" :title="errors" type="error" :closable="false" class="form-error" />
        <div class="post-footer">
          <ElButton :disabled="saving" @click="editOpen = false">取消</ElButton>
          <ElButton type="primary" native-type="submit" :loading="saving">{{ editId ? '保存岗位' : '保存草稿' }}</ElButton>
        </div>
      </ElForm>
    </ElDialog>

    <ElDialog v-model="scheduleOpen" title="批量配置班次" width="min(680px, 92vw)">
      <ElForm label-position="top" @submit.prevent="saveSchedule">
        <ElFormItem label="按周重复次数（含首周）" for="schedule-repeat">
          <ElInputNumber id="schedule-repeat" v-model="repeatWeeks" :min="1" :max="52" :precision="0" />
          <p class="form-hint">提交后展开为 {{ times.length * (repeatWeeks || 0) }} 个具体班次。</p>
        </ElFormItem>
        <fieldset v-for="(item,index) in times" :key="index" class="shift-fields">
          <legend>班次 {{ index + 1 }}（北京时间）</legend>
          <label>开始 <input v-model="item.startAt" class="date-field" type="datetime-local" required></label>
          <label>结束 <input v-model="item.endAt" class="date-field" type="datetime-local" required></label>
          <label>报名截止 <input v-model="item.applicationDeadlineAt" class="date-field" type="datetime-local" required></label>
          <label>名额 <input v-model.number="item.capacity" class="date-field" type="number" min="1" required></label>
          <ElButton v-if="times.length > 1" link type="danger" @click="times.splice(index,1)">移除</ElButton>
        </fieldset>
        <ElAlert v-if="errors" :title="errors" type="error" :closable="false" class="form-error" />
        <div class="section-actions">
          <ElButton @click="times.push({startAt:'',endAt:'',applicationDeadlineAt:'',capacity:1})">增加班次</ElButton>
          <ElButton native-type="submit" type="primary" :loading="saving">保存班次</ElButton>
        </div>
      </ElForm>
    </ElDialog>

    <ElDialog v-model="moveOpen" title="选择目标班次" width="min(520px, 90vw)">
      <ElSelect v-model="targetShift" aria-label="目标班次" class="full-width">
        <ElOption v-for="item in allShifts.filter(item => item.shiftId !== moveAssignment?.shiftId)" :key="item.shiftId"
          :value="item.shiftId" :label="timeLabel(item.startAt) + ' 至 ' + timeLabel(item.endAt) + ' · 空缺 ' + item.remainingSeats" />
      </ElSelect>
      <div class="section-actions"><ElButton type="primary" :loading="saving" :disabled="!targetShift" @click="move">发送调班请求</ElButton></div>
    </ElDialog>
  </section>
</template>

<style scoped>
.post-pair { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:0 20px }
.post-fields :deep(.el-form-item) { min-width:0; margin-bottom:22px }
.post-fields :deep(.el-form-item__error) { font-size:13px }
.draft-guide { margin:0 0 16px; padding:10px 14px; background:var(--mint); color:#235747; border-radius:10px }
.pay-title { font-size:16px; padding-top:16px; margin:0 0 14px; border-top:1px solid var(--border) }
.post-footer { display:flex; justify-content:flex-end; margin-top:8px }
@media(max-width:620px){ .post-pair { grid-template-columns:1fr } }
</style>
