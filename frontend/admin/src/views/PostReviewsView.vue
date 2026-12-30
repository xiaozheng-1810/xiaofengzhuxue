<script setup lang="ts">
import { decidePost, getPostReview, getPostReviews, timeLabel, type PostReview } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElInput, ElOption,
  ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRequestFeedback } from '../useRequestFeedback'
import ReviewDrawer from '../components/ReviewDrawer.vue'

const { report } = useRequestFeedback()
const status = ref('PENDING')
const page = ref(1)
const total = ref(0)
const items = ref<PostReview[]>([])
const selected = ref<PostReview>()
const open = ref(false)
const loading = ref(false)
const detailLoading = ref(false)
const saving = ref(false)
const reason = ref('')
const priority = ref<boolean>()
const error = ref('')
const detailError = ref('')
const labels = { PENDING: '待审核', APPROVED: '已通过', RETURNED: '已退回' }
let sequence = 0
let detailSequence = 0

async function load() {
  const version = ++sequence
  loading.value = true
  error.value = ''
  try {
    const { data } = await getPostReviews({page:page.value,status:status.value})
    if (version !== sequence) return
    items.value = data.items
    total.value = data.total
  } catch (failure) { if (version === sequence) error.value = report(failure) }
  finally { if (version === sequence) loading.value = false }
}

async function detail(id: string) {
  const version = ++detailSequence
  selected.value = undefined
  reason.value = ''
  priority.value = undefined
  detailError.value = ''
  open.value = true
  detailLoading.value = true
  try {
    const { data } = await getPostReview(id)
    if (version === detailSequence) selected.value = data
  } catch (failure) { if (version === detailSequence) detailError.value = report(failure) }
  finally { if (version === detailSequence) detailLoading.value = false }
}

async function review(decision: 'APPROVE' | 'RETURN') {
  if (!selected.value || saving.value) return
  detailError.value = ''
  if (decision === 'APPROVE' && priority.value === undefined) {
    detailError.value = '请选择是否执行困难学生优先'
    return
  }
  if (decision === 'RETURN' && !reason.value.trim()) {
    detailError.value = '请填写退回原因'
    return
  }
  saving.value = true
  try {
    selected.value = (await decidePost(selected.value.reviewId,
      { decision, reason: reason.value.trim() || undefined, hardshipPriority: priority.value })).data
    await load()
  } catch (failure) { detailError.value = report(failure) }
  finally { saving.value = false }
}

onMounted(load)
</script>

<template>
  <section>
    <div class="page-heading"><h1>岗位审批</h1></div>
    <div class="content-panel">
      <div class="filters qualification-filters">
        <ElSelect v-model="status" placeholder="全部状态" aria-label="审批状态" clearable @change="page = 1; load()">
          <ElOption v-for="(label,value) in labels" :key="value" :value="value" :label="label" />
        </ElSelect>
      </div>
      <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton></div>
      <ElTable v-loading="loading" :data="items" empty-text="暂无岗位审批记录">
        <ElTableColumn label="岗位名称" min-width="170"><template #default="{row}">{{ row.proposed.title }}</template></ElTableColumn>
        <ElTableColumn label="送审类型" min-width="120"><template #default="{row}">{{ row.type === 'INITIAL' ? '首次送审' : '条件重审' }}</template></ElTableColumn>
        <ElTableColumn label="时间" min-width="160"><template #default="{row}">{{ timeLabel(row.submittedAt) }}</template></ElTableColumn>
        <ElTableColumn label="状态" width="100"><template #default="{row}"><ElTag>{{ labels[row.status as PostReview['status']] }}</ElTag></template></ElTableColumn>
        <ElTableColumn label="操作" width="100"><template #default="{row}"><ElButton link type="primary" @click="detail(row.reviewId)">查看送审</ElButton></template></ElTableColumn>
      </ElTable>
      <ElPagination class="pagination" :current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next"
        @current-change="(value: number) => { page = value; load() }" />
    </div>
    <ReviewDrawer v-model="open" title="岗位送审详情" size="min(600px, 96vw)" :saving="saving" :record="selected">
      <p v-if="detailLoading" role="status">正在读取送审资料</p>
      <ElAlert v-if="detailError" :title="detailError" type="error" :closable="false" class="form-error" />
      <template v-if="selected">
        <ElDescriptions :column="1" border>
          <ElDescriptionsItem label="名称">{{ selected.proposed.title }}</ElDescriptionsItem>
          <ElDescriptionsItem label="工作内容">{{ selected.proposed.description }}</ElDescriptionsItem>
          <ElDescriptionsItem label="报名资格">{{ selected.proposed.eligibility ?? '—' }}</ElDescriptionsItem>
          <ElDescriptionsItem label="时薪">{{ selected.proposed.hourlyRate }} 元/小时</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.proposed.subsidy" label="班次补贴">
            {{ selected.proposed.subsidy.amount }} 元 ·
            {{ selected.proposed.subsidy.condition === 'FULL_SHIFT' ? '完成整班' : selected.proposed.subsidy.condition === 'HAS_APPROVED_MINUTES'
              ? '有核定工时' : '达到 ' + selected.proposed.subsidy.thresholdMinutes + ' 分钟' }}
          </ElDescriptionsItem>
          <ElDescriptionsItem label="审核状态">{{ labels[selected.status] }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="selected.reason" label="审核意见">{{ selected.reason }}</ElDescriptionsItem>
        </ElDescriptions>
        <template v-if="selected.status === 'PENDING'">
          <div class="section-actions">
            <label for="hardship-choice">困难学生优先</label>
            <ElSelect id="hardship-choice" v-model="priority" placeholder="请选择">
              <ElOption :value="true" label="执行优先" /><ElOption :value="false" label="不执行优先" />
            </ElSelect>
          </div>
          <label for="post-review-note" class="form-label">审核意见（退回时必填）</label>
          <ElInput id="post-review-note" v-model="reason" type="textarea" maxlength="1000" />
          <div class="dialog-actions">
            <ElButton :disabled="saving" @click="review('RETURN')">退回修改</ElButton>
            <ElButton type="primary" :loading="saving" @click="review('APPROVE')">审批通过</ElButton>
          </div>
        </template>
      </template>
    </ReviewDrawer>
  </section>
</template>
