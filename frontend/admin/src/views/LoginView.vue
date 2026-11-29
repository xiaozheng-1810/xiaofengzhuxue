<script setup lang="ts">
import { errorMessage } from '@xiaofeng/api'
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput } from 'element-plus'
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import beeIcon from '../../../shared/brand/bee-app-icon.png'
import beeAssistant from '../../../shared/brand/bee-assistant.webp'
import { useSession } from '../session'

const session = useSession()
const router = useRouter()
const form = reactive({ username: '', password: '' })
const submitting = ref(false)
const error = ref('')

async function submit() {
  if (submitting.value) return
  error.value = ''
  if (!form.username.trim() || !form.password) {
    error.value = '请输入账号和密码'
    return
  }
  submitting.value = true
  try {
    await session.login(form.username, form.password)
    await router.replace(session.landingPath())
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="login-page">
    <div class="login-frame">
      <aside class="login-brand">
        <div class="login-brand-identity">
          <img :src="beeIcon" class="brand-icon" width="44" height="44" alt="">
          <div class="login-brand-text">
            <p class="login-brand-name">小蜂助学</p>
            <p class="login-brand-copy">校园勤工助学与兼职管理</p>
          </div>
        </div>
        <img :src="beeAssistant" class="login-mascot" width="672" height="672" alt="小蜂 AI 助手">
      </aside>
      <section class="login-content" aria-labelledby="login-title">
        <h1 id="login-title">电脑后台登录</h1>
        <ElAlert v-if="error" :title="error" type="error" :closable="false" show-icon class="form-error" />
        <ElForm label-position="top" @submit.prevent="submit">
          <ElFormItem label="账号" for="login-account">
            <ElInput id="login-account" v-model="form.username" name="username" maxlength="80"
              autocomplete="username" size="large" />
          </ElFormItem>
          <ElFormItem label="密码" for="login-password">
            <ElInput id="login-password" v-model="form.password" name="password" type="password"
              autocomplete="current-password" size="large" show-password />
          </ElFormItem>
          <ElButton type="primary" native-type="submit" size="large" :loading="submitting" class="login-submit">
            登录
          </ElButton>
        </ElForm>
        <p class="login-registration"><RouterLink to="/register-employer">用工单位申请入驻</RouterLink></p>
      </section>
    </div>
  </main>
</template>
