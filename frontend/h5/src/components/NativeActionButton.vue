<script setup lang="ts">
import { inject } from 'vue'
const props = defineProps<{ type?: string; disabled?: boolean }>()
const emit = defineEmits<{ (event: 'click'): void }>()
const submit = inject<(() => void) | null>('xiaofeng.form.submit', null)

function activate() {
  if (props.disabled) return
  if (props.type === 'submit') submit?.()
  else emit('click')
}
</script>
<template>
  <button :disabled="disabled" @tap="activate"><slot /></button>
</template>
<style scoped>
button { background: transparent; color: inherit; font: inherit; line-height: 1.5; padding: 8px; }
button[disabled] { background: transparent; color: inherit; opacity: .55; }
button::after { border: none; }
</style>
