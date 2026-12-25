<script setup lang="ts">
defineProps<{modelValue:string}>()
const emit = defineEmits<{(event:'update:modelValue', value:string):void; (event:'send'):void}>()
function update(event:Event) {
  emit('update:modelValue',(event as CustomEvent<{value:string}>).detail.value)
}
</script>
<template>
  <textarea :value="modelValue" placeholder="问问小蜂…" aria-label="输入问题" auto-height
    :maxlength="500" confirm-type="send" :cursor-spacing="18" style="width:100%;max-height:112px"
    @input="update" @confirm="emit('send')" />
</template>
