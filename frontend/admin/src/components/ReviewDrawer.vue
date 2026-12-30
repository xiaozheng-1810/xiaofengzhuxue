<script setup lang="ts">
import { ElDrawer, ElMessageBox } from 'element-plus'
import { ref, watch } from 'vue'

const open = defineModel<boolean>({ required: true })
const props = defineProps<{ title: string; size: string; saving: boolean; record?: object }>()
const edited = ref(false)
watch([open, () => props.record], () => { edited.value = false })

async function beforeClose(done: () => void) {
  if (props.saving) return
  if (edited.value) {
    try {
      await ElMessageBox.confirm('关闭后将丢失未提交的修改。', '关闭详情', {
        confirmButtonText: '放弃修改', cancelButtonText: '继续填写', type: 'warning',
      })
    } catch { return }
  }
  done()
}
</script>

<template>
  <ElDrawer v-model="open" :title="title" :size="size" :before-close="beforeClose"
    :show-close="!saving" :close-on-click-modal="!saving" :close-on-press-escape="!saving">
    <div class="review-body" @input.capture="edited = true" @change.capture="edited = true">
      <slot />
    </div>
  </ElDrawer>
</template>
