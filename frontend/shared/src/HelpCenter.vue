<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref, nextTick } from 'vue'
import { ApiError, type Page, type SessionUser } from './index'
import { chat, feedback, historyOwner, miniOriginal, policies, readHistory, savedMessage, writeHistory,
  type Action, type Chunk, type Conversation, type Policy, type Rating, type SavedMessage } from './help'
import { isMiniProgram } from './miniTransport'
import { getConfirmedWorkSummary, getWork } from './attendance'
import { getPublicPosts } from './recruitment'
import { businessMonth } from './settlement'
import { NativeActionButton as Btn, NativeForm, NativeTextInput as Field, ChatInput, ChatLog } from './nativeControls'
import bee from '../brand/bee-assistant.webp'

const props = defineProps<{ mobile?: boolean; embedded?: boolean; copy?: (value:string) => Promise<void>; actor: SessionUser; report: (failure: unknown) => string }>()
const emit = defineEmits<{ (e:'back'):void; (e: 'visit', type: Action['type'], id?: string): void }>()
const student = props.actor.roles.includes('STUDENT')
function displayExcerpt(value: string) {
  return value.replace(/^\s*#{1,6}\s+/gm, '').replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
}
const employerCan = (resource: string) => props.actor.roles.includes('EMPLOYER') && props.actor.permissions.includes('employer.' + resource)
const month = ref(businessMonth())
const mini = isMiniProgram()
const docs = ref<Page<Policy>>()
const keyword = ref('')
const loading = ref(false)
const docError = ref('')
const original = ref('')
const originalError = ref('')
const opening = ref(false)
let search = ''

async function loadDocs(page = 1) {
  if (loading.value) return
  if (page === 1) search = keyword.value.trim()
  loading.value = true
  docError.value = ''
  try { docs.value = (await policies(page, search)).data }
  catch (error) { docError.value = report(error) }
  finally { loading.value = false }
}

interface Turn extends SavedMessage {
  copied?: string
  commenting?: boolean
  selectedSource?: string
  result?: string
  links: { label: string; type: Action['type']; id?: string }[]
  comment: string
  saving?: boolean
  feedbackError?: string
}

async function resolveAction(turn: Turn, action: Action, signal: AbortSignal) {
  const { type, filters = {} } = action
  const { month, keyword, postNo, categoryId, locationId, from, to } = filters
  try {
    if (type === 'MY_HOURS' && student) {
      const { data } = await getConfirmedWorkSummary(month)
      if (signal.aborted) return
      turn.result = data.month + ' 已确认 ' + data.confirmedMinutes + ' 分钟'
      turn.action = { type, filters: { month: data.month } }
      turn.links.push({ label: '查看工时明细', type, id: data.month })
    } else if (type === 'UNIT_HOURS' && employerCan('work-hours')) {
      const { data } = await getWork('employer', { month, status: 'PENDING_UNIT', page: 1, pageSize: 5 })
      if (signal.aborted) return
      turn.result = (month || '全部月份') + ' · 本单位待审核 ' + data.total + ' 条'
      for (const row of data.items) turn.result += '\n' + row.month + ' · 班次 ' + row.shiftId + ' · 已确认 ' + row.confirmedMinutes + ' 分钟'
      turn.links.push({ label: '查看待审核工时', type, id: month })
    } else if (type === 'POSTS') {
      const { data } = await getPublicPosts({ keyword, postNo, categoryId, locationId, from, to, page: 1 })
      if (signal.aborted) return
      turn.result = '符合条件的公开岗位共 ' + data.total + ' 个'
      for (const post of data.items.slice(0, 5)) {
        const label = post.postNo + ' · ' + post.title + ' · ' + post.unitName + ' · ' + post.location.name + ' · ' + post.hourlyRate + ' 元/小时'
        if (student) turn.links.push({ label, type, id: post.postId })
        else turn.result += '\n' + label
      }
    } else if (type === 'MAKEUP' && (student || employerCan('attendance'))) {
      turn.links.push({ label: student ? '前往考勤记录申请补卡' : '前往查看补卡申请', type })
    } else turn.result = '当前身份无法使用此查询'
  } catch (error) {
    if (!signal.aborted) {
      turn.error = report(error)
      turn.retry = true
    }
  }
}

const turns = ref<Turn[]>([])
type Panel = 'docs' | 'hours' | 'history' | 'original'
const panel = ref<Panel>()
const titles = { docs: '制度原文', hours: '我的工时', history: '消息列表', original: '制度原文' }
const position = ref(0)
const follow = ref(true)
const question = ref('')
const suggestions = student
  ? ['我本月已确认多少工时？','定位打卡失败怎么办？','每月工时上限是多少？']
  : ['补卡如何核实？','额外工时如何处理？','结算申诉由谁处理？']
let opener: HTMLElement | null = null
function openPanel(name: Panel) {
  if (typeof document !== 'undefined') opener = document.activeElement as HTMLElement
  if (name === 'history') history.value = readHistory(owner)
  panel.value = name
  nextTick(() => {
    if (typeof document !== 'undefined') opener?.closest('.bee')?.querySelector<HTMLElement>('.bee-sheet .dismiss')?.focus()
  })
}
function closePanel() {
  panel.value = undefined
  const target = opener
  nextTick(() => target?.focus?.())
  opener = null
}
async function showOriginal(item: Chunk | Policy) {
  if (opening.value) return
  opening.value = true
  originalError.value = ''
  original.value = ''
  openPanel('original')
  try {
    const text = await miniOriginal(item)
    if (typeof text === 'string') original.value = text
    else if (panel.value === 'original') closePanel()
  } catch (error) { originalError.value = report(error) }
  finally { opening.value = false }
}
function bottom() {
  follow.value = true
  position.value++
}
function updateLog() {
  if (follow.value) position.value++
}
async function copyReply(turn: Turn) {
  const value = [turn.text, turn.result].filter(Boolean).join('\n')
  try {
    if (props.copy) await props.copy(value)
    else await navigator.clipboard.writeText(value)
    turn.copied = '已复制'
  } catch { turn.copied = '请长按正文复制' }
  setTimeout(() => { turn.copied = '' }, 2200)
}
const asking = ref(false)
const owner = historyOwner(props.actor)
const history = ref(readHistory(owner))
const active = ref<number>()
let expired = false
let conversation: string | undefined
let controller: { signal: AbortSignal; abort: () => void } | undefined

function report(error: unknown) {
  if (error instanceof ApiError && error.code === 'UNAUTHENTICATED') {
    expired = true
    history.value = { owner, items: [] }
    writeHistory(history.value)
    turns.value = []
  }
  return props.report(error)
}
function remember() {
  if (expired || !active.value || !turns.value.length) return
  const current = readHistory(owner)
  const item = { key: active.value, conversationId: conversation, updated: Date.now(),
    messages: turns.value.slice(-50).map(savedMessage) }
  current.items = [item, ...current.items.filter(row => row.key !== item.key)].slice(0, 20)
  current.active = item.key
  history.value = current
  writeHistory(current)
}
function resume(item: Conversation) {
  if (item.key !== active.value) {
    stop()
    question.value = ''
    active.value = item.key
    conversation = item.conversationId
    turns.value = item.messages.map(turn => ({ ...turn, comment: '', links: [] }))
    history.value.active = item.key
    writeHistory(history.value)
  }
  closePanel()
  bottom()
}
function forget(key: number) {
  if (key === active.value) reset()
  history.value.items = history.value.items.filter(row => row.key !== key)
  writeHistory(history.value)
}
function clockLabel(time: number) {
  const date = new Date(time + 8 * 3600_000)
  return date.toISOString().slice(5, 16).replace('T', ' ')
}
function myHoursIntent(text: string): Action | undefined {
  if (!student) return
  const match = /^(?:查(?:询|一下)?|查看)?(?:我|本人)?的?(本月|当月|这个月|\d{4}-(?:0[1-9]|1[0-2]))?(?:已确认)?(?:了)?(?:多少|有多少)?工时(?:是多少|有多少|多少|吗)?[？?]?$/.exec(text)
  if (match && /我|本人|已确认/.test(text)) {
    return { type: 'MY_HOURS', filters: { month: match[1]?.includes('-') ? match[1] : businessMonth() } }
  }
}

function makeController() {
  if (typeof AbortController !== 'undefined') return new AbortController()
  let cancel: (() => void) | undefined
  const signal = { aborted: false, addEventListener(_event:string, handler:()=>void) { cancel = handler } }
  return { signal: signal as unknown as AbortSignal, abort() { signal.aborted = true; cancel?.() } }
}

async function ask(value: string, shortcut?: Action, typed = false) {
  if (!value.trim() || asking.value || expired) return
  if (!active.value) active.value = Date.now()
  const turn = reactive<Turn>({ question: value.trim(), text: '', sources: [], links: [], comment: '' })
  turns.value.push(turn)
  if (typed) question.value = ''
  if (panel.value) closePanel()
  bottom()
  asking.value = true
  controller = makeController()
  const signal = controller.signal
  try {
    shortcut ??= myHoursIntent(turn.question)
    if (shortcut) {
      turn.action = shortcut
      await resolveAction(turn,shortcut,signal)
      if (!signal.aborted) turn.done = true
      return
    }
    await chat(turn.question, conversation, signal, frame => {
      if (signal.aborted) return
      switch (frame.event) {
        case 'meta': conversation = frame.data.conversationId; turn.id = frame.data.answerId; break
        case 'delta': turn.text += frame.data.text; break
        case 'sources': turn.sources = frame.data.items; break
        case 'fallback': turn.text = [frame.data.message, frame.data.consultationText].filter(Boolean).join('\n'); break
        case 'action': turn.action = frame.data; break
        case 'error': turn.error = frame.data.message; turn.retry = frame.data.retryable; break
        case 'done': turn.done = true; turn.rejected = frame.data.outcome === 'REJECTED'; break
      }
      updateLog()
    })
    if (turn.done && turn.action && !signal.aborted) await resolveAction(turn, turn.action, signal)
  } catch (error) {
    turn.error = signal.aborted ? '已停止回答' : report(error)
    turn.retry = true
  } finally {
    if (controller?.signal === signal) {
      asking.value = false
      controller = undefined
      remember()
      updateLog()
    }
  }
}

async function rate(turn: Turn, rating: Rating) {
  if (!turn.id || turn.saving) return
  turn.saving = true
  turn.feedbackError = ''
  try {
    await feedback(turn.id, rating, turn.comment)
    turn.rating = rating
    turn.commenting = false
    if (!asking.value && turns.value.includes(turn)) remember()
  } catch (error) { turn.feedbackError = report(error) }
  finally { turn.saving = false }
}

function reset() {
  stop()
  active.value = undefined
  history.value.active = undefined
  writeHistory(history.value)
  question.value = ''
  closePanel()
  follow.value = true
  conversation = undefined
  turns.value = []
}
function stop() {
  if (!controller) return
  controller.abort()
  controller = undefined
  asking.value = false
  const last = turns.value[turns.value.length - 1]
  if (last) { last.error = '已停止回答'; last.retry = true }
  remember()
}
defineExpose({ stop })
onBeforeUnmount(stop)
onMounted(() => {
  const current = history.value.items.find(item => item.key === history.value.active)
  if (current) resume(current)
  void loadDocs()
})
</script>

<template>
  <div class="bee" :class="{ mobile, embedded, 'panel-open': panel }" @keydown.esc="closePanel">
    <div class="conversation" :inert="panel ? true : undefined">
      <div class="bar">
        <Btn v-if="mobile" class="tap back" aria-label="返回上一页" @click="emit('back')">‹</Btn>
        <h1 class="title">小蜂</h1>
        <Btn class="tap history-button" @click="openPanel('history')">消息列表</Btn>
        <Btn class="tap new" @click="reset">＋ 新对话</Btn>
      </div>
      <ChatLog class="messages" :position="position" @follow="follow = $event">
        <div class="thread">
          <div v-if="!turns.length" class="welcome">
            <div class="intro">
              <div class="greeting">
                <div class="tag">勤工助学 · AI 助手</div>
                <div class="hello">你好，{{ actor.displayName }}</div>
                <div class="sub">{{ student ? '可以和我聊聊天，也能查工时、问制度。' : '可以和我聊聊天，也能查制度、找待办。' }}</div>
              </div>
              <img class="mascot" :src="bee" alt="小蜂" />
            </div>
            <div class="suggestions">
              <div class="caption"><span class="spark">✦</span> 你可以这样问</div>
              <Btn v-for="item in suggestions" :key="item" class="tap suggest" @click="ask(item)">
                <span>{{ item }}</span><span class="arrow">›</span>
              </Btn>
            </div>
          </div>
          <div v-for="(turn,i) in turns" :key="i" class="turn">
            <div class="mine">{{ turn.question }}</div>
            <div class="reply">
              <img class="avatar" :src="bee" alt="小蜂" />
              <div class="answer">
                <div class="bubble">
                  <div v-if="!turn.text && !turn.result && !turn.error && !turn.done" class="thinking" role="status">
                    小蜂正在思考<span class="dot">●</span><span class="dot">●</span><span class="dot">●</span>
                  </div>
                  <div v-if="turn.text" class="prose">{{ turn.text }}</div>
                  <Btn v-if="turn.result && turn.action?.type === 'MY_HOURS' && turn.links.length"
                    class="tap result hours-result" @click="emit('visit','MY_HOURS',turn.links[0].id)">
                    <span>{{ turn.result }}</span><span class="detail">查看工时明细 ›</span>
                  </Btn>
                  <div v-else-if="turn.result" class="result">{{ turn.result }}</div>
                  <div v-for="source in turn.sources" :key="source.chunkId" class="source">
                    <Btn class="tap cite" @click="turn.selectedSource = turn.selectedSource === source.chunkId ? undefined : source.chunkId">
                      {{ source.title }} · {{ source.articleNo }} · {{ source.version }} ›
                    </Btn>
                    <div v-if="turn.selectedSource === source.chunkId" class="excerpt">
                      {{ displayExcerpt(source.excerpt) }}
                      <Btn v-if="mini" class="tap cite" @click="showOriginal(source)">查看原文 · {{ source.effectiveDate }} 生效</Btn>
                      <a v-else :href="'/api/help/documents/'+encodeURIComponent(source.documentId)+'/original'" target="_blank" rel="noopener noreferrer">查看原文 · {{ source.effectiveDate }} 生效</a>
                    </div>
                  </div>
                  <div v-if="turn.sources.length" class="sub">制度以资助管理中心解释为准</div>
                  <template v-if="turn.action?.type !== 'MY_HOURS'">
                    <Btn v-for="link in turn.links" :key="link.label" class="tap action" @click="emit('visit',link.type,link.id)">{{ link.label }} ›</Btn>
                  </template>
                  <Btn v-if="turn.done && turn.action && !turn.links.length && !turn.result && !turn.error" class="tap action"
                    :disabled="asking" @click="ask(turn.question,turn.action)">
                    {{ turn.action.type === 'MAKEUP' ? '查看补卡入口' : '重新查询最新数据' }} ›
                  </Btn>
                  <div v-if="turn.error" class="failure" role="alert">{{ turn.error }}</div>
                  <Btn v-if="turn.retry" class="tap cite" :disabled="asking" @click="ask(turn.question,turn.action)">重新提问</Btn>
                </div>
                <div class="tools" v-if="turn.done || turn.error">
                  <Btn v-if="turn.text || turn.result" class="tap tool" @click="copyReply(turn)">{{ turn.copied || '复制' }}</Btn>
                  <template v-if="turn.done && turn.id">
                    <Btn class="tap tool" :class="{marked:turn.rating==='HELPFUL'}" :disabled="turn.saving" @click="rate(turn,'HELPFUL')">有帮助</Btn>
                    <Btn class="tap tool" :class="{marked:turn.rating==='UNHELPFUL'}" :disabled="turn.saving" @click="rate(turn,'UNHELPFUL')">没帮助</Btn>
                    <Btn class="tap tool" @click="turn.commenting = !turn.commenting">补充反馈</Btn>
                  </template>
                </div>
                <div v-if="turn.commenting" class="row">
                  <Field class="field" v-model="turn.comment" maxlength="200" placeholder="补充反馈（选填）" aria-label="补充反馈" />
                  <Btn class="tap cite" :disabled="turn.saving || !turn.rating" @click="rate(turn,turn.rating!)">提交</Btn>
                  <span v-if="!turn.rating" class="sub">请先选择评价</span>
                </div>
                <div v-if="turn.feedbackError || turn.rating" class="sub" role="status">{{ turn.feedbackError || '谢谢你的反馈' }}</div>
              </div>
            </div>
          </div>
        </div>
      </ChatLog>
      <div class="dock">
        <Btn v-if="!follow" class="tap latest" @click="bottom">↓ 回到最新消息</Btn>
        <div class="quick">
          <Btn class="tap chip docs-chip" @click="openPanel('docs')">制度原文</Btn>
          <Btn v-if="student" class="tap chip" @click="openPanel('hours')">我的工时</Btn>
          <Btn v-if="student" class="tap chip" :disabled="asking" @click="ask('在招岗位',{type:'POSTS',filters:{}})">在招岗位</Btn>
          <Btn v-if="student" class="tap chip" :disabled="asking" @click="ask('忘记打卡怎么办？')">补卡流程</Btn>
          <Btn v-if="employerCan('work-hours')" class="tap chip" :disabled="asking" @click="ask('待审核工时',{type:'UNIT_HOURS',filters:{}})">待审核工时</Btn>
          <Btn v-if="employerCan('attendance')" class="tap chip" @click="emit('visit','MAKEUP')">补卡核实</Btn>
        </div>
        <div class="compose">
          <ChatInput class="draft" v-model="question" @send="ask(question,undefined,true)" />
          <Btn v-if="asking" class="tap send" @click="stop">停止</Btn>
          <Btn v-else class="tap send" :disabled="!question.trim()" @click="ask(question,undefined,true)">发送</Btn>
        </div>
        <div class="notice">AI 回答仅供参考 · 请勿输入个人敏感信息</div>
      </div>
    </div>
    <div v-if="panel" class="veil" @click="closePanel"></div>
    <div class="bee-sheet" :class="{shown:panel}" :role="panel ? 'dialog':'complementary'" :aria-label="titles[panel || 'docs']">
      <div class="sheet-head">
        <div class="caption">{{ titles[panel || 'docs'] }}</div>
        <Btn v-if="panel" class="tap dismiss" aria-label="关闭" @click="closePanel">×</Btn>
      </div>
      <template v-if="panel === 'history'">
        <div class="sub">{{ mini ? '仅在本次运行和登录期间保留' : '仅在当前标签页登录期间保留' }}最近 20 个对话，每个最多 50 轮。工时等业务结果需重新查询。</div>
        <Btn class="tap action" @click="reset">＋ 新对话</Btn>
        <div v-if="!history.items.length" class="sub">暂无历史对话，发条消息试试。</div>
        <div v-for="item in history.items" :key="item.key" class="history-item" :class="{current:active===item.key}">
          <Btn class="tap resume" @click="resume(item)">
            <span class="subject">{{ item.messages[0].question }}</span>
            <span class="timestamp">{{ active === item.key ? '当前 · ' : '' }}{{ clockLabel(item.updated) }} · {{ item.messages.length }} 轮</span>
          </Btn>
          <Btn class="tap remove" :aria-label="'移除对话 ' + item.messages[0].question" @click="forget(item.key)">移除</Btn>
        </div>
      </template>
      <template v-else-if="panel === 'original'">
        <Btn class="tap cite" @click="openPanel('docs')">‹ 制度列表</Btn>
        <div v-if="opening" role="status">正在读取原文…</div>
        <div v-else-if="originalError" class="failure" role="alert">{{ originalError }}</div>
        <div v-else class="excerpt">{{ original }}</div>
      </template>
      <template v-else-if="panel === 'hours'">
        <div class="sub">选择月份，查询本人已确认的工时。</div>
        <div class="row">
          <Field v-model="month" class="field" type="month" aria-label="工时月份" />
          <Btn class="tap send" :disabled="asking || !month" @click="ask(month+' 已确认工时',{type:'MY_HOURS',filters:{month}})">查询</Btn>
        </div>
      </template>
      <template v-else>
        <NativeForm class="row" @submit.prevent="loadDocs()">
          <Field class="field" v-model="keyword" aria-label="制度关键词" placeholder="搜索制度或条款" />
          <Btn type="submit" class="tap send" :disabled="loading">搜索</Btn>
        </NativeForm>
        <div v-if="docError" class="failure" role="alert">{{ docError }}</div>
        <div v-else-if="loading" role="status">正在读取制度…</div>
        <template v-else-if="docs">
          <div v-if="!docs.items.length">暂无匹配制度</div>
          <template v-for="item in docs.items" :key="item.documentId">
            <Btn v-if="mini" class="tap source cite" @click="showOriginal(item)">
              {{ item.title }} · {{ item.version }}<br>{{ item.effectiveDate }} 生效 · {{ item.documentType }}
            </Btn>
            <a v-else class="source" :href="item.originalPath" target="_blank" rel="noopener noreferrer">
              {{ item.title }} · {{ item.version }}<br>{{ item.effectiveDate }} 生效 · {{ item.documentType }}
            </a>
          </template>
          <div v-if="docs.total > docs.pageSize" class="row">
            <Btn class="tap chip" :disabled="docs.page <= 1" @click="loadDocs(docs.page-1)">上一页</Btn>
            <Btn class="tap chip" :disabled="docs.page * docs.pageSize >= docs.total" @click="loadDocs(docs.page+1)">下一页</Btn>
          </div>
        </template>
      </template>
      <div v-if="panel !== 'history'" class="sub">如需人工解答，请联系学校资助管理中心。</div>
    </div>
  </div>
</template>

<style scoped>
.bee { --ink:#153e38; --accent:#10665b; --line:#dbe9e4; --muted:#59736e; position:relative; display:flex; height:calc(100vh - 130px); height:calc(100dvh - 130px); min-height:400px; overflow:hidden; background:#f4f8f6; border:1px solid var(--line); border-radius:20px; color:var(--ink); font-size:15px; line-height:1.6; overflow-wrap:anywhere }
.bee.mobile,.bee.embedded { height:100%; min-height:0; border:0; border-radius:0; max-width:760px; margin:auto }
.conversation { flex:1; min-width:0; display:flex; flex-direction:column; position:relative }
.bar,.sheet-head,.compose,.row,.quick,.tools,.intro,.reply,.thinking { display:flex; align-items:center }
.bar { flex:none; justify-content:space-between; padding:10px 20px; padding-top:calc(10px + env(safe-area-inset-top)); color:white; background:#174740 }
/* #ifdef MP-WEIXIN */
.mobile .bar { padding-top:4px }
/* #endif */
.title { font-size:19px; margin:0 auto 0 0; font-weight:700; color:inherit }
.tap { display:block; padding:0; margin:0; font:inherit; color:inherit; background:transparent; border:0; cursor:pointer; line-height:1.5; text-align:center; border-radius:10px }
.tap:disabled { cursor:default; opacity:.55 }
.tap:focus-visible,.field:focus-visible,.draft:focus-visible,.messages:focus-visible { outline:2px solid #d9a320; outline-offset:-2px }
.history-button,.new { width:84px; min-height:42px; font-size:14px }
.back { width:38px; min-height:42px; text-align:left; font-size:30px; line-height:1 }
.new { background:#ffffff18; border:1px solid #ffffff40; border-radius:24px }
.messages { display:block; flex:1; min-height:0; overflow-y:auto; overscroll-behavior:contain; background:linear-gradient(180deg,#e1f2e9 0,#f4f8f6 260px) }
.thread { max-width:720px; margin:auto; padding:24px 20px 12px }
.welcome { max-width:520px; margin:clamp(6px,5vh,60px) auto 24px }
.intro { justify-content:space-between; gap:6px; margin-bottom:20px }
.tag { display:inline-block; padding:3px 10px; border-radius:14px; background:#fff1be; color:#73500a; font-size:12px; font-weight:600 }
.hello { font-size:clamp(22px,5vw,30px); letter-spacing:.02em; font-weight:700; margin:8px 0 3px }
.sub { color:var(--muted); font-size:14px }
.greeting .sub { text-wrap:balance; max-width:18em }
.bee:not(.mobile) .welcome { margin-top:clamp(0px,calc(50vh - 374px),60px) }
.mascot { width:32%; max-width:156px; height:142px; object-fit:contain; flex:none }
.suggestions,.bubble { background:white; border:1px solid #e0ece6; border-radius:18px; box-shadow:0 5px 18px #17384208 }
.suggestions { padding:16px 20px 5px }
.caption { font-size:16px; font-weight:700 }
.spark { color:#cf8800; margin-right:4px }
.suggest { display:flex; justify-content:space-between; width:100%; text-align:left; align-items:center; min-height:52px; border-radius:0 }
.suggest + .suggest { border-top:1px solid var(--line) }
.arrow { color:var(--accent); font-size:24px }
.turn { padding-bottom:16px }
.mine,.bubble { padding:12px 16px; white-space:pre-wrap; user-select:text }
.mine { width:fit-content; max-width:80%; margin:0 0 18px auto; background:#c9efdb; border-radius:17px 5px 17px 17px }
.reply { gap:9px; align-items:flex-start }
.avatar { width:38px; height:38px; flex:none; background:#fff3cd; border-radius:50%; object-fit:contain }
.answer { min-width:0; max-width:86% }
.bubble { border-top-left-radius:5px; line-height:1.75 }
.result { border-left:3px solid #e2b544; background:#f3faf6; padding:10px; border-radius:6px }
.hours-result { width:100%; text-align:left }
.detail { display:block; font-size:14px; color:var(--accent); margin-top:5px; font-weight:600 }
.prose + .result { margin-top:10px }
.source { display:block; margin-top:10px; border-top:1px solid var(--line); padding-top:6px; color:var(--accent); font-size:14px }
.cite,.action { color:var(--accent); text-align:left; min-height:36px; font-size:14px }
.action { width:100%; padding:9px 12px; margin-top:8px; background:#e6f5ed; font-weight:600 }
.excerpt { padding:10px 0; color:var(--muted); white-space:pre-wrap }
.excerpt a { display:block; color:var(--accent) }
.tools { gap:4px; flex-wrap:wrap; margin-top:3px }
.tool { font-size:12px; color:var(--muted); min-height:34px; padding:0 6px }
.marked,.tool:hover,.chip:hover { background:#dcf1e6; color:var(--accent) }
.failure { color:#a43328 }
.dot { margin-left:5px; font-size:9px; color:var(--accent); animation:pulse 1.2s infinite }
.dot:nth-child(2) { animation-delay:.2s }
.dot:nth-child(3) { animation-delay:.4s }
@keyframes pulse { 50% { opacity:.2; transform:translateY(-3px) } }
@media (prefers-reduced-motion:reduce){ .dot { animation:none } }
.dock { position:relative; flex:none; background:#fff; padding:12px 16px calc(8px + env(safe-area-inset-bottom)); border-top:1px solid var(--line) }
.latest { position:absolute; left:50%; top:-46px; transform:translateX(-50%); background:#fff; color:var(--accent); border-radius:22px; font-size:13px; padding:7px 14px; box-shadow:0 2px 12px #1738421a }
.quick,.compose { max-width:720px; margin:auto; gap:8px }
.quick { overflow-x:auto; padding-bottom:10px }
.chip { flex:none; padding:7px 12px; border-radius:20px; color:var(--accent); background:#eff7f3; font-size:13px; white-space:nowrap }
.compose { border:1px solid #bcd5ca; background:#f8fbfa; border-radius:18px; padding:6px; align-items:flex-end }
.compose:focus-within { border-color:var(--accent) }
.draft,.field { display:block; min-width:0; flex:1; border:none; background:transparent; font:inherit; color:inherit; box-sizing:border-box; padding:8px; resize:none }
.draft { min-height:40px; line-height:24px; font-size:16px }
.send { background:var(--accent); color:white; padding:9px 16px; font-size:14px; min-height:40px; border-radius:13px; flex:none }
.notice { color:var(--muted); text-align:center; margin-top:7px; font-size:11px }
.bee-sheet { display:none; overflow-y:auto; padding:20px; background:#fff; box-sizing:border-box }
.sheet-head { justify-content:space-between }
.history-item { display:flex; align-items:center; gap:6px; padding:4px 8px; border-bottom:1px solid var(--line) }
.history-item.current { background:#eff8f2 }
.resume { min-width:0; flex:1; padding:9px 0; text-align:left }
.subject { display:block; overflow:hidden; white-space:nowrap; text-overflow:ellipsis }
.timestamp { display:block; font-size:12px; color:var(--muted); margin-top:4px }
.remove { flex:none; min-height:44px; padding:3px 8px; font-size:13px; color:var(--muted) }
.remove:hover { color:#a43328 }
.dismiss { font-size:24px; width:38px; height:38px }
.row { gap:8px; margin:12px 0; flex-wrap:wrap }
.field { padding:8px 10px; min-height:42px; border-radius:10px; border:1px solid var(--line); min-width:110px }
.bee-sheet > .sub { margin-top:18px }
.bee-sheet.shown { display:block; position:absolute; inset:auto 0 0; max-height:80%; border-radius:22px 22px 0 0; z-index:3; padding-bottom:calc(24px + env(safe-area-inset-bottom)) }
.veil { position:absolute; inset:0; background:#0b302e66; z-index:2 }
@media(min-width:1100px){
  .bee:not(.mobile):not(.embedded) .bee-sheet { display:block; position:static; width:310px; max-height:100%; border-left:1px solid var(--line); border-radius:0 }
  .bee:not(.mobile):not(.embedded) .docs-chip,.bee:not(.mobile):not(.embedded) .veil { display:none }
}
@media(max-width:480px){
  .thread { padding:18px 14px 10px }
  .bar { padding-left:12px; padding-right:12px }
  .welcome { margin-top:12px }
  .mascot { height:115px }
  .dock { padding-left:12px; padding-right:12px }
  .quick { gap:6px }
  .chip { padding:8px 10px }
  .bubble { padding:11px 13px }
}
</style>
