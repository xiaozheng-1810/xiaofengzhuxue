<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage, signIn, type SessionUser } from '@xiaofeng/api'
import { reactive, ref } from 'vue'
import beeIcon from '../../../../shared/brand/bee-app-icon.png'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const form = reactive({ username: '', password: '' })
const busy = ref(false)
const error = ref('')

function enter(actor: SessionUser) {
  if (actor.roles.some(role => role === 'STUDENT' || role === 'EMPLOYER')) {
    let target = '/pages/qualification/index'
    if (actor.qualificationStatus === 'APPROVED') {
      target = actor.roles.includes('STUDENT') ? '/pages/jobs/index' : '/pages/employer-shifts/index'
    }
    uni.redirectTo({ url: target })
  } else {
    error.value = '请使用学生或用工方账号登录手机端'
  }
}

async function restore() {
  try {
    enter((await currentUser()).data)
  } catch (failure) {
    if (!(failure instanceof ApiError) || failure.code !== 'UNAUTHENTICATED') error.value = errorMessage(failure)
  }
}

async function login() {
  if (busy.value) return
  if (!form.username.trim() || !form.password) {
    error.value = '请输入账号和密码'
    return
  }
  busy.value = true
  error.value = ''
  try {
    const actor = await signIn(form.username, form.password)
    form.password = ''
    enter(actor)
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    busy.value = false
  }
}

onShow(restore)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header">
      <view class="mobile-brand">
        <img :src="beeIcon" class="mobile-icon" width="34" height="34" alt="">
        <text>小蜂助学</text>
      </view>
      <h1>手机端登录</h1>
    </view>
    <main class="mobile-content">
      <NativeForm class="mobile-card" @submit.prevent="login">
        <view class="mobile-field">
          <text>账号</text>
          <NativeTextInput v-model="form.username" aria-label="账号" class="mobile-input" maxlength="80" autocomplete="username" />
        </view>
        <view class="mobile-field">
          <text>密码</text>
          <NativeTextInput v-model="form.password" aria-label="密码" class="mobile-input" type="password"
            maxlength="72" autocomplete="current-password" />
        </view>
        <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
        <NativeActionButton class="mobile-primary" type="submit" :disabled="busy">{{ busy ? '正在登录' : '登录' }}</NativeActionButton>
        <navigator class="mobile-link" url="/pages/register/index">注册账号</navigator>
        <navigator class="mobile-link" url="/pages/jobs/index">浏览岗位</navigator>
      </NativeForm>
    </main>
  </view>
</template>
