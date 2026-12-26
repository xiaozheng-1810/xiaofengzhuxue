<script setup lang="ts">
const props = defineProps<{ modelValue: string; type?: string; disabled?: boolean; placeholder?: string; maxlength?: string | number }>()
const emit = defineEmits<{ (event: 'update:modelValue', value: string): void }>()
function update(event: Event) {
  emit('update:modelValue', (event as Event & { detail: { value: string } }).detail.value)
}
function selected(event: Event) {
  return (event as Event & { detail: { value: string } }).detail.value
}
function updateDate(event: Event) {
  emit('update:modelValue', selected(event) + 'T' + (props.modelValue.split('T')[1] || '00:00'))
}
function updateTime(event: Event) {
  if (props.modelValue.includes('T')) emit('update:modelValue', props.modelValue.split('T')[0] + 'T' + selected(event))
}
</script>
<template>
  <picker v-if="type === 'month'" mode="date" fields="month" :value="modelValue" :disabled="disabled" @change="update">
    <view>{{ modelValue || placeholder || '选择月份' }}</view>
  </picker>
  <view v-else-if="type === 'datetime-local'" class="native-datetime">
    <picker mode="date" :value="modelValue.split('T')[0]" :disabled="disabled" @change="updateDate">
      <view>{{ modelValue.split('T')[0] || '选择日期' }}</view>
    </picker>
    <picker mode="time" :value="(modelValue.split('T')[1] || '00:00').slice(0, 5)" :disabled="disabled || !modelValue" @change="updateTime">
      <view>{{ modelValue.split('T')[1]?.slice(0, 5) || '选择时间' }}</view>
    </picker>
  </view>
  <input v-else :value="modelValue" :type="type === 'number' ? 'number' : 'text'" :password="type === 'password'"
    :disabled="disabled" :placeholder="placeholder" :maxlength="Number(maxlength) || 140"
    @input="update" />
</template>
<style scoped>
.native-datetime { display: flex; align-items: center; gap: 12px; height: 100%; }
.native-datetime picker { flex: 1; min-width: 0; }
</style>
