<script setup lang="ts">
import { provide } from 'vue'

// 微信原生表单无法收集跨自定义组件的提交按钮。
const emit = defineEmits<{ (event: 'submit'): void }>()
provide('xiaofeng.form.submit', () => emit('submit'))
</script>
<template><view><slot /></view></template>
