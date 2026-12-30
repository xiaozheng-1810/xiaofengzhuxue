<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref, onMounted } from 'vue'
import { preferences } from './preferences'
import bee from '../../../shared/brand/bee-assistant.webp'

const props=defineProps<{employer?:boolean}>()
const route=ref('')
const attendance=ref(false)
const links=computed(()=>[
  {label:'首页',path:'dashboard',icon:'home'},
  props.employer?{label:'招聘',path:'employer-shifts',query:'?view=posts',icon:'jobs'}:{label:'岗位',path:'jobs',icon:'jobs'},
  {label:'小蜂',path:'help',icon:'bee'},
  props.employer?{label:'考勤',path:'employer-shifts',query:'?view=attendance',icon:'calendar'}:{label:'班次',path:'my-shifts',icon:'calendar'},
  {label:'我的',path:'profile',icon:'user'},
])
function update(){
  const pages=getCurrentPages()
  const item=pages[pages.length-1]
  route.value=item?.route?.split('/')[1] || ''
  attendance.value=(item as unknown as {options?:{view?:string}})?.options?.view==='attendance'
  // #ifdef H5
  attendance.value=window.location.hash.includes('view=attendance')
  // #endif
}
function active(i:number){
  if(i===4) return ['profile','qualification','settlements','messages','work-hours','employer-work-hours','settings'].includes(route.value)
  if(!props.employer && route.value==='attendance') return i===3
  if(props.employer && (i===1||i===3)) return route.value==='employer-shifts' && attendance.value===(i===3)
  return route.value===links.value[i]?.path
}
onMounted(update)
onShow(update)
</script>
<template>
  <view class="student-nav" :class="{quiet:preferences.quiet}" aria-label="业务导航">
    <navigator v-for="(item,i) in links" :key="item.icon" :url="'/pages/'+item.path+'/index'+(item.query||'')"
      :open-type="i===2?'navigate':'redirect'" class="nav-item" :class="{active:active(i)}" :aria-current="active(i)?'page':undefined">
      <view class="nav-stack">
      <image v-if="i===2" :src="bee" class="bee-button" mode="aspectFit" />
      <image v-else class="line-icon" :src="'/static/v2/'+item.icon+'.svg'" mode="aspectFit" />
      <text>{{item.label}}</text>
      </view>
    </navigator>
  </view>
</template>
<style scoped>
.student-nav{position:fixed;z-index:30;inset:auto 0 0;margin:auto;max-width:522px;padding:7px 8px calc(7px + env(safe-area-inset-bottom));display:flex;background:rgba(255,255,253,.97);backdrop-filter:blur(18px);border-top:1px solid #e7e8e2;box-shadow:0 -6px 22px #19342b06}
.nav-item{flex:1;min-width:0;text-align:center}.nav-stack{display:flex;gap:5px;align-items:center;justify-content:flex-end;flex-direction:column;font-size:12px;color:#52635f;min-height:51px;white-space:nowrap}
.line-icon{box-sizing:content-box;width:22px;height:22px;padding:3px 12px;border-radius:15px}
.active{color:#103d36;font-weight:700}.active .line-icon{background:#ffda74}
.bee-button{width:52px;height:52px;background:#fff2cc;border:4px solid white;border-radius:50%;margin:-28px auto -4px}
.active .nav-stack { color:#103d36 }
@media (prefers-reduced-motion:no-preference) {
  .student-nav:not(.quiet) .nav-stack { transition:transform 140ms ease-out }
  .student-nav:not(.quiet) .nav-item:active .nav-stack { transform:scale(.93) }
  .student-nav:not(.quiet) .active .line-icon { animation:select-tab 210ms ease-out }
}
@keyframes select-tab { from { transform:translateY(3px); background:transparent } to { transform:none; background:#ffda74 } }
</style>
