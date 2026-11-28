<script setup lang="ts">
import { ApiError, type DictionaryItem } from '@xiaofeng/api'
import {
  ElAlert, ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElMessageBox,
  ElOption, ElPagination, ElSelect, ElTable, ElTableColumn, ElTag, vLoading,
} from 'element-plus'
import { onMounted, reactive, ref } from 'vue'
import { createCollege, listColleges, updateCollege, type CollegeFilters } from '../api/dictionaries'
import { useSession } from '../session'
import { useRequestFeedback } from '../useRequestFeedback'

const session = useSession()
const { report } = useRequestFeedback()
const filters = reactive<CollegeFilters>({ page: 1, pageSize: 20, keyword: '', active: undefined })
const draft = reactive({ keyword: '', status: 'all' })
const items = ref<DictionaryItem[]>([])
const total = ref(0)
const pending = ref(true)
const loadError = ref('')
let requestSequence = 0

const dialog = ref(false)
const editing = ref<DictionaryItem>()
const form = reactive({ code: '', name: '' })
const fieldErrors = reactive({ code: '', name: '' })
const submitError = ref('')
const saving = ref(false)
const changing = ref<string>()
const notice = ref<{ message: string; traceId: string }>()

async function load() {
  const sequence = ++requestSequence
  pending.value = true
  loadError.value = ''
  try {
    const { data } = await listColleges({ ...filters })
    if (sequence !== requestSequence) return
    items.value = data.items
    total.value = data.total
  } catch (error) {
    if (sequence !== requestSequence) return
    items.value = []
    total.value = 0
    loadError.value = report(error)
  } finally {
    if (sequence === requestSequence) pending.value = false
  }
}

function applyFilters() {
  filters.keyword = draft.keyword.trim()
  filters.active = draft.status === 'all' ? undefined : draft.status === 'active'
  filters.page = 1
  void load()
}

function setPageSize(size: number) {
  filters.page = 1
  filters.pageSize = size
  void load()
}

function openEditor(item?: DictionaryItem) {
  editing.value = item
  form.code = item?.code ?? ''
  form.name = item?.name ?? ''
  fieldErrors.code = ''
  fieldErrors.name = ''
  submitError.value = ''
  dialog.value = true
}

async function save() {
  if (saving.value) return
  fieldErrors.code = form.code.trim() ? '' : '请输入学院编码'
  fieldErrors.name = form.name.trim() ? '' : '请输入学院名称'
  submitError.value = ''
  if (fieldErrors.code || fieldErrors.name) return
  saving.value = true
  try {
    const result = editing.value
      ? await updateCollege(editing.value.itemId, { name: form.name.trim() })
      : await createCollege(form.code.trim(), form.name.trim())
    notice.value = { message: editing.value ? '学院名称已更新' : '学院已新增', traceId: result.traceId }
    dialog.value = false
    await load()
  } catch (error) {
    if (error instanceof ApiError) {
      for (const issue of error.fields) {
        if (issue.field === 'code' || issue.field === 'name') fieldErrors[issue.field] = issue.message
      }
      if (error.code === 'ALREADY_EXISTS') fieldErrors.code = error.message
    }
    submitError.value = report(error)
  } finally {
    saving.value = false
  }
}

async function toggle(item: DictionaryItem) {
  if (changing.value) return
  const action = item.active ? '停用' : '启用'
  changing.value = item.itemId
  try {
    await ElMessageBox.confirm(
      item.active ? '停用后，学生注册时将无法选择该学院。' : '启用后，学生注册时可以选择该学院。',
      action + '学院 · ' + item.name,
      { confirmButtonText: action + '学院', cancelButtonText: '取消', type: 'warning' },
    )
    const result = await updateCollege(item.itemId, { active: !item.active })
    notice.value = { message: '学院已' + action, traceId: result.traceId }
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      notice.value = undefined
      loadError.value = report(error)
    }
  } finally {
    changing.value = undefined
  }
}

onMounted(load)
</script>

<template>
  <section aria-labelledby="colleges-title">
    <div class="page-heading">
      <div>
        <p class="section-label">基础数据</p>
        <h1 id="colleges-title">学院</h1>
      </div>
      <ElButton v-if="session.can('dictionary.write')" type="primary" @click="openEditor()">新增学院</ElButton>
    </div>

    <div v-if="notice" class="success-notice" role="status">
      <span>{{ notice.message }}</span>
      <RouterLink v-if="session.can('audit.read')" :to="{ path: '/audit-logs', query: { traceId: notice.traceId } }">
        查看操作日志
      </RouterLink>
    </div>

    <div class="content-panel">
      <ElForm class="filters" @submit.prevent="applyFilters">
        <ElFormItem label="关键词" for="college-keyword">
          <ElInput id="college-keyword" v-model="draft.keyword" placeholder="学院名称或编码" maxlength="100" clearable />
        </ElFormItem>
        <ElFormItem label="状态" for="college-status">
          <ElSelect id="college-status" v-model="draft.status">
            <ElOption label="全部" value="all" />
            <ElOption label="启用" value="active" />
            <ElOption label="停用" value="disabled" />
          </ElSelect>
        </ElFormItem>
        <ElButton type="primary" native-type="submit">查询</ElButton>
      </ElForm>

      <div v-if="loadError" class="error-row">
        <ElAlert :title="loadError" type="error" show-icon :closable="false" />
        <ElButton plain :loading="pending" @click="load">重试</ElButton>
      </div>

      <ElTable v-loading="pending" :data="items" row-key="itemId" empty-text="暂无匹配的学院">
        <ElTableColumn prop="code" label="学院编码" min-width="150" show-overflow-tooltip />
        <ElTableColumn prop="name" label="学院名称" min-width="220" show-overflow-tooltip />
        <ElTableColumn label="状态" width="100">
          <template #default="{ row }">
            <ElTag :type="row.active ? 'success' : 'info'" effect="light">{{ row.active ? '启用' : '停用' }}</ElTag>
          </template>
        </ElTableColumn>
        <ElTableColumn v-if="session.can('dictionary.write')" label="操作" width="160">
          <template #default="{ row }">
            <ElButton type="primary" link @click="openEditor(row)">改名</ElButton>
            <ElButton :type="row.active ? 'danger' : 'primary'" link :loading="changing === row.itemId"
              :disabled="!!changing && changing !== row.itemId" @click="toggle(row)">
              {{ row.active ? '停用' : '启用' }}
            </ElButton>
          </template>
        </ElTableColumn>
      </ElTable>

      <ElPagination class="pagination" :current-page="filters.page" :page-size="filters.pageSize"
        :page-sizes="[10, 20, 50, 100]" :total="total" layout="total, sizes, prev, pager, next"
        @size-change="setPageSize" @current-change="(page: number) => { filters.page = page; load() }" />
    </div>

    <ElDialog v-model="dialog" :title="editing ? '修改学院名称' : '新增学院'" width="min(460px, 90vw)"
      :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving">
      <ElForm label-position="top" @submit.prevent="save">
        <ElFormItem label="学院编码" for="editor-code" :error="fieldErrors.code" required>
          <ElInput id="editor-code" v-model="form.code" maxlength="64" :disabled="!!editing || saving" />
        </ElFormItem>
        <ElFormItem label="学院名称" for="editor-name" :error="fieldErrors.name" required>
          <ElInput id="editor-name" v-model="form.name" maxlength="100" :disabled="saving" />
        </ElFormItem>
        <ElAlert v-if="submitError" class="form-error" :title="submitError" type="error" :closable="false" show-icon />
        <div class="dialog-actions">
          <ElButton :disabled="saving" @click="dialog = false">取消</ElButton>
          <ElButton type="primary" native-type="submit" :loading="saving">{{ editing ? '保存修改' : '新增学院' }}</ElButton>
        </div>
      </ElForm>
    </ElDialog>
  </section>
</template>
