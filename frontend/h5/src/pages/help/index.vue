<script setup lang="ts">
import { onHide, onShow } from '@dcloudio/uni-app'
import { currentUser, ApiError, errorMessage, type SessionUser } from '@xiaofeng/api'
import { ref, onBeforeUnmount } from 'vue'
import HelpCenter from '../../../../shared/src/HelpCenter.vue'
import type { Action } from '../../../../shared/src/help'

const actor = ref<SessionUser>()
const help = ref<{ stop: () => void }>()
const error = ref('')
const height = ref('')
const top = ref(0)
// #ifdef MP-WEIXIN
top.value = uni.getMenuButtonBoundingClientRect().bottom + 4
// #endif
// #ifdef H5
const viewport = window.visualViewport
function resize() { height.value = (viewport?.height || window.innerHeight) + 'px' }
resize()
viewport?.addEventListener('resize', resize)
onBeforeUnmount(() => viewport?.removeEventListener('resize', resize))
// #endif
function back() {
  if (getCurrentPages().length > 1) uni.navigateBack()
  else uni.reLaunch({ url:'/pages/dashboard/index' })
}
async function copy(text: string) {
  await uni.setClipboardData({data:text,showToast:false})
}
function report(failure: unknown) {
  if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({ url: '/pages/login/index' })
  if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.navigateTo({ url: '/pages/qualification/index' })
  return errorMessage(failure)
}

function visit(type: Action['type'], id = '') {
  const value = encodeURIComponent(id)
  const paths = {
    POSTS: 'jobs/index?postId=' + value,
    MY_HOURS: 'work-hours/index?month=' + value,
    UNIT_HOURS: 'employer-work-hours/index?status=PENDING_UNIT&month=' + value,
    MAKEUP: actor.value?.roles.includes('STUDENT') ? 'attendance/index' : 'employer-shifts/index?todo=MAKEUP_REVIEW',
  }
  uni.navigateTo({ url: '/pages/' + paths[type] })
}
onHide(() => help.value?.stop())
onShow(async () => {
  error.value = ''
  try { actor.value = (await currentUser()).data }
  catch (failure) { actor.value = undefined; error.value = report(failure) }
})
</script>

<template>
  <view class="bee-page" :style="{height,paddingTop:top+'px'}">
    <HelpCenter v-if="actor" class="bee-host" :key="actor.accountId" ref="help" mobile :actor="actor" :report="report" :copy="copy" @back="back" @visit="visit" />
    <view v-else class="mobile-content">
      <text role="status">{{ error || '正在打开小蜂…' }}</text>
      <navigator url="/pages/dashboard/index" open-type="redirect">返回首页</navigator>
    </view>
  </view>
</template>
<style>
.bee-page { height:100vh; height:100dvh; overflow:hidden; box-sizing:border-box; }
/* #ifdef MP-WEIXIN */
.bee-page { background:#174740 }
/* #endif */
.bee-host { display:block; height:100%; }
</style>
