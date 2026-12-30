<script setup lang="ts">
defineProps<{
  modelValue:string
  options:{value:string;label:string}[]
  placeholder?:string
  clearable?:boolean
}>()
const emit=defineEmits<{(type:'update:modelValue', value:string):void}>()
function update(event:Event){ emit('update:modelValue',(event.target as HTMLSelectElement).value) }
</script>
<template>
  <select class="mobile-input" :value="modelValue" @change="update">
    <option v-if="placeholder" value="" :disabled="!clearable">{{placeholder}}</option>
    <option v-for="entry in options" :key="entry.value" :value="entry.value">{{entry.label}}</option>
  </select>
</template>
