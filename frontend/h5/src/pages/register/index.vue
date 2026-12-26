<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import { activeColleges, activeUnitTypes, errorMessage, isDemoMode, myQualification, registerEmployer,
  registerStudent, resubmitQualification, type DictionaryItem, type Qualification, type QualificationType } from '@xiaofeng/api'
import { reactive, ref } from 'vue'
import beeIcon from '../../../../shared/brand/bee-app-icon.png'
import { NativeActionButton, NativeFileInput, NativeForm, NativeTextInput } from '../../components/nativeControls'

const type = ref<QualificationType>('STUDENT')
const previous = ref<Qualification>()
const revise = ref(false)
const options = ref<DictionaryItem[]>([])
const loading = ref(true)
const saving = ref(false)
const finished = ref(false)
const error = ref('')
const loadError = ref('')
const file = ref<File>()
const account = reactive({ username: '', password: '' })
const student = reactive({ fullName: '', studentNo: '', collegeId: '' })
const demo = isDemoMode()
if (demo) {
  Object.assign(account, { username:'student', password:'123456' })
  Object.assign(student, { fullName:'演示学生', studentNo:'DEMO001', collegeId:'demo-college' })
}
const employer = reactive({ unitName: '', unitTypeCode: '', contactName: '', contactPhone: '' })
const cameraCheck = import.meta.env.DEV || import.meta.env.VITE_ENABLE_CAMERA_CHECK === 'true'
let sequence = 0

async function loadOptions() {
  const current = ++sequence
  loading.value = true
  loadError.value = ''
  try {
    const response = type.value === 'STUDENT' ? await activeColleges() : await activeUnitTypes()
    if (current === sequence) options.value = response.data
  } catch (failure) {
    if (current === sequence) {
      options.value = []
      loadError.value = errorMessage(failure)
    }
  } finally {
    if (current === sequence) loading.value = false
  }
}

function selectType(value: QualificationType) {
  if (type.value === value || saving.value) return
  type.value = value
  file.value = undefined
  error.value = ''
  void loadOptions()
}

function employerProof(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
}

async function submit() {
  if (saving.value || (revise.value && !previous.value)) return
  error.value = ''
  const isStudent = type.value === 'STUDENT'
  const fields = isStudent ? student : employer
  if (Object.values(fields).some(value => !value.trim())
      || (!revise.value && (!account.username.trim() || !account.password))) {
    error.value = '请填写完整的申请资料'
    return
  }
  const merchant = !isStudent && employer.unitTypeCode === 'CAMPUS_MERCHANT'
  if (merchant && !file.value && !previous.value?.employer?.hasProof) {
    error.value = '请上传校内经营证明'
    return
  }
  const proof = merchant ? file.value : undefined
  saving.value = true
  try {
    if (revise.value) {
      await resubmitQualification({ ...fields }, proof)
      uni.redirectTo({ url: '/pages/qualification/index' })
    } else {
      if (isStudent) await registerStudent({ ...account, ...student })
      else await registerEmployer({ ...account, ...employer }, proof)
      account.password = ''
      finished.value = true
    }
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    saving.value = false
  }
}

async function initialize() {
  if (revise.value) {
    try {
      const { data } = await myQualification()
      if (data.status !== 'RETURNED') {
        uni.redirectTo({ url: '/pages/qualification/index' })
        return
      }
      previous.value = data
      type.value = data.type
      if (data.student) {
        const { fullName, studentNo, collegeId } = data.student
        Object.assign(student, { fullName, studentNo, collegeId })
      }
      if (data.employer) {
        const { unitName, unitTypeCode, contactName, contactPhone } = data.employer
        Object.assign(employer, { unitName, unitTypeCode, contactName, contactPhone })
      }
    } catch (failure) {
      error.value = errorMessage(failure)
      loading.value = false
      return
    }
  }
  await loadOptions()
}

onLoad((query) => {
  revise.value = query?.mode === 'resubmit'
  if (!demo && query?.type === 'employer') type.value = 'EMPLOYER'
  void initialize()
})
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header">
      <view class="mobile-brand">
        <img :src="beeIcon" class="mobile-icon" width="34" height="34" alt="">
        <text>小蜂助学</text>
      </view>
      <h1 class="mobile-title">{{ revise ? '补交资格资料' : type === 'STUDENT' ? '学生注册' : '用工单位入驻' }}</h1>
    </view>
    <main class="mobile-content">
      <view v-if="finished" class="mobile-card" role="status">
        <h2 class="mobile-card-title">申请已提交</h2>
        <p>{{ demo ? '选择学生演示账号登录，模拟审核通过或退回。' : '请登录查看审核进度。' }}</p>
        <navigator class="mobile-primary" url="/pages/login/index" open-type="redirect">前往登录</navigator>
      </view>
      <view v-else class="mobile-card">
        <p v-if="demo" class="mobile-hint">使用虚构资料演练在校认证，登录时选择学生演示账号。</p>
        <view v-if="!revise && !demo" class="mobile-switch" aria-label="注册身份">
          <NativeActionButton :class="{ selected: type === 'STUDENT' }" :aria-pressed="type === 'STUDENT'"
            @click="selectType('STUDENT')">学生</NativeActionButton>
          <NativeActionButton :class="{ selected: type === 'EMPLOYER' }" :aria-pressed="type === 'EMPLOYER'"
            @click="selectType('EMPLOYER')">用工单位</NativeActionButton>
        </view>
        <NativeForm v-if="!revise || previous" @submit.prevent="submit">
          <template v-if="!revise && !demo">
            <view class="mobile-field">
              <text>账号</text>
              <NativeTextInput v-model="account.username" aria-label="账号" class="mobile-input" maxlength="80"
                placeholder="请输入账号" autocomplete="username" />
            </view>
            <view class="mobile-field">
              <text>密码</text>
              <NativeTextInput v-model="account.password" aria-label="密码" class="mobile-input" type="password"
                maxlength="72" placeholder="请设置密码" autocomplete="new-password" />
            </view>
          </template>
          <template v-if="type === 'STUDENT'">
            <view class="mobile-field">
              <text>姓名</text>
              <NativeTextInput v-model="student.fullName" aria-label="姓名" class="mobile-input" maxlength="80" placeholder="请输入姓名" />
            </view>
            <view class="mobile-field">
              <text>学号</text>
              <NativeTextInput v-model="student.studentNo" aria-label="学号" class="mobile-input" maxlength="64" placeholder="请输入学号" />
            </view>
            <view class="mobile-field">
              <text>学院</text>
              <!-- #ifdef H5 -->
              <select v-model="student.collegeId" aria-label="学院" class="mobile-input" :disabled="loading || !options.length">
                <option value="" disabled>{{ loading ? '正在加载学院' : '请选择学院' }}</option>
                <option v-for="item in options" :key="item.itemId" :value="item.itemId">{{ item.name }}</option>
              </select>
              <!-- #endif -->
              <!-- #ifdef MP-WEIXIN -->
              <picker :range="options" range-key="name" :disabled="loading || !options.length"
                @change="student.collegeId = options[Number($event.detail.value)]?.itemId || ''">
                <view class="mobile-input">{{ options.find(item => item.itemId === student.collegeId)?.name || '请选择学院' }}</view>
              </picker>
              <!-- #endif -->
            </view>
          </template>
          <template v-else>
            <view class="mobile-field">
              <text>单位名称</text>
              <NativeTextInput v-model="employer.unitName" aria-label="单位名称" class="mobile-input" maxlength="160" />
            </view>
            <view class="mobile-field">
              <text>单位类型</text>
              <!-- #ifdef H5 -->
              <select v-model="employer.unitTypeCode" aria-label="单位类型" class="mobile-input" :disabled="loading || !options.length">
                <option value="" disabled>{{ loading ? '正在加载类型' : '请选择单位类型' }}</option>
                <option v-for="item in options" :key="item.itemId" :value="item.code">{{ item.name }}</option>
              </select>
              <!-- #endif -->
              <!-- #ifdef MP-WEIXIN -->
              <picker :range="options" range-key="name" :disabled="loading || !options.length"
                @change="employer.unitTypeCode = options[Number($event.detail.value)]?.code || ''">
                <view class="mobile-input">{{ options.find(item => item.code === employer.unitTypeCode)?.name || '请选择单位类型' }}</view>
              </picker>
              <!-- #endif -->
            </view>
            <view class="mobile-field">
              <text>经办人姓名</text>
              <NativeTextInput v-model="employer.contactName" aria-label="经办人姓名" class="mobile-input" maxlength="80" />
            </view>
            <view class="mobile-field">
              <text>联系方式</text>
              <NativeTextInput v-model="employer.contactPhone" aria-label="联系方式" class="mobile-input" maxlength="80" type="tel" />
            </view>
            <view v-if="employer.unitTypeCode === 'CAMPUS_MERCHANT'" class="mobile-field">
              <text>校内经营证明</text>
              <NativeFileInput aria-label="校内经营证明" accept="application/pdf,image/jpeg,image/png" @change="employerProof" />
              <p class="mobile-hint">{{ previous?.employer?.hasProof ? '可以沿用原证明，或上传替换文件。' : '支持 PDF、JPEG、PNG，最大 10MB。' }}</p>
            </view>
          </template>
          <p v-if="loadError" class="mobile-error" role="alert">{{ loadError }}</p>
          <NativeActionButton v-if="loadError" class="mobile-link" @click="loadOptions">重试</NativeActionButton>
          <p v-else-if="!loading && !options.length" class="mobile-hint" role="status">暂无可选项</p>
          <NativeActionButton class="mobile-primary" type="submit" :disabled="saving || loading || !options.length">
            {{ saving ? '正在提交' : revise ? '补交资料' : '提交申请' }}
          </NativeActionButton>
        </NativeForm>
        <p v-else-if="loading" role="status">正在读取资格申请</p>
        <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
        <navigator class="mobile-link" :url="revise ? '/pages/qualification/index' : '/pages/login/index'" open-type="redirect">
          {{ revise ? '返回审核进度' : '返回登录' }}
        </navigator>
      </view>
      <navigator v-if="cameraCheck && !revise" class="mobile-link" url="/pages/camera/index">相机验证</navigator>
    </main>
  </view>
</template>
