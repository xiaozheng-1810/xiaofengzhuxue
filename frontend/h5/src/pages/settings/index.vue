<script setup lang="ts">
import {preferences,setPreference,requestLogout} from '../../components/preferences'
import {NativeActionButton} from '../../components/nativeControls'
const entries=[
  {key:'large',label:'放大首页和个人页文字'},
  {key:'quiet',label:'减少首页动效'},
  {key:'privateNumber',label:'隐藏学号或联系方式'}
] as const
function apply(key:typeof entries[number]['key'],event:Event) {
  setPreference(key,(event as CustomEvent<{value:boolean}>).detail.value)
}
function back(){
  const pages=getCurrentPages()
  if(pages[pages.length-2]?.route==='pages/profile/index')uni.navigateBack()
  else uni.redirectTo({url:'/pages/profile/index'})
}
</script>
<template>
  <view class="mobile-page" :class="{'v2-large':preferences.large}">
    <view class="mobile-header"><view class="v2-between"><text class="v2-title">账号设置</text><NativeActionButton class="v2-setting" @click="back">个人主页　›</NativeActionButton></view></view>
    <main class="mobile-content">
      <view class="mobile-card mobile-stack">
        <view v-for="entry in entries" :key="entry.key" class="v2-row"><text>{{entry.label}}</text>
          <switch color="#12655f" :aria-label="entry.label" :checked="preferences[entry.key]" @change="apply(entry.key,$event)" />
        </view>
        <text class="mobile-hint">显示偏好保存在此设备上，个人编号始终脱敏。</text>
      </view>
      <NativeActionButton class="mobile-choice v2-logout" @click="requestLogout">退出登录</NativeActionButton>
    </main>
  </view>
</template>
