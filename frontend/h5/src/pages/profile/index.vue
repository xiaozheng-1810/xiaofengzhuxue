<script setup lang="ts">
import {onShow} from '@dcloudio/uni-app'
import {computed,ref} from 'vue'
import {currentUser, myQualification, ApiError, errorMessage, type Qualification, type SessionUser} from '@xiaofeng/api'
import {preferences,requestLogout} from '../../components/preferences'
import StudentNav from '../../components/StudentNav.vue'
import {NativeActionButton} from '../../components/nativeControls'
const actor=ref<SessionUser>(), info=ref<Qualification>(), error=ref(''),loading=ref(false)
const employer=computed(()=>!!actor.value?.roles.includes('EMPLOYER'))
const idLabel=computed(()=>{
  const value=info.value?.student?.studentNo || info.value?.employer?.contactPhone
  return !value?'未提供':preferences.privateNumber?'已隐藏':value.length<6?'****':value.slice(0,2)+'****'+value.slice(-2)
})
async function load(){
  actor.value=undefined;info.value=undefined;error.value='';loading.value=true
  try {
    actor.value=(await currentUser()).data
    if(actor.value.qualificationStatus!=='APPROVED'){uni.redirectTo({url:'/pages/qualification/index'});return}
    info.value=(await myQualification()).data
  }catch(e){
    if(e instanceof ApiError && e.code==='UNAUTHENTICATED')uni.reLaunch({url:'/pages/login/index'})
    else error.value=errorMessage(e)
  }finally{loading.value=false}
}
onShow(load)
</script>
<template>
  <view class="mobile-page" :class="{'v2-large':preferences.large}">
    <view class="mobile-header"><view class="v2-between"><text class="v2-title">个人主页</text><navigator url="/pages/settings/index" class="v2-setting">账号设置　›</navigator></view></view>
    <main class="mobile-content">
      <text v-if="loading">正在读取账号…</text>
      <view v-if="error" class="mobile-error">{{error}}<NativeActionButton class="mobile-link" @click="load">重试</NativeActionButton></view>
      <template v-if="actor">
        <view class="mobile-card mobile-stack">
          <view class="v2-head"><text class="v2-avatar">{{actor.displayName.slice(0,1)}}</text><view><text class="v2-title">{{actor.displayName}}</text><view class="mobile-hint">{{employer?'用工单位':'学生'}} · 认证已通过</view></view></view>
          <view v-if="info" class="v2-row">{{employer?'单位名称':'所在学院'}}<text>{{info.employer?.unitName || info.student?.collegeName}}</text></view>
          <view v-if="info?.employer" class="v2-row">经办人<text>{{info.employer.contactName}}</text></view>
          <view class="v2-row">{{employer?'联系方式':'学号'}}<text>{{idLabel}}</text></view>
          <navigator class="v2-row" url="/pages/qualification/index">资格与审核记录<text>›</text></navigator>
        </view>
        <view class="mobile-card mobile-stack">
          <navigator class="v2-row" :url="employer?'/pages/employer-shifts/index?view=attendance':'/pages/attendance/index'">{{employer?'现场考勤':'我的考勤'}}<text>›</text></navigator>
          <navigator class="v2-row" :url="employer?'/pages/employer-work-hours/index':'/pages/work-hours/index'">{{employer?'工时审核':'我的工时'}}<text>›</text></navigator>
          <navigator class="v2-row" :url="employer?'/pages/settlements/index?appealStatus=PENDING_UNIT':'/pages/settlements/index'">{{employer?'结算申诉核实':'个人结算'}}<text>›</text></navigator>
          <navigator class="v2-row" url="/pages/messages/index">站内消息<text>›</text></navigator>
        </view>
        <NativeActionButton class="mobile-choice v2-logout" @click="requestLogout">退出登录</NativeActionButton>
      </template>
    </main>
    <StudentNav v-if="actor" :employer="employer" />
  </view>
</template>
