<script setup lang="ts">
import { ref } from 'vue'

const emit = defineEmits<{ (event:'change', data:Event):void }>()
const label=ref('从微信会话选择证明文件')
function choose(){
  uni.chooseMessageFile({
    count:1, type:'file', extension:['pdf','jpg','jpeg','png'],
    success(result){
      const file=result.tempFiles[0]
      if(!file) return
      label.value=file.name
      emit('change',{target:{files:[{name:file.name,path:file.path,size:file.size}]}} as unknown as Event)
    },
    fail(e){ if(!/cancel/.test(e.errMsg)) uni.showToast({title:'无法选择文件，请重试',icon:'none'}) }
  })
}
</script>
<template><button @tap="choose">{{ label }}</button></template>
