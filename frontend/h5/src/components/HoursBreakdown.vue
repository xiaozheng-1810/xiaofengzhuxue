<script setup lang="ts">
import type { WorkHours } from '@xiaofeng/api/attendance'

defineProps<{ item: WorkHours }>()
</script>

<template>
  <view class="minutes">
    <view class="metric">班内<text>{{ item.inShiftMinutes }} 分钟</text></view>
    <view class="metric">额外<text>{{ item.extraMinutes }} 分钟</text></view>
    <view v-if="item.verifiedMinutes != null" class="metric">核实<text>{{ item.verifiedMinutes }} 分钟</text></view>
    <view v-if="item.finalPayableMinutes != null" class="metric payable">计薪<text>{{ item.finalPayableMinutes }} 分钟</text></view>
  </view>
</template>

<style scoped>
.minutes { display:flex; flex-wrap:wrap; gap:12px 8px; margin:14px 0 8px; padding:12px; border-radius:12px; background:#f3f7f4 }
.metric { flex:1 0 64px; font-size:13px; color:#536a61 }
.metric text,.metric uni-text { display:block; font-size:15px; font-weight:600; color:#22342c; font-variant-numeric:tabular-nums }
.payable,.payable text,.payable uni-text { color:#096351 }
@media(max-width:370px) { .metric { flex-basis:40% } }
</style>
