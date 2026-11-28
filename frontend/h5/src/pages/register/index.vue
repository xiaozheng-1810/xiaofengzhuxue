<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { activeColleges, errorMessage, type DictionaryItem } from '@xiaofeng/api'
import { computed, reactive, ref } from 'vue'
import beeIcon from '../../../../shared/brand/bee-app-icon.png'
import { NativeActionButton, NativeTextInput } from '../../components/nativeControls'

const colleges = ref<DictionaryItem[]>([])
const pending = ref(true)
const error = ref('')
const form = reactive({ fullName: '', studentNo: '', collegeId: '' })
const selected = computed(() => colleges.value.find((college) => college.itemId === form.collegeId))
const cameraCheck = import.meta.env.DEV || import.meta.env.VITE_ENABLE_CAMERA_CHECK === 'true'
let requestSequence = 0

async function load() {
  const sequence = ++requestSequence
  pending.value = true
  error.value = ''
  try {
    const { data } = await activeColleges()
    if (sequence !== requestSequence) return
    colleges.value = data
    if (form.collegeId && !selected.value) form.collegeId = ''
  } catch (failure) {
    if (sequence !== requestSequence) return
    error.value = errorMessage(failure)
    colleges.value = []
  } finally {
    if (sequence === requestSequence) pending.value = false
  }
}

function openCameraCheck() {
  uni.navigateTo({ url: '/pages/camera/index' })
}

onShow(load)
</script>

<template>
  <view class="registration">
    <view class="mobile-header">
      <view class="mobile-brand">
        <img :src="beeIcon" class="brand-icon" width="34" height="34" alt="">
        <text>小蜂助学</text>
      </view>
      <h1>学生注册</h1>
    </view>

    <main class="registration-content">
      <view class="registration-card">
        <h2>在校信息</h2>
        <view class="field">
          <text class="field-label">姓名</text>
          <NativeTextInput id="student-name" v-model="form.fullName" class="field-input"
            aria-label="姓名" placeholder="请输入姓名" maxlength="80" />
        </view>
        <view class="field">
          <text class="field-label">学号</text>
          <NativeTextInput id="student-no" v-model="form.studentNo" class="field-input"
            aria-label="学号" placeholder="请输入学号" maxlength="64" />
        </view>
        <view class="field">
          <text id="college-label" class="field-label">学院</text>
          <select id="college-id" v-model="form.collegeId" name="collegeId" class="field-input"
            aria-labelledby="college-label" :disabled="pending || !colleges.length">
            <option value="" disabled>{{ pending ? '正在加载学院' : error ? '学院加载失败' : '请选择学院' }}</option>
            <option v-for="college in colleges" :key="college.itemId" :value="college.itemId">
              {{ college.name }}
            </option>
          </select>
          <view v-if="error" class="field-feedback" role="alert">
            <text>{{ error }}</text>
            <NativeActionButton class="text-button" @click="load">重试</NativeActionButton>
          </view>
          <text v-else-if="!pending && !colleges.length" class="field-feedback" role="status">暂无可选学院</text>
        </view>
        <p class="registration-note">当前可预览在校信息表单。注册提交通道将在资格认证功能上线后开放。</p>
      </view>
      <NativeActionButton v-if="cameraCheck" class="text-button camera-link" @click="openCameraCheck">
        相机验证
      </NativeActionButton>
    </main>
  </view>
</template>

<style scoped>
.registration { min-height: 100dvh; }
.mobile-header {
  background: #174740;
  color: #fbfcf9;
  padding: calc(18px + env(safe-area-inset-top)) max(20px, calc((100vw - 450px) / 2)) 23px;
}
.mobile-brand { display: flex; align-items: center; gap: 9px; font-weight: 700; }
.brand-icon {
  display: block;
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  box-shadow: 0 0 0 1px rgb(255 255 255 / 20%);
}
h1 { margin: 15px 0 0; font-size: 25px; line-height: 1.25; }
h2 { margin: 0 0 20px; font-size: 19px; }
.registration-content { max-width: 490px; margin: auto; padding: 18px 16px calc(24px + env(safe-area-inset-bottom)); }
.registration-card { padding: 20px; border: 1px solid #d5dfda; border-radius: 14px; background: #fff; }
.field { margin-bottom: 17px; min-width: 0; }
.field-label { display: block; margin-bottom: 6px; font-size: 14px; font-weight: 600; }
.field-input {
  display: block;
  box-sizing: border-box;
  width: 100%;
  height: 48px;
  padding: 0 11px;
  border: 1px solid #aebfba;
  border-radius: 8px;
  background: #fff;
  color: #173842;
  font: inherit;
}
select.field-input { padding-right: 8px; text-overflow: ellipsis; }
.field-input:disabled { color: #546b67; background: #f3f7f3; opacity: 1; }
.field-input:focus-visible, .text-button:focus-visible { outline: 2px solid #12655f; outline-offset: 2px; }
.field-feedback {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 7px;
  font-size: 13px;
  color: #546b67;
}
.registration-note { margin: 0; padding-top: 11px; border-top: 1px solid #d5dfda; color: #546b67; font-size: 13px; }
.text-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  margin: 0;
  padding: 0 8px;
  border: 0;
  background: transparent;
  color: #12655f;
  font-size: 14px;
  text-decoration: underline;
  cursor: pointer;
}
.camera-link { margin-top: 6px; }
</style>
