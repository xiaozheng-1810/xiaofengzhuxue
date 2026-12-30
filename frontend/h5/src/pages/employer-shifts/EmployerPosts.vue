<script setup lang="ts">
import { ApiError, errorMessage, type DictionaryItem } from '@xiaofeng/api'
import { addShifts, chinaTime, createPost, getCategories, getEmployerPost, getEmployerPosts, getEmployerShifts,
  getLocations, preparePostDraft, shiftPeriod, submitPost, timeLabel, updatePost, type Location, type Post, type Shift, type Subsidy } from '@xiaofeng/api/recruitment'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

// #ifdef H5
import WebSelect from '../../components/WebSelect.vue'
// #endif
const props = defineProps<{ create: boolean }>()
const labels = { DRAFT: '草稿', RETURNED: '已退回', PENDING_REVIEW: '待中心审核', PUBLISHED: '已发布', UNPUBLISHED: '已下架' }
const conditions: Subsidy['condition'][] = ['FULL_SHIFT', 'HAS_APPROVED_MINUTES', 'MIN_APPROVED_MINUTES']
const benefits = { FULL_SHIFT: '完成整班', HAS_APPROVED_MINUTES: '有核定工时', MIN_APPROVED_MINUTES: '达到指定分钟数' }
const posts = ref<Post[]>([])
const categories = ref<DictionaryItem[]>([])
const locations = ref<Location[]>([])
const post = ref<Post>()
const shifts = ref<Shift[]>([])
const page = ref(1)
const total = ref(0)
const shiftPage = ref(1)
const shiftTotal = ref(0)
const editing = ref(props.create)
const scheduling = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const blank = () => ({ title: '', description: '', eligibility: '', locationId: '', categoryId: '', hourlyRate: '',
  amount: '', condition: 'FULL_SHIFT' as Subsidy['condition'], minutes: '' })
const form = reactive(blank())
const attempted = ref(false)
const checked = computed(() => preparePostDraft({ ...form, thresholdMinutes: form.minutes }))
const issues = computed(() => attempted.value ? checked.value.issues : {})
const invalidFields = computed(() => Object.values(issues.value))
const blankShift = () => ({ startAt: '', endAt: '', applicationDeadlineAt: '', capacity: '1' })
const shift = reactive(blankShift())

async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = message.value = ''
  try { await action() }
  catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({ url: '/pages/login/index' })
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({ url: '/pages/qualification/index' })
    error.value = failure instanceof ApiError && failure.fields.length
      ? failure.fields.map(issue => issue.message).join('，') : errorMessage(failure)
  } finally { busy.value = false }
}

function backToPosts() {
  if (props.create) uni.redirectTo({ url: '/pages/employer-shifts/index?view=posts' })
  else void run(() => list(page.value))
}

async function list(target = 1) {
  post.value = undefined
  editing.value = scheduling.value = false
  posts.value = []
  const { data } = await getEmployerPosts({ page: target })
  posts.value = data.items
  total.value = data.total
  page.value = data.page
}

async function loadShifts(id: string, target = 1) {
  const { data } = await getEmployerShifts({ postId: id, status: 'OPEN', page: target })
  shifts.value = data.items
  shiftPage.value = data.page
  shiftTotal.value = data.total
}

async function detail(value: Post) {
  post.value = value
  editing.value = scheduling.value = false
  shifts.value = []
  shiftTotal.value = 0
  await loadShifts(value.postId)
}

function browseShifts(target: number) {
  const id = post.value?.postId
  if (id) void run(() => loadShifts(id, target))
}

function edit() {
  attempted.value = false
  const draft = post.value?.draft
  Object.assign(form, blank(), draft, { eligibility: draft?.eligibility ?? '', amount: draft?.subsidy?.amount ?? '',
    condition: draft?.subsidy?.condition ?? 'FULL_SHIFT', minutes: String(draft?.subsidy?.thresholdMinutes ?? '') })
  editing.value = true
  scheduling.value = false
  error.value = message.value = ''
}

function save() {
  attempted.value = true
  error.value = ''
  const input = checked.value.draft
  if (!input) {
    // #ifdef H5
    nextTick(() => {
      const first = document.querySelector<HTMLElement>('.posts .field-issue')
      first?.parentElement?.querySelector<HTMLElement>('input,select,textarea')?.focus()
      first?.scrollIntoView({ block: 'center' })
    })
    // #endif
    return
  }
  void run(async () => {
    const { data } = post.value ? await updatePost(post.value.postId, input) : await createPost(input)
    message.value = '岗位草稿已保存'
    await detail(data)
    if (!shiftTotal.value) schedule()
  })
}

function schedule() {
  Object.assign(shift, blankShift())
  scheduling.value = true
}

function addShift() {
  if (!post.value) return
  const id = post.value.postId
  if (!shift.startAt || !shift.endAt || !shift.applicationDeadlineAt || shift.endAt <= shift.startAt
    || shift.applicationDeadlineAt > shift.startAt || Date.parse(chinaTime(shift.applicationDeadlineAt)) <= Date.now()) {
    error.value = '报名截止须晚于现在且不晚于开班，结束时间须晚于开始时间'
    return
  }
  if (!/^[1-9]\d*$/.test(shift.capacity)) { error.value = '招聘人数须为正整数'; return }
  void run(async () => {
    await addShifts(id, [{ startAt: chinaTime(shift.startAt), endAt: chinaTime(shift.endAt),
      applicationDeadlineAt: chinaTime(shift.applicationDeadlineAt), capacity: Number(shift.capacity) }])
    scheduling.value = false
    message.value = '班次已保存'
    await loadShifts(id)
  })
}

function submit(value: Post) {
  uni.showModal({ title: '提交岗位审批', content: '将「' + value.draft.title + '」及已保存的班次送交资助管理中心。审核期间无法编辑。',
    success: result => {
      if (!result.confirm) return
      void run(async () => {
        await submitPost(value.postId)
        message.value = '已送交资助管理中心审核'
        post.value = undefined
        await detail((await getEmployerPost(value.postId)).data)
      })
    } })
}

function start() {
  void run(async () => {
    const [options, first] = await Promise.all([getCategories(), getLocations({ pageSize: 100 })])
    categories.value = options.data
    const rows = first.data.items
    for (let i = 2; (i - 1) * first.data.pageSize < first.data.total; i++) {
      rows.push(...(await getLocations({ page: i, pageSize: 100 })).data.items)
    }
    locations.value = rows
    if (!props.create) await list()
  })
}
onMounted(start)
</script>

<template>
  <view class="posts">
  <NativeActionButton v-if="post && !editing" class="mobile-link mobile-stack" :disabled="busy" @click="backToPosts">返回岗位列表</NativeActionButton>
  <p v-if="message" role="status" class="mobile-status">{{ message }}</p>
  <p v-if="busy" role="status">正在处理岗位资料</p>
  <p v-if="error && !editing && !scheduling" class="mobile-error" role="alert">{{ error }}</p>
  <NativeForm v-if="editing" class="mobile-card mobile-stack post-editor" @submit.prevent="save">
    <view class="record-head">
      <h2 class="mobile-card-title">{{ post ? '编辑岗位' : '新建岗位' }}</h2>
      <NativeActionButton class="mobile-link editor-back" :disabled="busy" @click="backToPosts">返回岗位列表</NativeActionButton>
    </view>
    <view v-if="!post" class="editor-guide">先保存草稿，再添加班次并提交审批。</view>
    <view class="mobile-field"><text>岗位名称</text><NativeTextInput v-model="form.title" placeholder="例如，图书馆整理助理" class="mobile-input" aria-label="岗位名称" maxlength="160" />
      <view v-if="issues.title" class="field-issue">{{ issues.title }}</view></view>
    <view class="mobile-field"><text>岗位类别</text>
      <!-- #ifdef H5 -->
      <WebSelect v-model="form.categoryId" aria-label="岗位类别" placeholder="请选择类别" :options="categories.map(item=>({value:item.itemId,label:item.name}))" />
      <!-- #endif -->
      <!-- #ifdef MP-WEIXIN -->
      <picker :range="categories" range-key="name" @change="form.categoryId = categories[Number($event.detail.value)]?.itemId || ''">
        <view class="mobile-input">{{ categories.find(item => item.itemId === form.categoryId)?.name || '请选择类别' }}</view>
      </picker>
      <!-- #endif -->
      <view v-if="issues.categoryId" class="field-issue">{{ issues.categoryId }}</view>
    </view>
    <view class="mobile-field"><text>工作地点</text>
      <!-- #ifdef H5 -->
      <WebSelect v-model="form.locationId" aria-label="工作地点" placeholder="请选择地点" :options="locations.map(item=>({value:item.locationId,label:item.name+' · '+item.address}))" />
      <!-- #endif -->
      <!-- #ifdef MP-WEIXIN -->
      <picker :range="locations" range-key="name" @change="form.locationId = locations[Number($event.detail.value)]?.locationId || ''">
        <view class="mobile-input">{{ locations.find(item => item.locationId === form.locationId)?.name || '请选择地点' }}</view>
      </picker>
      <!-- #endif -->
      <view v-if="issues.locationId" class="field-issue">{{ issues.locationId }}</view>
    </view>
    <view class="mobile-field"><text>工作内容</text><textarea v-model="form.description" placeholder="说明主要任务和工作要求" class="mobile-input post-description" aria-label="工作内容" :maxlength="16000" />
      <view v-if="issues.description" class="field-issue">{{ issues.description }}</view></view>
    <view class="mobile-field"><text>报名资格（选填）</text><NativeTextInput v-model="form.eligibility" class="mobile-input" aria-label="报名资格" maxlength="16000" /></view>
    <h3 class="mobile-card-subtitle pay-heading">薪酬与补贴</h3>
    <view class="mobile-field"><text>时薪（元）</text><NativeTextInput v-model="form.hourlyRate" placeholder="例如 20.00" class="mobile-input" aria-label="时薪" inputmode="decimal" />
      <view v-if="issues.hourlyRate" class="field-issue">{{ issues.hourlyRate }}</view></view>
    <view class="mobile-field"><text>每班补贴（元，选填）</text><NativeTextInput v-model="form.amount" placeholder="无补贴请留空" class="mobile-input" aria-label="每班补贴" inputmode="decimal" />
      <view v-if="issues.amount" class="field-issue">{{ issues.amount }}</view></view>
    <view v-if="form.amount" class="mobile-field"><text>补贴条件</text>
      <!-- #ifdef H5 -->
      <WebSelect v-model="form.condition" aria-label="补贴条件" :options="conditions.map(item=>({value:item,label:benefits[item]}))" />
      <!-- #endif -->
      <!-- #ifdef MP-WEIXIN -->
      <picker :range="conditions.map(value => benefits[value])" @change="form.condition = conditions[Number($event.detail.value)] || 'FULL_SHIFT'">
        <view class="mobile-input">{{ benefits[form.condition] }}</view>
      </picker>
      <!-- #endif -->
      <template v-if="form.condition === 'MIN_APPROVED_MINUTES'">
        <text>最低核定分钟数</text><NativeTextInput v-model="form.minutes" class="mobile-input" aria-label="最低核定分钟数" inputmode="numeric" />
        <view v-if="issues.thresholdMinutes" class="field-issue">{{ issues.thresholdMinutes }}</view>
      </template>
    </view>
    <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
    <view v-if="invalidFields.length" role="alert" class="mobile-error">{{ invalidFields[0] }}{{ invalidFields.length > 1 ? '，共 ' + invalidFields.length + ' 项待完善' : '' }}</view>
    <NativeActionButton v-if="!busy && (!categories.length || !locations.length)" class="mobile-choice" @click="start">重新获取类别和地点</NativeActionButton>
    <NativeActionButton type="submit" class="mobile-primary" :disabled="busy">保存草稿</NativeActionButton>
  </NativeForm>
  <template v-else-if="post">
    <view class="mobile-card mobile-stack">
      <h2 class="mobile-card-title">{{ post.draft.title }}</h2>
      <p class="mobile-status">{{ labels[post.status] }}</p>
      <p>{{ locations.find(row => row.locationId === post?.draft.locationId)?.name }} · {{ post.draft.hourlyRate }} 元/小时</p>
      <p>{{ post.draft.description }}</p>
      <p v-if="post.draft.eligibility">报名资格 {{ post.draft.eligibility }}</p>
      <p v-if="post.draft.subsidy">每班补贴 {{ post.draft.subsidy.amount }} 元 · {{ benefits[post.draft.subsidy.condition] }}{{ post.draft.subsidy.thresholdMinutes ? ' · ' + post.draft.subsidy.thresholdMinutes + ' 分钟' : '' }}</p>
      <NativeActionButton v-if="post.status === 'DRAFT' || post.status === 'RETURNED'" class="mobile-choice" :disabled="busy" @click="edit">编辑岗位</NativeActionButton>
    </view>
    <view class="mobile-card mobile-stack">
      <h2 class="mobile-card-title">开放班次 · {{ shiftTotal }}</h2>
      <view v-for="row in shifts" :key="row.shiftId" class="mobile-subsection">
        <p>{{ shiftPeriod(row.startAt, row.endAt) }}</p>
        <p class="mobile-hint">招 {{ row.capacity }} 人 · 报名截止 {{ timeLabel(row.applicationDeadlineAt) }}</p>
        <navigator :url="'/pages/employer-shifts/index?shiftId=' + row.shiftId" class="mobile-link">管理班次</navigator>
      </view>
      <view v-if="shiftTotal > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="busy || shiftPage <= 1" @click="browseShifts(shiftPage - 1)">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="busy || shiftPage * 20 >= shiftTotal" @click="browseShifts(shiftPage + 1)">下一页</NativeActionButton>
      </view>
      <template v-if="post.status === 'DRAFT' || post.status === 'RETURNED'">
        <p v-if="!shiftTotal" class="mobile-hint">首次送审前，请添加至少一个班次。</p>
        <NativeForm v-if="scheduling" class="mobile-subsection" @submit.prevent="addShift">
          <h3 class="mobile-card-subtitle">添加班次（北京时间）</h3>
          <view class="mobile-field"><text>开始时间</text><NativeTextInput v-model="shift.startAt" type="datetime-local" class="mobile-input" aria-label="开始时间" /></view>
          <view class="mobile-field"><text>结束时间</text><NativeTextInput v-model="shift.endAt" type="datetime-local" class="mobile-input" aria-label="结束时间" /></view>
          <view class="mobile-field"><text>报名截止时间</text><NativeTextInput v-model="shift.applicationDeadlineAt" type="datetime-local" class="mobile-input" aria-label="报名截止时间" /></view>
          <view class="mobile-field"><text>招聘人数</text><NativeTextInput v-model="shift.capacity" class="mobile-input" aria-label="招聘人数" inputmode="numeric" /></view>
          <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
          <NativeActionButton class="mobile-primary" type="submit" :disabled="busy">保存班次</NativeActionButton>
          <NativeActionButton class="mobile-link" :disabled="busy" @click="scheduling = false">取消添加</NativeActionButton>
        </NativeForm>
        <template v-else>
          <NativeActionButton class="mobile-choice mobile-stack" :disabled="busy" @click="schedule">添加班次</NativeActionButton>
          <NativeActionButton class="mobile-primary" :disabled="busy || !shiftTotal" @click="submit(post)">提交审批</NativeActionButton>
        </template>
      </template>
    </view>
  </template>
  <template v-else>
    <NativeActionButton class="mobile-primary mobile-stack" :disabled="busy" @click="edit">新建岗位</NativeActionButton>
    <NativeActionButton v-if="error" class="mobile-link" :disabled="busy" @click="start">重新加载</NativeActionButton>
    <p v-if="!busy && !error && !posts.length" role="status">本单位还没有岗位</p>
    <view v-for="row in posts" :key="row.postId" class="mobile-card mobile-stack">
      <view class="record-head">
        <h2 class="mobile-card-title">{{ row.draft.title }}</h2>
        <text class="mobile-status">{{ labels[row.status] }}</text>
      </view>
      <view class="mobile-value">{{ row.draft.hourlyRate }} 元/小时</view>
      <NativeActionButton class="mobile-choice" :disabled="busy" @click="run(() => detail(row))">查看岗位与班次</NativeActionButton>
    </view>
    <view v-if="total > 20" class="mobile-actions">
      <NativeActionButton class="mobile-choice" :disabled="busy || page <= 1" @click="run(() => list(page - 1))">上一页</NativeActionButton>
      <NativeActionButton class="mobile-choice" :disabled="busy || page * 20 >= total" @click="run(() => list(page + 1))">下一页</NativeActionButton>
    </view>
  </template>
  </view>
</template>
<style scoped>
.mobile-value { margin:6px 0 12px; font-size:19px }
.record-head .editor-back { margin:0; padding:0; font-size:14px }
.field-issue { color:#a72525; font-size:13px; margin-top:5px }
.editor-guide { color:#315b50; background:#edf6ef; border-radius:10px; padding:10px 12px; margin:10px 0 18px; font-size:14px }
.post-editor .pay-heading { border-top:1px solid #e1eae4; padding-top:16px; margin:20px 0 14px }
.post-description { min-height: 100px; padding-block: 10px; }
</style>
