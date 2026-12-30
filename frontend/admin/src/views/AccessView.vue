<script setup lang="ts">
import { ElAlert } from 'element-plus'
</script>

<template>
  <section class="content-panel access-panel" aria-labelledby="access-title">
    <h1 id="access-title">后台访问权限</h1>
    <ElAlert title="当前账号没有此页面的访问权限" type="warning" :closable="false" show-icon />
    <RouterLink to="/messages">返回消息中心 →</RouterLink>
  </section>
</template>

<style scoped>
.access-panel { max-width:580px; margin:8vh auto; padding:32px }
.access-panel a { display:inline-flex; align-items:center; min-height:44px; margin-top:12px; font-weight:600 }
</style>
