<script setup lang="ts">
import { ref, watch, nextTick } from 'vue'
const props = defineProps<{position:number}>()
const emit = defineEmits<{(event:'follow', value:boolean):void}>()
const anchor = ref('')
watch(() => props.position, async () => {
  anchor.value = ''
  await nextTick()
  anchor.value = 'last-message'
})
function scroll(event: {detail:{deltaY:number}}) {
  if (event.detail.deltaY > 0) emit('follow',false)
}
</script>
<template>
  <scroll-view style="height:100%" scroll-y :scroll-into-view="anchor" :lower-threshold="48"
    @scroll="scroll" @scrolltolower="emit('follow',true)">
    <slot /><view id="last-message" style="height:1px"/>
  </scroll-view>
</template>
