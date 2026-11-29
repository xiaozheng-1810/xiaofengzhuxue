<script setup lang="ts">
import { ElAlert } from 'element-plus'
import { ref } from 'vue'
import EmployerQualificationForm from '../components/EmployerQualificationForm.vue'

const submitted = ref(false)
</script>

<template>
  <main class="standalone-page">
    <section class="content-panel qualification-card" aria-labelledby="employer-registration">
      <h1 id="employer-registration">用工单位入驻</h1>
      <template v-if="submitted">
        <ElAlert title="申请已提交" description="登录后可查看审核进度。" type="success" show-icon :closable="false" />
      </template>
      <EmployerQualificationForm v-else @saved="submitted = true" />
      <p class="login-registration"><RouterLink to="/login">{{ submitted ? '前往登录' : '返回登录' }}</RouterLink></p>
    </section>
  </main>
</template>
