<script setup lang="ts">
import { onHide, onLoad, onUnload } from '@dcloudio/uni-app'
// #ifdef H5
import { BrowserQRCodeReader, type IScannerControls } from '@zxing/browser'
// #endif
import { errorMessage, isDemoMode, request } from '@xiaofeng/api'
import { findMatches, punch, type Action, type Candidate } from '@xiaofeng/api/attendance'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { onBeforeUnmount, ref } from 'vue'
import { NativeActionButton } from '../../components/nativeControls'

const enabled = import.meta.env.DEV || import.meta.env.VITE_ENABLE_CAMERA_CHECK === 'true'
const attendance = ref(false)
const demo = isDemoMode()
const action = ref<Action>('CHECK_IN')
const qrToken = ref('')
const candidates = ref<Candidate[]>([])
const selectedId = ref('')
const sending = ref(false)
const matchBusy = ref(false)
const submitted = ref<{ qrToken: string; action: Action; assignmentId: string; requestId: string }>()
const busy = ref(false)
const running = ref(false)
const result = ref('')
const error = ref('')
// #ifdef H5
let readerControls: IScannerControls | undefined
// #endif
let generation = 0
// #ifdef H5
let preview: HTMLVideoElement | undefined
// #endif

function stop() {
  generation++
  // #ifdef H5
  readerControls?.stop()
  readerControls = undefined
  const stream = preview?.srcObject
  if (stream instanceof MediaStream) stream.getTracks().forEach((track) => track.stop())
  if (preview) preview.srcObject = null
  // #endif
  busy.value = false
  running.value = false
}

async function start() {
  if (busy.value || running.value) return
  error.value = ''
  result.value = ''
  qrToken.value = ''
  selectedId.value = ''
  candidates.value = []
  submitted.value = undefined
  if (isDemoMode()) {
    if (attendance.value) {
      qrToken.value = 'LOCAL-DEMO-LOCATION'
      await match()
    } else result.value = 'LOCAL-DEMO-LOCATION'
    return
  }
  // #ifdef MP-WEIXIN
  if ((globalThis as typeof globalThis & { wx?: unknown }).wx) {
  busy.value = true
  uni.scanCode({
    onlyFromCamera: true,
    scanType: ['qrCode'],
    success(scan) {
      if (attendance.value) {
        qrToken.value = scan.result
        void match()
      } else result.value = scan.result
    },
    fail(failure) {
      error.value = failure.errMsg.includes('cancel') ? '已取消扫码' : '无法扫码，请检查相机权限后重试'
    },
    complete() { busy.value = false },
  })
  return
  }
  // #endif
  // #ifdef H5
  if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
    error.value = '请从可信 HTTPS 地址打开此页面后重试'
    return
  }
  if (!preview) {
    const host = document.getElementById('camera-preview')
    if (!host) return
    preview = document.createElement('video')
    preview.playsInline = true
    preview.autoplay = true
    preview.muted = true
    preview.setAttribute('aria-label', '相机取景框')
    host.append(preview)
  }
  const video = preview

  const current = ++generation
  busy.value = true
  let stream: MediaStream | undefined
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: { facingMode: { ideal: 'environment' } },
    })
    if (current !== generation) {
      stream.getTracks().forEach((track) => track.stop())
      return
    }
    const reader = new BrowserQRCodeReader()
    const controls = await reader.decodeFromStream(stream, video, (decoded) => {
      if (decoded && current === generation) {
        const value = decoded.getText()
        stop()
        if (attendance.value) {
          qrToken.value = value
          void match()
        } else {
          result.value = value
        }
      }
    })
    if (current !== generation) {
      controls.stop()
      return
    }
    readerControls = controls
    running.value = true
  } catch (failure) {
    stream?.getTracks().forEach((track) => track.stop())
    if (current === generation) {
      stop()
      const denied = failure instanceof DOMException && failure.name === 'NotAllowedError'
      error.value = denied ? '相机权限未开启，请在浏览器中允许相机访问' : '无法启动相机，请检查设备后重试'
    }
  } finally {
    if (current === generation) busy.value = false
  }
  // #endif
}

async function match() {
  if (!qrToken.value || matchBusy.value) return
  matchBusy.value = true
  error.value = ''
  try {
    candidates.value = (await findMatches(qrToken.value, action.value)).data.candidates
    selectedId.value = candidates.value.length === 1 ? candidates.value[0]!.assignmentId : ''
    if (!candidates.value.length) error.value = '当前没有可打卡的排班'
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    matchBusy.value = false
  }
}

async function missCheckout() {
  if (!demo || sending.value) return
  sending.value = true
  try {
    await request('/demo/missed-checkout', { method:'POST' })
    uni.redirectTo({url:'/pages/attendance/index'})
  } catch (failure) { error.value = errorMessage(failure) }
  finally { sending.value = false }
}

async function submit() {
  if (!selectedId.value || sending.value) return
  const requestId = () => {
    // Request IDs identify retries; they are not credentials.
    if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID()
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (character) => {
      const random = Math.floor(Math.random() * 16)
      return (character === 'x' ? random : (random & 3) | 8).toString(16)
    })
  }
  const request = submitted.value ?? {
    qrToken: qrToken.value, action: action.value, assignmentId: selectedId.value, requestId: requestId(),
  }
  submitted.value = request
  sending.value = true
  error.value = ''
  try {
    const { data } = await punch(request)
    result.value = (data.action === 'CHECK_IN' ? '签到成功' : '签退成功') + ' · ' + timeLabel(data.recordedAt)
    candidates.value = []
    selectedId.value = ''
    qrToken.value = ''
    submitted.value = undefined
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    sending.value = false
  }
}

onLoad(query => { attendance.value = query?.mode === 'attendance' })

onHide(stop)
onUnload(stop)
onBeforeUnmount(() => {
  stop()
  // #ifdef H5
  preview?.remove()
  preview = undefined
  // #endif
})
</script>

<template>
  <main class="camera-page">
    <h1 class="mobile-title">{{ attendance ? '扫码考勤' : '相机验证' }}</h1>
    <template v-if="enabled || attendance">
      <view v-if="attendance" class="mobile-switch" aria-label="考勤动作">
        <NativeActionButton :class="{ selected: action === 'CHECK_IN' }" :disabled="busy || running || matchBusy || !!qrToken || sending"
          :aria-pressed="action === 'CHECK_IN'" @click="action = 'CHECK_IN'">签到</NativeActionButton>
        <NativeActionButton :class="{ selected: action === 'CHECK_OUT' }" :disabled="busy || running || matchBusy || !!qrToken || sending"
          :aria-pressed="action === 'CHECK_OUT'" @click="action = 'CHECK_OUT'">签退</NativeActionButton>
      </view>
      <p>{{ demo ? '模拟图书馆地点码。录用后依次签到、签退，生成 180 分钟演示工时。' : attendance ? '选择签到或签退，再扫描工作地点二维码。' : '开启相机，将测试二维码放入取景框。' }}</p>
      <!-- #ifdef H5 -->
      <view v-if="!demo" id="camera-preview" class="camera-preview" />
      <!-- #endif -->
      <view class="camera-actions">
        <NativeActionButton v-if="running || busy" class="camera-button" @click="stop">停止相机</NativeActionButton>
        <NativeActionButton v-else class="camera-button" :disabled="sending || matchBusy" @click="start">{{ demo ? '模拟扫码' : qrToken ? '重新扫码' : '开启相机' }}</NativeActionButton>
      </view>
      <p v-if="busy" role="status">等待相机权限</p>
      <NativeActionButton v-if="demo && attendance" class="mobile-link" :disabled="sending" @click="missCheckout">签到后模拟漏签退并补报</NativeActionButton>
      <p v-if="matchBusy" role="status">正在匹配排班</p>
      <view v-if="attendance && candidates.length" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">选择班次</h2>
        <label v-for="item in candidates" :key="item.assignmentId" class="camera-candidate">
          <radio :checked="selectedId === item.assignmentId"
            :disabled="!!submitted" @click="selectedId = item.assignmentId" />
          <span>{{ item.postTitle }} · {{ item.locationName }} · {{ timeLabel(item.startAt) }}</span>
        </label>
        <NativeActionButton class="mobile-primary" :disabled="!selectedId || sending" @click="submit">
          {{ sending ? '正在提交' : submitted ? '重试打卡' : action === 'CHECK_IN' ? '确认签到' : '确认签退' }}
        </NativeActionButton>
      </view>
      <p v-if="result" class="camera-result" role="status">{{ attendance ? result : '已识别二维码 ' + result }}</p>
      <p v-if="error" class="camera-error" role="alert">{{ error }}</p>
    </template>
    <p v-else>当前环境未开放相机验证。</p>
  </main>
</template>

<style scoped>
.camera-page { max-width: 460px; margin: auto; padding: 17px 16px; }
.mobile-title { margin: 0; font-size: 24px; }
p { color: #405954; overflow-wrap: anywhere; }
.camera-preview {
  display: block;
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: 12px;
  background: #173842;
  overflow: hidden;
}
.camera-preview :deep(video) {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.camera-actions { margin-top: 15px; }
.camera-button {
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 100%;
  min-height: 44px;
  padding: 8px 12px;
  border: 0;
  border-radius: 8px;
  background: #12655f;
  color: #fff;
  font-size: 16px;
  font-weight: 600;
  cursor: pointer;
}
.camera-button:focus-visible { outline: 2px solid #12655f; outline-offset: 3px; }
.camera-result { color: #12655f; }
.camera-error { color: #a72525; }
.camera-candidate { display: flex; align-items: start; gap: 8px; margin-bottom: 12px; }
</style>
