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
    await session.login(form.username.trim(), form.password)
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
          <strong>小蜂助学</strong>
        </div>
        <h2>校园勤工助学</h2>
        <p>招聘、排班与审核工作台</p>
        <img :src="beeAssistant" class="login-mascot" width="672" height="672" alt="小蜂 AI 助手">
      </aside>
      <section class="login-content" aria-labelledby="login-title">
        <h1 id="login-title">登录工作台</h1>
        <p>用工单位、资助管理中心及系统管理员</p>
        <ElAlert v-if="error" :title="error" type="error" :closable="false" show-icon class="form-error" />
        <ElForm label-position="top" @submit.prevent="submit">
          <ElFormItem label="账号" for="login-account">
            <ElInput id="login-account" v-model="form.username" name="username" maxlength="80"
              autocomplete="username" size="large" placeholder="请输入账号" />
          </ElFormItem>
          <ElFormItem label="密码" for="login-password">
            <ElInput id="login-password" v-model="form.password" name="password" type="password"
              autocomplete="current-password" size="large" placeholder="请输入密码" show-password />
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
