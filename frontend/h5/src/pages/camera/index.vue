<script setup lang="ts">
import { onHide, onUnload } from '@dcloudio/uni-app'
import { BrowserQRCodeReader, type IScannerControls } from '@zxing/browser'
import { onBeforeUnmount, ref } from 'vue'
import { NativeActionButton } from '../../components/nativeControls'

const enabled = import.meta.env.DEV || import.meta.env.VITE_ENABLE_CAMERA_CHECK === 'true'
const busy = ref(false)
const running = ref(false)
const result = ref('')
const error = ref('')
let readerControls: IScannerControls | undefined
let generation = 0
let preview: HTMLVideoElement | undefined

function stop() {
  generation++
  readerControls?.stop()
  readerControls = undefined
  const stream = preview?.srcObject
  if (stream instanceof MediaStream) stream.getTracks().forEach((track) => track.stop())
  if (preview) preview.srcObject = null
  busy.value = false
  running.value = false
}

async function start() {
  if (busy.value || running.value) return
  error.value = ''
  result.value = ''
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
        result.value = decoded.getText()
        stop()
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
}

onHide(stop)
onUnload(stop)
onBeforeUnmount(() => {
  stop()
  preview?.remove()
  preview = undefined
})
</script>

<template>
  <main class="camera-page">
    <h1>相机验证</h1>
    <template v-if="enabled">
      <p>开启相机，将测试二维码放入取景框。</p>
      <view id="camera-preview" class="camera-preview" />
      <view class="camera-actions">
        <NativeActionButton v-if="running || busy" class="camera-button" @click="stop">停止相机</NativeActionButton>
        <NativeActionButton v-else class="camera-button" @click="start">开启相机</NativeActionButton>
      </view>
      <p v-if="busy" role="status">等待相机权限</p>
      <p v-if="result" class="camera-result" role="status">已识别二维码 {{ result }}</p>
      <p v-if="error" class="camera-error" role="alert">{{ error }}</p>
    </template>
    <p v-else>当前环境未开放相机验证。</p>
  </main>
</template>

<style scoped>
.camera-page { max-width: 460px; margin: auto; padding: 17px 16px; }
h1 { margin: 0; font-size: 24px; }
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
</style>
