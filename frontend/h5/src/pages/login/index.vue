<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage, isDemoMode, signIn, type SessionUser } from '@xiaofeng/api'
import { reactive, ref } from 'vue'
import beeIcon from '../../../../shared/brand/bee-app-icon.png'
import beeAssistant from '../../../../shared/brand/bee-assistant.webp'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const form = reactive({ username: '', password: '' })
const busy = ref(false)
const error = ref('')
const demoMode = isDemoMode()

function useDemoAccount(username: string) {
  form.username = username
  form.password = '123456'
}

function enter(actor: SessionUser) {
  if (actor.roles.some(role => role === 'STUDENT' || role === 'EMPLOYER')) {
    let target = '/pages/qualification/index'
    if (actor.qualificationStatus === 'APPROVED') {
      target = '/pages/dashboard/index'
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
  <view class="mobile-page login-page">
    <view class="login-hero">
      <view class="mobile-brand login-brand">
        <img :src="beeIcon" class="mobile-icon" width="34" height="34" alt="">
        <text>小蜂助学</text>
      </view>
      <view class="login-hero-content">
        <view class="login-welcome">
          <text class="login-eyebrow">校园勤工助学服务</text>
          <h1 class="mobile-title">你好，欢迎回来</h1>
          <p>找到适合你的岗位，记录每一份努力。</p>
        </view>
        <image :src="beeAssistant" class="login-mascot" mode="aspectFit" aria-label="小蜂助手" />
      </view>
    </view>
    <main class="mobile-content login-content">
      <NativeForm class="mobile-card login-card" @submit.prevent="login">
        <view class="login-card-heading"><h2 class="mobile-card-title">登录账号</h2><text>学生 / 用工单位</text></view>
        <view v-if="demoMode" class="mobile-field">
          <text>本地演示 · 数据仅保存在当前运行期间</text>
          <view class="demo-accounts">
            <NativeActionButton class="mobile-choice" @click="useDemoAccount('student')">使用学生演示账号</NativeActionButton>
            <NativeActionButton class="mobile-choice" @click="useDemoAccount('employer')">使用用工方演示账号</NativeActionButton>
          </view>
        </view>
        <view class="mobile-field">
          <text>账号</text>
          <NativeTextInput v-model="form.username" aria-label="账号" class="mobile-input" maxlength="80" placeholder="请输入账号" autocomplete="username" />
        </view>
        <view class="mobile-field">
          <text>密码</text>
          <NativeTextInput v-model="form.password" aria-label="密码" class="mobile-input" type="password"
            maxlength="72" placeholder="请输入密码" autocomplete="current-password" />
        </view>
        <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
        <NativeActionButton class="mobile-primary" type="submit" :disabled="busy">{{ busy ? '正在登录' : '登录' }}</NativeActionButton>
        <view class="login-links">
          <navigator class="mobile-link" url="/pages/register/index">注册账号</navigator>
          <navigator class="mobile-link" url="/pages/jobs/index">先浏览岗位</navigator>
        </view>
      </NativeForm>
    </main>
  </view>
</template>

<style scoped>
.login-page { background: #f3f7f3; }
.login-hero { padding: calc(26px + env(safe-area-inset-top)) max(24px, calc((100vw - 450px) / 2)) 28px; color: #f7fbf5; background: radial-gradient(ellipse at 78% 75%, #28695c 0%, #174740 70%); }
/* #ifdef MP-WEIXIN */
.login-hero { padding-top: 98px; }
/* #endif */
.login-brand { font-size: 18px; letter-spacing: .03em; }
.login-hero-content { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-top: 35px; }
.login-welcome { min-width: 0; }
.login-eyebrow { color: #d9e9df; font-size: 13px; }
.login-welcome .mobile-title { margin: 10px 0; font-size: 25px; line-height: 1.3; }
.login-welcome p { max-width: 200px; margin: 0; color: #d9e9df; font-size: 14px; line-height: 1.7; }
.login-mascot { width: clamp(112px, 33vw, 155px); height: clamp(112px, 33vw, 155px); flex: none; filter: drop-shadow(0 10px 12px rgb(8 33 29 / 22%)); }
.login-content { position: relative; }
.login-card { padding: 24px; border-radius: 18px; box-shadow: 0 14px 36px rgb(23 56 66 / 9%); }
.login-card-heading { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; margin-bottom: 22px; }
.login-card-heading .mobile-card-title { margin: 0; font-size: 20px; }
.login-card-heading text { color: #71847f; font-size: 12px; }
.demo-accounts { display: flex; flex-wrap: wrap; gap: 12px; }
.demo-accounts .mobile-choice { flex: 1 1 178px; }
.login-links { display: flex; justify-content: space-between; gap: 12px; margin-top: 12px; }
.login-links .mobile-link { margin: 0; }
@media (max-width: 350px) { .login-mascot { width: 105px; height: 105px; } .login-welcome .mobile-title { font-size: 22px; } }
</style>
