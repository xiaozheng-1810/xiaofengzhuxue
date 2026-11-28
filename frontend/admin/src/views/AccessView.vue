<script setup lang="ts">
import { ElAlert } from 'element-plus'
</script>

<template>
  <section class="content-panel" aria-labelledby="access-title">
    <h1 id="access-title">后台访问权限</h1>
    <ElAlert title="当前账号没有此页面的访问权限" type="warning" :closable="false" show-icon />
  </section>
</template>
