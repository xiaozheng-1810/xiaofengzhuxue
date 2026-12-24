<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { type Page, type SessionUser } from './index'
import { chat, feedback, policies, type Action, type Chunk, type Policy, type Rating } from './help'
import { getConfirmedWorkSummary, getWork } from './attendance'
import { getPublicPosts } from './recruitment'
import { businessMonth } from './settlement'
import { NativeActionButton as Btn, NativeForm, NativeTextInput as Field } from './nativeControls'
import bee from '../brand/bee-assistant.webp'

const props = defineProps<{ actor: SessionUser; report: (failure: unknown) => string }>()
const emit = defineEmits<{ (e: 'visit', type: Action['type'], id?: string): void }>()
const student = props.actor.roles.includes('STUDENT')
const employerCan = (resource: string) => props.actor.roles.includes('EMPLOYER') && props.actor.permissions.includes('employer.' + resource)
const month = ref(businessMonth())
const summary = ref('')
const checking = ref(false)
const docs = ref<Page<Policy>>()
const keyword = ref('')
const loading = ref(false)
const docError = ref('')
let search = ''

async function loadDocs(page = 1) {
  if (loading.value) return
  if (page === 1) search = keyword.value.trim()
  loading.value = true
  docError.value = ''
  try { docs.value = (await policies(page, search)).data }
  catch (error) { docError.value = props.report(error) }
  finally { loading.value = false }
}

async function hours(value?: string) {
  const { data } = await getConfirmedWorkSummary(value)
  return data.month + ' 已确认 ' + data.confirmedMinutes + ' 分钟'
}
async function checkHours() {
  if (checking.value) return
  checking.value = true
  try { summary.value = await hours(month.value) }
  catch (error) { summary.value = props.report(error) }
  finally { checking.value = false }
}

interface Turn {
  question: string
  text: string
  sources: Chunk[]
  id?: string
  done?: boolean
  error?: string
  retry?: boolean
  action?: Action
  result?: string
  links: { label: string; type: Action['type']; id?: string }[]
  comment: string
  saving?: boolean
  rating?: Rating
  feedbackError?: string
}

async function resolveAction(turn: Turn, action: Action) {
  const { type, filters = {} } = action
  const { month, keyword, postNo, categoryId, locationId, from, to } = filters
  try {
    if (type === 'MY_HOURS' && student) {
      turn.result = await hours(month)
      turn.links.push({ label: '查看本人工时', type, id: month })
    } else if (type === 'UNIT_HOURS' && employerCan('work-hours')) {
      const { data } = await getWork('employer', { month, status: 'PENDING_UNIT', page: 1, pageSize: 5 })
      turn.result = (month || '全部月份') + ' · 本单位待审核 ' + data.total + ' 条'
      for (const row of data.items) turn.result += '\n' + row.month + ' · 班次 ' + row.shiftId + ' · 已确认 ' + row.confirmedMinutes + ' 分钟'
      turn.links.push({ label: '查看待审核工时', type, id: month })
    } else if (type === 'POSTS') {
      const { data } = await getPublicPosts({ keyword, postNo, categoryId, locationId, from, to, page: 1 })
      turn.result = '符合条件的公开岗位共 ' + data.total + ' 个'
      for (const post of data.items.slice(0, 5)) {
        const label = post.postNo + ' · ' + post.title + ' · ' + post.unitName + ' · ' + post.location.name + ' · ' + post.hourlyRate + ' 元/小时'
        if (student) turn.links.push({ label, type, id: post.postId })
        else turn.result += '\n' + label
      }
    } else if (type === 'MAKEUP' && (student || employerCan('attendance'))) {
      turn.links.push({ label: student ? '前往考勤记录申请补卡' : '前往查看补卡申请', type })
    } else turn.result = '当前身份无法使用此查询'
  } catch (error) { turn.result = props.report(error) }
}

const turns = ref<Turn[]>([])
const question = ref('')
const asking = ref(false)
let conversation: string | undefined
let controller: { signal: AbortSignal; abort: () => void } | undefined

function makeController() {
  if (typeof AbortController !== 'undefined') return new AbortController()
  const signal = { aborted: false }
  return { signal: signal as AbortSignal, abort() { signal.aborted = true } }
}

async function ask(value: string) {
  if (!value.trim() || asking.value) return
  const turn = reactive<Turn>({ question: value.trim(), text: '', sources: [], links: [], comment: '' })
  turns.value.push(turn)
  question.value = ''
  asking.value = true
  controller = makeController()
  const signal = controller.signal
  try {
    await chat(turn.question, conversation, signal, frame => {
      switch (frame.event) {
        case 'meta': conversation = frame.data.conversationId; turn.id = frame.data.answerId; break
        case 'delta': turn.text += frame.data.text; break
        case 'sources': turn.sources = frame.data.items; break
        case 'fallback': turn.text = [frame.data.message, frame.data.consultationText].filter(Boolean).join('\n'); break
        case 'action': turn.action = frame.data; break
        case 'error': turn.error = frame.data.message; turn.retry = frame.data.retryable; break
        case 'done': turn.done = true; break
      }
    })
    if (turn.done && turn.action && !signal.aborted) await resolveAction(turn, turn.action)
  } catch (error) {
    turn.error = signal.aborted ? '已停止回答' : props.report(error)
    turn.retry = true
  } finally { asking.value = false }
}

async function rate(turn: Turn, rating: Rating) {
  if (!turn.id || turn.saving) return
  turn.saving = true
  turn.feedbackError = ''
  try {
    await feedback(turn.id, rating, turn.comment)
    turn.rating = rating
  } catch (error) { turn.feedbackError = props.report(error) }
  finally { turn.saving = false }
}

function reset() {
  conversation = undefined
  turns.value = []
}
function stop() { controller?.abort() }
defineExpose({ stop })
onBeforeUnmount(stop)
onMounted(() => loadDocs())
</script>

<template>
  <section class="help-center">
    <section class="box">
      <header><img :src="bee" width="62" height="62" alt=""><div><h2>小蜂制度问答</h2>
        <p>以资助管理中心解释为准。请勿输入个人敏感信息。</p></div></header>
      <div v-if="!turns.length" class="row">
        <Btn @click="ask('每月工时上限是多少？')">月工时上限</Btn>
        <Btn @click="ask('忘记打卡怎么办？')">补卡流程</Btn>
        <Btn v-if="student" @click="ask('有哪些在招岗位？')">在招岗位</Btn>
        <Btn v-if="employerCan('work-hours')" @click="ask('本单位待审核工时有几条？')">待审核工时</Btn>
      </div>
      <article v-for="(turn, i) in turns" :key="i">
        <strong>{{ turn.question }}</strong>
        <p aria-live="polite">{{ turn.text || turn.result || turn.done || turn.error ? turn.text : '正在查询…' }}</p>
        <p v-if="turn.result" class="result">{{ turn.result }}</p>
        <Btn v-for="link in turn.links" :key="link.label" @click="emit('visit', link.type, link.id)">{{ link.label }}</Btn>
        <details v-for="source in turn.sources" :key="source.chunkId">
          <summary>{{ source.title }} · {{ source.articleNo }} · {{ source.version }}</summary>
          <p>{{ source.excerpt }}</p>
          <a :href="source.originalPath" target="_blank" rel="noopener noreferrer">查看原文 · {{ source.effectiveDate }} 生效</a>
        </details>
        <p v-if="turn.error" role="alert">{{ turn.error }}</p>
        <Btn v-if="turn.retry" :disabled="asking" @click="ask(turn.question)">重试</Btn>
        <div v-if="turn.done && turn.id" class="row">
          <Field v-model="turn.comment" maxlength="200" aria-label="补充反馈" placeholder="补充反馈（选填）" />
          <Btn :disabled="turn.saving" :aria-pressed="turn.rating === 'HELPFUL'" @click="rate(turn,'HELPFUL')">有帮助</Btn>
          <Btn :disabled="turn.saving" :aria-pressed="turn.rating === 'UNHELPFUL'" @click="rate(turn,'UNHELPFUL')">没帮助</Btn>
          <small role="status">{{ turn.feedbackError || (turn.rating ? '已反馈' : '') }}</small>
        </div>
      </article>
      <NativeForm class="row" @submit.prevent="ask(question)">
        <Field v-model="question" maxlength="500" aria-label="制度问题" placeholder="输入问题或继续追问" />
        <Btn v-if="asking" @click="stop">停止</Btn>
        <Btn v-else type="submit" class="primary" :disabled="!question.trim()">发送</Btn>
        <Btn v-if="turns.length" :disabled="asking" @click="reset">新对话</Btn>
      </NativeForm>
    </section>
    <section class="box">
      <template v-if="student">
        <h2>本人已确认工时</h2>
        <NativeForm class="row" @submit.prevent="checkHours">
          <Field v-model="month" type="month" aria-label="工时月份" required :disabled="checking" />
          <Btn type="submit" :disabled="checking">查询工时</Btn>
        </NativeForm>
        <p role="status">{{ summary }}</p>
      </template>
      <h2>现行制度原文</h2>
      <NativeForm class="row" @submit.prevent="loadDocs()">
        <Field v-model="keyword" aria-label="制度关键词" placeholder="输入制度关键词" />
        <Btn type="submit" :disabled="loading">搜索</Btn>
      </NativeForm>
      <p v-if="docError" role="alert">{{ docError }}</p>
      <p v-else-if="loading" role="status">正在读取制度</p>
      <template v-else-if="docs">
        <p v-if="!docs.items.length">暂无匹配制度</p>
        <a v-for="item in docs.items" :key="item.documentId" :href="item.originalPath" target="_blank" rel="noopener noreferrer">
          {{ item.title }} · {{ item.version }}<br><small>{{ item.effectiveDate }} 生效 · {{ item.documentType }}</small>
        </a>
        <div v-if="docs.total > docs.pageSize" class="row">
          <Btn :disabled="docs.page <= 1" @click="loadDocs(docs.page-1)">上一页</Btn>
          <Btn :disabled="docs.page * docs.pageSize >= docs.total" @click="loadDocs(docs.page+1)">下一页</Btn>
        </div>
      </template>
      <p>需要人工解答时，请联系学校资助管理中心。</p>
    </section>
  </section>
</template>

<style scoped>
.help-center { display:grid; gap:16px; color:#174740; line-height:1.6; overflow-wrap:anywhere; align-items:start }
.box { display:grid; min-width:0; gap:14px; background:white; border:1px solid #d5e2dc; border-radius:16px; padding:clamp(14px,2vw,24px) }
h2,p { margin:0 }
h2 { font-size:18px }
p { white-space:pre-wrap }
header,.row { display:flex; gap:8px; align-items:center }
.row { flex-wrap:wrap }
article { display:grid; gap:12px; border-top:1px solid #d5e2dc; padding-top:14px }
strong { justify-self:end; background:#e5f4ed; padding:10px 14px; border-radius:14px 14px 2px 14px }
header p,.box>p,small { color:#536e66; font-size:14px }
.box :deep([data-control]) { box-sizing:border-box; font:inherit; min-height:44px; border:1px solid #b8d1c7; padding:7px 10px; border-radius:9px; color:#125b51; background:white }
.box :deep([data-control="field"]) { flex:1 1 145px; width:0; min-width:115px }
summary,.box :deep([data-control="button"]),a { cursor:pointer; color:#12655f }
.box :deep([data-control="button"]:hover),.box :deep([aria-pressed=true]),.result { background:#e4f5ed }
.box :deep(.primary) { background:#16665d; color:white }
.box :deep(.primary:hover) { background:#10483f }
.box :deep([disabled]) { opacity:.6 }
a,.result { display:block; padding:10px; border-left:3px solid #edbb45 }
[role=alert] { color:#a7362a }
:focus-visible { outline:3px solid #c28c18; outline-offset:2px }
@media(min-width:1100px){ .help-center { grid-template-columns:minmax(0, 1.8fr) minmax(290px,1fr) } }
</style>
