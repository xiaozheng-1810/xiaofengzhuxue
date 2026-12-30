<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage } from '@xiaofeng/api'
import { getEmployerDashboard, getStudentDashboard, todoLabels, type EmployerDashboard,
  type StudentDashboard, type Todo } from '@xiaofeng/api/dashboard'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { computed, ref } from 'vue'
import beeAssistant from '../../../../shared/brand/bee-assistant.webp'
import StudentNav from '../../components/StudentNav.vue'
import { NativeActionButton } from '../../components/nativeControls'

const student = ref<StudentDashboard>()
const selectedShift = ref('')
const visibleShifts = computed(() => {
  const shifts = student.value?.shifts ?? []
  const selected = shifts.find(item => item.shift.shiftId === selectedShift.value)
  return selected ? [selected] : shifts.slice(0, 1)
})
import { preferences } from '../../components/preferences'
import { getMyShifts } from '@xiaofeng/api/recruitment'
const name=ref('')
const applying=ref<number>()
const model=computed(()=>student.value||employer.value)
const todos=computed(()=>model.value?.todos.filter(item=>item.count>0)||[])
const tools=computed(()=>employer.value?[
  ['jobs','新增岗位','employer-shifts/index?view=create'],['calendar','班次管理','employer-shifts/index'],
  ['time','工时审核','employer-work-hours/index'],['money','申诉核实','settlements/index?appealStatus=PENDING_UNIT']
]:[
  ['jobs','找岗位','jobs/index'],['calendar','我的考勤','attendance/index'],
  ['time','查工时','work-hours/index'],['money','个人结算','settlements/index']
])
const employer = ref<EmployerDashboard>()
const loading = ref(false)
const error = ref('')
const headerTop = ref(26)
// #ifdef MP-WEIXIN
headerTop.value = uni.getMenuButtonBoundingClientRect().bottom + 16
// #endif

async function load() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  student.value = undefined
  employer.value = undefined
  try {
    const { data: actor } = await currentUser()
    name.value=actor.displayName
    applying.value=undefined
    if (actor.roles.includes('STUDENT')) {
      student.value = (await getStudentDashboard()).data
      const shifts = student.value.shifts
      if (!shifts.some(item => item.shift.shiftId === selectedShift.value)) {
        const next = shifts.find(item => item.assignment?.status === 'ACTIVE')
        selectedShift.value = (next ?? shifts[0])?.shift.shiftId ?? ''
      }
      if (!shifts.length) {
        try { applying.value=(await getMyShifts({view:'APPLYING',page:1})).data.total }
        catch { applying.value=undefined }
      }
    }
    else if (actor.roles.includes('EMPLOYER')) employer.value = (await getEmployerDashboard()).data
    else error.value = '请使用学生或用工方账号访问手机端'
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') {
      uni.reLaunch({ url: '/pages/login/index' })
    } else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') {
      uni.redirectTo({ url: '/pages/qualification/index' })
    } else error.value = errorMessage(failure)
  } finally {
    loading.value = false
  }
}

function todoPath(type: Todo['type']) {
  if (student.value) {
    if (type === 'WORK_HOURS_CONFIRM') return '/pages/work-hours/index?status=PENDING_STUDENT'
    return '/pages/my-shifts/index?todo=' + type
  }
  if (type === 'WORK_HOURS_AUDIT') return '/pages/employer-work-hours/index?status=PENDING_UNIT'
  if (type === 'OVERTIME') return '/pages/employer-work-hours/index?status=OVERTIME'
  if (type === 'APPEAL_UNIT_REVIEW') return '/pages/settlements/index?appealStatus=PENDING_UNIT'
  return '/pages/employer-shifts/index?todo=' + type
}

onShow(load)
</script>

<template>
  <view class="home mobile-page" :class="{unit:!!employer,'v2-large':preferences.large,quiet:preferences.quiet}">
    <view class="sun" :style="{paddingTop:headerTop+'px'}">
      <view class="brand"><image class="logo" src="../../../../shared/brand/bee-app-icon.png" mode="aspectFit"/><text>小蜂助学</text>
        <navigator v-if="model" class="inbox" url="/pages/messages/index">消息 {{ model.unreadMessages || '' }}　›</navigator>
      </view>
      <view class="hero">
        <view class="copy">
          <text class="date">{{ model?.today }}</text>
          <view class="hello">{{ name ? '你好，'+name : '欢迎回来' }}</view>
          <text v-if="model">今日 {{ model.shifts.length }} 个班次{{ employer?' · 用工工作台':'' }}</text>
        </view>
        <navigator url="/pages/help/index" aria-label="问小蜂"><image :src="beeAssistant" class="mascot" mode="aspectFit" /></navigator>
      </view>
    </view>
    <main class="mobile-content">
      <view v-if="loading" class="mobile-card" role="status">正在读取今日安排…</view>
      <view v-else-if="error" class="mobile-card"><text class="mobile-error">{{error}}</text>
        <NativeActionButton class="mobile-link" @click="load">重试</NativeActionButton>
        <navigator url="/pages/login/index" open-type="reLaunch" class="mobile-link">返回登录</navigator>
      </view>
      <template v-else-if="model">
        <template v-if="student">
          <view v-if="student.shifts.length > 1" class="shift-picker" aria-label="切换今日班次">
            <NativeActionButton v-for="slot in student.shifts" :key="slot.shift.shiftId"
              class="shift-tab" :class="{current:selectedShift === slot.shift.shiftId}"
              :aria-pressed="selectedShift === slot.shift.shiftId"
              @click="selectedShift = slot.shift.shiftId">
              {{ timeLabel(slot.shift.startAt).slice(11) }} – {{ timeLabel(slot.shift.endAt).slice(11) }}
            </NativeActionButton>
          </view>
          <view v-for="item in visibleShifts" :key="item.shift.shiftId" class="ticket" aria-live="polite">
            <view class="v2-between"><text class="caption">今日工作证</text><text class="tag">{{item.assignment?.status==='COMPLETED'?'已结束':'已录用'}}</text></view>
            <view class="hour">{{ timeLabel(item.shift.startAt).slice(11) }} <text>—</text> {{timeLabel(item.shift.endAt).slice(11)}}</view>
            <navigator :url="'/pages/my-shifts/index?shiftId='+item.shift.shiftId+'&applicationId='+item.application.applicationId">
              <view class="ticket-details">
                <view class="v2-between"><text class="title">{{item.postTitle}}</text><text>›</text></view>
                <view class="mobile-hint">{{item.location.name}} · {{item.location.address}}</view>
              </view>
            </navigator>
            <view class="tear"/>
            <navigator v-if="item.assignment" :url="'/pages/attendance/index?assignmentId='+item.assignment.assignmentId" class="mobile-primary">
              {{item.assignment.status==='ACTIVE'?'定位打卡 · 查看时段':'查看考勤'}}
            </navigator>
          </view>
          <view v-if="!student.shifts.length" class="ticket">
            <view class="v2-between"><text class="caption">今日安排</text><text class="tag">暂无排班</text></view>
            <view class="headline">{{applying?'查看报名进度':'探索校园岗位'}}</view>
            <view class="mobile-hint">{{applying?'你有 '+applying+' 份申请正在处理中。':'按工作时间、地点和时薪挑选岗位。'}}</view>
            <view class="tear"/>
            <navigator :url="applying?'/pages/my-shifts/index?view=APPLYING':'/pages/jobs/index'" class="mobile-primary">{{applying?'查看我的班次':'浏览岗位'}}　→</navigator>
          </view>
        </template>
        <view v-if="employer" class="ticket">
          <text class="caption">今日用工</text>
          <view class="metrics">
            <navigator url="/pages/employer-shifts/index?view=posts"><view class="amount">{{employer.activePostCount}}</view>在招岗位</navigator>
            <navigator url="/pages/employer-shifts/index"><view class="amount">{{employer.shifts.length}}</view>今日班次</navigator>
            <navigator url="/pages/employer-shifts/index"><view class="amount">{{employer.vacancyCount}}</view>空缺名额</navigator>
          </view>
          <navigator class="mobile-primary" url="/pages/employer-shifts/index?view=attendance">现场考勤　→</navigator>
        </view>
        <view class="tools">
          <navigator v-for="tool in tools" :key="tool[0]" :url="'/pages/'+tool[2]" class="tool">
            <view class="tool-icon"><image :src="'/static/v2/'+tool[0]+'.svg'" mode="aspectFit"/></view><text>{{tool[1]}}</text>
          </navigator>
        </view>
        <view class="section v2-between"><text class="title">我的待办</text><navigator url="/pages/messages/index" class="mobile-hint">全部消息　›</navigator></view>
        <view class="list">
          <navigator v-for="item in todos" :key="item.type" :url="todoPath(item.type)" class="v2-row">
            <text>{{todoLabels[item.type]}}</text><text class="tag">{{item.count}}　›</text>
          </navigator>
          <view v-if="!todos.length" class="mobile-hint v2-row">当前没有待处理事项</view>
          <navigator url="/pages/messages/index?unread=true" class="v2-row"><view class="v2-between" style="width:100%"><text>未读消息</text><text>{{model.unreadMessages}}　›</text></view></navigator>
        </view>
        <template v-if="employer">
          <view class="section title">今日班次</view>
          <view class="list">
            <view v-if="!employer.shifts.length" class="mobile-hint v2-row">今天暂无班次</view>
            <navigator v-for="item in employer.shifts" :key="item.shiftId" class="v2-row" :url="'/pages/employer-shifts/index?shiftId='+item.shiftId">
              <text>{{timeLabel(item.startAt).slice(11)}} – {{timeLabel(item.endAt).slice(11)}}</text>
              <text>{{item.status==='OPEN'?'空缺 '+item.remainingSeats+' 人':item.status==='CANCELLED'?'已取消':'已结束'}}　›</text>
            </navigator>
          </view>
        </template>
      </template>
    </main>
    <StudentNav v-if="model" :employer="!!employer" />
  </view>
</template>
<style scoped>
.home{max-width:522px;margin:0 auto;background:#faf9f4;color:#2d2b21;min-height:100vh}
.sun{background:linear-gradient(120deg,#fff2cb,#ffda73);padding:22px 23px 65px}
.unit .sun{background:linear-gradient(115deg,#103d36,#1d6451);color:white}
.brand,.hero,.metrics,.tools{display:flex;align-items:center;justify-content:space-between}
.brand{font-weight:bold;font-size:17px;gap:9px}.logo{width:30px;height:30px;border-radius:9px}
.inbox{margin-left:auto;font-weight:500;font-size:14px;line-height:44px}
.hero{min-height:134px;gap:8px}.copy{min-width:0;overflow-wrap:anywhere}.date{font:600 13px Arial;letter-spacing:1px}
.hello{font-size:clamp(21px,6vw,27px);font-weight:750;line-height:1.3;margin:8px 0}
.mascot{display:block;width:124px;height:130px;animation:arrive .42s ease-out;filter:drop-shadow(0 7px 8px #52330018)}
@keyframes arrive{from{opacity:.4;transform:translateY(6px)}to{opacity:1;transform:none}}
.quiet .mascot{animation:none}@media(prefers-reduced-motion:reduce){.mascot{animation:none}}
.mobile-content{margin:-60px auto 0;padding-top:0;position:relative}
.ticket,.tools,.list{background:white;border-radius:22px;box-shadow:0 5px 18px #54390009}
.ticket-details { width:100%; overflow-wrap:anywhere }
.ticket{margin-bottom:16px;padding:20px}.caption{font-weight:700;letter-spacing:.3px}
.tag{border-radius:18px;background:#e6f4ec;color:#13533e;padding:4px 12px;font-size:13px}
.hour,.amount{font:700 clamp(30px,9vw,40px) Arial;letter-spacing:-1px;margin:17px 0 7px}
.hour text,.hour uni-text{color:#9e9a8b;font-weight:400;font-size:.8em}
.headline{font-size:25px;font-weight:700;margin:20px 0 3px}
.title{font-size:18px;font-weight:bold}
.tear{margin:20px 0 17px;border-top:2px dashed #edece4;position:relative}
.tear:before,.tear:after{content:'';width:20px;height:20px;border-radius:50%;background:#faf9f4;position:absolute;top:-11px}
.tear:before{left:-30px}.tear:after{right:-30px}
.section{margin:22px 3px 12px}.list{padding:4px 18px}
.section>navigator,.section>uni-navigator{display:inline-flex;align-items:center;min-height:44px;padding:0 4px}
.metrics{font-size:13px;text-align:center;margin:4px 0 18px}.metrics>navigator,.metrics>uni-navigator{flex:1}
.amount{font-size:28px;color:#135344}.unit .mobile-primary{background:#103d36;color:white}
.tools{padding:15px 4px;border-radius:18px}.tool{flex:1;min-width:0;text-align:center;font-size:13px;white-space:nowrap}
.tool-icon{width:40px;height:40px;border-radius:14px;background:#fff1c9;display:flex;align-items:center;justify-content:center;margin:0 auto 6px}
.tool:nth-child(even) .tool-icon{background:#e1f1ea}.tool-icon image,.tool-icon uni-image{width:23px;height:23px}
@media(max-width:350px){.mascot{width:96px;height:108px}.sun{padding-inline:16px}.ticket{padding:16px}.hour{font-size:28px}}
.shift-picker { display:flex; flex-wrap:wrap; gap:6px; padding:5px; border-radius:18px; margin-bottom:10px; background:#fff9e8 }
.shift-tab { flex:1 0 112px; display:flex; justify-content:center; align-items:center; font:600 14px Arial; min-height:44px; border:none; border-radius:14px; background:transparent; color:#405851; padding:0 }
.shift-tab.current { color:white; background:#103d36 }
@media (prefers-reduced-motion:no-preference) {
  .home:not(.quiet) .ticket { animation:ticket-in .22s ease-out }
  .home:not(.quiet) .tool-icon,.home:not(.quiet) .mobile-primary,.home:not(.quiet) .shift-tab { transition:transform .14s ease,background-color .16s ease }
  .home:not(.quiet) .tool:active .tool-icon { transform:translateY(-3px) }
  .home:not(.quiet) .mobile-primary:active { transform:scale(.98) }
}
@keyframes ticket-in { from { opacity:.6; transform:translateY(6px) } to { opacity:1; transform:none } }
</style>
