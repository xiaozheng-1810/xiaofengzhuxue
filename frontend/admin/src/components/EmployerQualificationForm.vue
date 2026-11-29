<script setup lang="ts">
import { activeUnitTypes, errorMessage, registerEmployer, resubmitQualification,
  type DictionaryItem, type EmployerForm, type Qualification } from '@xiaofeng/api'
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput, ElOption, ElSelect } from 'element-plus'
import { onMounted, reactive, ref } from 'vue'

const props = defineProps<{ previous?: Qualification }>()
const emit = defineEmits<{ saved: [application: Qualification] }>()
const previous = props.previous?.employer
const form = reactive<EmployerForm>({
  unitName: previous?.unitName ?? '', unitTypeCode: previous?.unitTypeCode ?? '',
  contactName: previous?.contactName ?? '', contactPhone: previous?.contactPhone ?? '',
})
const account = reactive({ username: '', password: '' })
const types = ref<DictionaryItem[]>([])
const file = ref<File>()
const loading = ref(true)
const saving = ref(false)
const loadError = ref('')
const error = ref('')

async function loadTypes() {
  loading.value = true
  loadError.value = ''
  try {
    types.value = (await activeUnitTypes()).data
  } catch (failure) {
    loadError.value = errorMessage(failure)
  } finally {
    loading.value = false
  }
}

function chooseFile(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
}

async function submit() {
  if (saving.value) return
  error.value = ''
  if (Object.values(form).some((value) => !value.trim())
      || (!props.previous && (!account.username.trim() || !account.password))) {
    error.value = '请填写完整的入驻资料'
    return
  }
  const merchant = form.unitTypeCode === 'CAMPUS_MERCHANT'
  if (merchant && !file.value && !previous?.hasProof) {
    error.value = '请上传校内经营证明'
    return
  }
  saving.value = true
  try {
    const proof = merchant ? file.value : undefined
    const result = props.previous
      ? await resubmitQualification({ ...form }, proof)
      : await registerEmployer({ ...form, ...account }, proof)
    emit('saved', result.data)
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    saving.value = false
  }
}

onMounted(loadTypes)
</script>

<template>
  <ElAlert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon />
  <ElButton v-if="loadError" class="qualification-retry" @click="loadTypes">重新加载单位类型</ElButton>
  <ElForm label-position="top" @submit.prevent="submit">
    <template v-if="!previous">
      <ElFormItem label="账号" for="unit-account" required>
        <ElInput id="unit-account" v-model="account.username" maxlength="80" autocomplete="username" />
      </ElFormItem>
      <ElFormItem label="密码" for="unit-password" required>
        <ElInput id="unit-password" v-model="account.password" type="password" maxlength="72" autocomplete="new-password" />
      </ElFormItem>
    </template>
    <ElFormItem label="单位名称" for="unit-name" required>
      <ElInput id="unit-name" v-model="form.unitName" maxlength="160" />
    </ElFormItem>
    <ElFormItem label="单位类型" for="unit-type" required>
      <ElSelect id="unit-type" v-model="form.unitTypeCode" :loading="loading" class="full-width">
        <ElOption v-for="type in types" :key="type.itemId" :value="type.code" :label="type.name" />
      </ElSelect>
    </ElFormItem>
    <ElFormItem label="经办人姓名" for="unit-contact" required>
      <ElInput id="unit-contact" v-model="form.contactName" maxlength="80" />
    </ElFormItem>
    <ElFormItem label="联系方式" for="unit-phone" required>
      <ElInput id="unit-phone" v-model="form.contactPhone" maxlength="80" />
    </ElFormItem>
    <ElFormItem v-if="form.unitTypeCode === 'CAMPUS_MERCHANT'" label="校内经营证明" for="unit-proof" required>
      <input id="unit-proof" type="file" accept="application/pdf,image/jpeg,image/png" @change="chooseFile">
      <p class="form-hint">{{ previous?.hasProof ? '可以沿用原证明，或上传替换文件。' : '支持 PDF、JPEG、PNG，最大 10MB。' }}</p>
    </ElFormItem>
    <ElAlert v-if="error" :title="error" type="error" :closable="false" show-icon class="form-error" />
    <ElButton type="primary" native-type="submit" :loading="saving" :disabled="loading || !types.length">
      {{ previous ? '补交资料' : '提交入驻申请' }}
    </ElButton>
  </ElForm>
</template>
