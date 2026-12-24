<script setup lang="ts">
defineProps<{ type?: string; disabled?: boolean }>()
</script>
<template>
  <button :form-type="type === 'submit' ? 'submit' : undefined" :disabled="disabled"><slot /></button>
</template>
