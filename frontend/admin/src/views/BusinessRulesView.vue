<script setup lang="ts">
import { getRules, saveAppealPeriod, saveLimit, saveRates, type BusinessRules, type Rate } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput, ElInputNumber, ElTable, ElTableColumn } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRequestFeedback } from '../useRequestFeedback'

const { report } = useRequestFeedback()
const rules = ref<BusinessRules>()
const rates = ref<Rate[]>([])
const limit = ref<number>()
const days = ref<number>()
const busy = ref(false)
const error = ref('')
const success = ref('')

function update(value: BusinessRules) {
  rules.value = value
  rates.value = value.hourlyRateTiers.map(rate => ({ ...rate }))
  limit.value = value.nextMonthlyHourLimit?.limitMinutes ?? value.monthlyHourLimit?.limitMinutes
  days.value = value.defaultAppealPeriodDays
}

async function load() {
  error.value = ''
  busy.value = true
  try { update((await getRules()).data) } catch (failure) { error.value = report(failure) }
  finally { busy.value = false }
}

async function save(kind: 'limit' | 'period' | 'rates') {
  if (busy.value) return
  success.value = ''
  error.value = ''
  busy.value = true
  try {
    if (kind === 'limit' && !limit.value) throw new Error('请填写月工时上限')
    if (kind === 'period' && !days.value) throw new Error('请填写公示天数')
    const result = kind === 'limit' && limit.value ? await saveLimit(limit.value)
      : kind === 'period' && days.value ? await saveAppealPeriod(days.value) : await saveRates(rates.value)
    update(result.data)
    success.value = '业务规则已保存'
  } catch (failure) {
    error.value = report(failure)
  } finally { busy.value = false }
}

onMounted(load)
</script>

<template>
  <section>
    <div class="page-heading"><h1>业务规则</h1></div>
    <div class="content-panel">
      <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">刷新</ElButton></div>
      <div v-if="success" class="success-notice" role="status">{{ success }}</div>
      <template v-if="rules">
        <h2>月工时上限</h2>
        <p v-if="rules.monthlyHourLimit">当前适用 {{ rules.monthlyHourLimit.limitMinutes }} 分钟，生效月份 {{ rules.monthlyHourLimit.effectiveMonth }}。</p>
        <p v-else>当前月份尚未配置上限。</p>
        <p v-if="rules.nextMonthlyHourLimit">{{ rules.nextMonthlyHourLimit.effectiveMonth }} 起适用 {{ rules.nextMonthlyHourLimit.limitMinutes }} 分钟。</p>
        <ElForm @submit.prevent="save('limit')">
          <ElFormItem label="上限（分钟）" for="hour-limit">
            <ElInputNumber id="hour-limit" v-model="limit" :min="1" :max="2147483647" :step="60" :precision="0" />
          </ElFormItem>
          <ElButton type="primary" native-type="submit" :loading="busy">保存上限</ElButton>
        </ElForm>
        <h2>时薪档位</h2>
        <ElTable :data="rates" empty-text="暂无时薪档位">
          <ElTableColumn label="编码" min-width="110"><template #default="{ row }"><ElInput v-model="row.code" aria-label="档位编码" maxlength="64" /></template></ElTableColumn>
          <ElTableColumn label="名称" min-width="170"><template #default="{ row }"><ElInput v-model="row.label" aria-label="档位名称" maxlength="80" /></template></ElTableColumn>
          <ElTableColumn label="时薪（元）" min-width="120"><template #default="{ row }"><ElInput v-model="row.hourlyRate" aria-label="时薪（元）" placeholder="20.00" /></template></ElTableColumn>
          <ElTableColumn label="操作" width="82"><template #default="{ $index }"><ElButton link type="danger" @click="rates.splice($index, 1)">移除</ElButton></template></ElTableColumn>
        </ElTable>
        <div class="section-actions">
          <ElButton @click="rates.push({ code: '', label: '', hourlyRate: '' })">新增档位</ElButton>
          <ElButton type="primary" :loading="busy" @click="save('rates')">保存档位</ElButton>
        </div>
        <h2>默认公示期</h2>
        <ElForm @submit.prevent="save('period')">
          <ElFormItem label="公示天数" for="appeal-days"><ElInputNumber id="appeal-days" v-model="days" :min="1" :precision="0" /></ElFormItem>
          <ElButton type="primary" native-type="submit" :loading="busy">保存公示期</ElButton>
        </ElForm>
      </template>
      <p v-else-if="busy" role="status">正在读取业务规则</p>
    </div>
  </section>
</template>
