<script setup lang="ts">
import { listMessages, type Message } from '@xiaofeng/api'
import { shiftPeriod, timeLabel } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import NavigationIcon from '../components/NavigationIcon.vue'
import { useDashboard } from '../useDashboard'
import { useBusinessMenu } from '../useBusinessMenu'
import { useRequestFeedback } from '../useRequestFeedback'
import { useMessageRoute } from '../useMessageRoute'
import { useSession } from '../session'

const props = defineProps<{ role: 'CENTER' | 'EMPLOYER' }>()
const session = useSession()
const { report } = useRequestFeedback()
const { employer, entries, total, busy, error, load } = useDashboard(props.role)
const messageRoute = useMessageRoute()
const messages = ref<Message[]>([])
const news = computed(() => messages.value.map(item => ({
  ...item, destination: item.target ? messageRoute(item.target) : undefined,
})))
const hovered = ref<number>()
const focused = ref<number>()
const highlight = computed(() => hovered.value ?? focused.value)
const category = computed(() => highlight.value == null ? undefined : entries.value[highlight.value])
const messageError = ref('')
const loadingNews = ref(true)
const day = new Intl.DateTimeFormat('zh-CN', {
  month: 'long', day: 'numeric', weekday: 'long', timeZone: 'Asia/Shanghai',
}).format(new Date())
const palette = ['#1c6455', '#f2b431', '#77b79c', '#e78c67', '#7499b5', '#917aaf', '#a4b457', '#b46e7b']
const chart = computed(() => {
  if (!total.value) return 'var(--border)'
  let start = 0
  const stops = entries.value.map((entry, index) => {
    const end = start + 360 * entry.count / total.value
    const color = highlight.value == null || highlight.value === index ? palette[index] : 'var(--border)'
    const stop = color + ' ' + start + 'deg ' + end + 'deg'
    start = end
    return stop
  })
  return 'conic-gradient(' + stops.join(',') + ')'
})
const shortcuts = useBusinessMenu()

async function loadNews() {
  loadingNews.value = true
  messageError.value = ''
  try {
    messages.value = (await listMessages({ page: 1 })).data.items.slice(0, 4)
  } catch (failure) { messageError.value = report(failure) }
  finally { loadingNews.value = false }
}

onMounted(loadNews)
</script>

<template>
  <section class="home">
    <div class="campus-banner welcome">
      <span>{{ day }}　·　{{ role === 'CENTER' ? '中心审核工作台' : '用工工作台' }}</span>
      <h1>你好，{{ session.actor?.displayName }}</h1>
      <p v-if="busy" role="status">正在读取工作台</p>
      <p v-else-if="!error">{{ total ? '现有 ' + total + ' 件事项待处理' : '当前没有待处理事项' }}</p>
      <div class="hero-links">
        <RouterLink v-if="role === 'EMPLOYER'" class="action" to="/posts?create=1">
          <NavigationIcon name="add" />新增岗位
        </RouterLink>
        <RouterLink :class="{ action: role === 'CENTER' }" to="/todos">
          查看待办清单 <NavigationIcon name="next" />
        </RouterLink>
      </div>
    </div>
    <div v-if="error" class="error-row">
      <ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton>
    </div>
    <div class="home-grid">
      <div class="home-column">
        <section v-if="employer" class="content-panel">
          <div class="row"><h2>今日用工</h2><span>{{ employer.today }}</span></div>
          <div class="numbers">
            <RouterLink to="/posts?status=PUBLISHED">在招岗位<strong>{{ employer.activePostCount }}</strong></RouterLink>
            <span>今日班次<strong>{{ employer.shifts.length }}</strong></span>
            <span>今日空缺<strong>{{ employer.vacancyCount }}</strong></span>
            <RouterLink to="/messages?unread=true">未读消息<strong>{{ employer.unreadMessages }}</strong></RouterLink>
          </div>
          <p v-if="!employer.shifts.length" class="quiet">今天暂无班次</p>
          <div v-for="shift in employer.shifts" :key="shift.shiftId" class="row shift">
            <RouterLink :to="{ path: '/posts', query: { shiftId: shift.shiftId, postId: shift.postId } }">
              {{ shiftPeriod(shift.startAt, shift.endAt).slice(5) }}
            </RouterLink>
            <span>{{ shift.status === 'CANCELLED' ? '已取消' : shift.status === 'ENDED' ? '已结束' : '空缺 ' + shift.remainingSeats + ' 人' }}</span>
            <RouterLink v-if="session.can('employer.attendance')" :to="{ path: '/attendance', query: { shiftId: shift.shiftId } }">现场考勤</RouterLink>
          </div>
        </section>
        <section v-if="role === 'CENTER' && !busy && !error" class="content-panel">
          <div class="row"><h2>审核分布</h2><RouterLink to="/todos">全部待办</RouterLink></div>
          <div class="summary">
            <div class="ring" :style="{ background: chart }" aria-hidden="true">
              <strong :key="category?.type">{{ category?.count ?? total }}</strong>
              <span>{{ category?.label ?? '全部待处理' }}</span>
            </div>
            <div class="legend">
              <RouterLink v-for="(item, index) in entries" :key="item.type" :to="item.path"
                @mouseenter="hovered = index" @mouseleave="hovered = undefined"
                @focus="focused = index" @blur="focused = undefined">
                <i :style="{ background: palette[index] }" />{{ item.label }}<strong>{{ item.count }}</strong>
              </RouterLink>
            </div>
          </div>
        </section>
        <section v-if="shortcuts.length" class="content-panel">
          <h2>常用业务</h2>
          <div class="shortcuts" :class="{compact:shortcuts.length === 5}">
            <RouterLink v-for="item in shortcuts" :key="item.path" :to="item.path">
              <span class="tile-icon"><NavigationIcon :name="item.path" /></span>{{ item.label }}
            </RouterLink>
          </div>
        </section>
      </div>
      <section class="content-panel">
        <div class="row"><h2>最新消息</h2><RouterLink to="/messages">消息中心</RouterLink></div>
        <p v-if="loadingNews" role="status">正在读取消息</p>
        <div v-else-if="messageError" class="error-row" role="alert">{{ messageError }}<ElButton @click="loadNews">重试</ElButton></div>
        <div v-else-if="!messages.length" class="empty-news">
          <span class="tile-icon"><NavigationIcon name="/messages" /></span>
          <strong>暂无消息</strong>
          <span>收到新通知后会显示在这里</span>
        </div>
        <article v-for="message in news" :key="message.messageId" class="news">
          <div class="row">
            <time :datetime="message.createdAt">{{ timeLabel(message.createdAt) }}</time>
            <RouterLink v-if="message.destination" :to="message.destination" :aria-label="'查看事项 ' + message.title">查看事项 ›</RouterLink>
          </div>
          <strong><i v-if="!message.readAt" aria-label="未读" />{{ message.title }}</strong>
          <span>{{ message.summary }}</span>
        </article>
      </section>
    </div>
  </section>
</template>

<style scoped>
.home, .home-column { display: grid; gap: 18px; min-width: 0; }
.home-grid { display: grid; gap: 18px; grid-template-columns: minmax(0, 1.7fr) minmax(280px, 1fr); align-items: start; }
.welcome { min-height: 208px; }
.welcome > span { font-size: 13px; letter-spacing: .5px; }
.welcome h1 { margin-top: 10px; font-size: clamp(24px, 2.2vw, 36px); max-width: 60%; overflow-wrap: anywhere; }
.welcome p { margin: 6px 0; }
.hero-links, .hero-links a, .row, .shortcuts a, .legend a { display: flex; align-items: center; gap: 10px; }
.hero-links { margin-top: 18px; gap: 18px; flex-wrap: wrap; }
.hero-links a { color: var(--ink); font-weight: bold; gap: 6px; }
.action { border-radius: 24px; padding: 11px 20px; background: var(--honey); }
.action:hover { background: #ffda7a; }
.row { justify-content: space-between; flex-wrap: wrap; }
.row span, .quiet, .news, .numbers { color: var(--muted); }
.shortcuts, .numbers { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 145px), 1fr)); gap: 10px; margin-top: 16px; }
.shortcuts.compact { grid-template-columns:repeat(auto-fit,minmax(min(100%,180px),1fr)) }
.shortcuts a { color: var(--ink); font-weight: 600; border-radius: 12px; padding: 5px; }
.numbers { grid-template-columns: repeat(4, 1fr); }
.numbers strong { display: block; font-size: 29px; color: var(--ink); }
.shift, .news { margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--border); }
.news { display: grid; gap: 5px; overflow-wrap: anywhere; }
.news time { font-size: 12px; }
.news strong { color: var(--ink); }
.news i, .legend i { display: inline-block; width: 9px; height: 9px; border-radius: 50%; background: #e6a919; margin-right: 6px; }
.summary { display: flex; flex-wrap: wrap; justify-content: space-evenly; gap: 24px; align-items: center; margin: 16px auto 0; }
.ring { position: relative; isolation: isolate; width: 148px; height: 148px; border-radius: 50%; display: grid; place-content: center; text-align: center; }
.ring:before { content: ''; background: white; border-radius: 50%; position: absolute; inset: 15px; z-index: -1; }
.ring strong { font-size:30px; font-variant-numeric:tabular-nums; animation:count-in .16s ease-out }
.ring span { font-size:13px; color:var(--muted); max-width:102px }
@keyframes count-in { from { opacity:.5; transform:translateY(3px) } to { opacity:1; transform:none } }
.empty-news { display:grid; justify-items:center; gap:7px; padding:32px 0; font-size:13px; color:var(--muted) }
.empty-news strong { font-size:15px; color:var(--ink) }
.news a { display:inline-flex; align-items:center; font-weight:600; font-size:13px; min-height:30px }
.legend a,.shortcuts a,.action,.shortcuts .tile-icon { transition:background-color .16s,transform .16s ease-out,box-shadow .16s }
.shortcuts a:is(:hover,:focus-visible) .tile-icon { transform:translateY(-2px); background:#fff0bc }
.legend a:focus-visible,.shortcuts a:focus-visible { background:var(--mint) }
.action:hover { box-shadow:0 4px 12px #6e500b1c; transform:translateY(-1px) }
.action:active,.shortcuts a:active { transform:scale(.98) }
.legend a::after { content:'›'; color:#57746a; font-size:18px; line-height:1 }
.legend a:hover,.shortcuts a:hover,.action:hover { text-decoration:none }
.legend { flex: 1; max-width: 340px; min-width: 190px; }
.legend a { padding: 8px; border-radius: 8px; color: var(--ink); }
.legend strong { margin-left: auto; }
.legend a:hover, .shortcuts a:hover { background: var(--mint); }
@media (max-width: 960px) {
  .home-grid { grid-template-columns: minmax(0, 1fr); }
  .numbers { grid-template-columns: repeat(2, 1fr); }
  .welcome h1 { max-width: 95%; }
}
</style>
