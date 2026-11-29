<script setup lang="ts">
import { addDictionary, addLocation, adminDictionary, adminLocations, updateDictionary, updateLocation,
  type LocationItem } from '@xiaofeng/api/recruitment'
import type { DictionaryItem } from '@xiaofeng/api'
import { ElAlert, ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElMessageBox,
  ElPagination, ElSegmented, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { onMounted, reactive, ref } from 'vue'
import { useSession } from '../session'
import { useRequestFeedback } from '../useRequestFeedback'

type Group = 'locations' | 'post-categories' | 'unit-types'
type Item = DictionaryItem & Partial<Pick<LocationItem, 'address'>>
const session = useSession()
const { report } = useRequestFeedback()
const group = ref<Group>('locations')
const groups: { label: string; value: Group }[] = [
  { label: '工作地点', value: 'locations' },
  { label: '岗位类别', value: 'post-categories' },
  { label: '单位类型', value: 'unit-types' },
]
const items = ref<Item[]>([])
const page = ref(1)
const total = ref(0)
const loading = ref(false)
const error = ref('')
const saving = ref(false)
const open = ref(false)
const editing = ref<Item>()
const form = reactive({ code: '', name: '', address: '' })
const formError = ref('')
let sequence = 0

async function load() {
  const current = ++sequence
  loading.value = true
  error.value = ''
  try {
    const result = group.value === 'locations' ? await adminLocations({ page: page.value })
      : await adminDictionary(group.value, { page: page.value })
    if (current === sequence) {
      items.value = result.data.items
      total.value = result.data.total
    }
  } catch (failure) {
    if (current === sequence) {
      items.value = []
      total.value = 0
      error.value = report(failure)
    }
  } finally {
    if (current === sequence) loading.value = false
  }
}

function switchGroup() { page.value = 1; void load() }

function show(item?: Item) {
  editing.value = item
  form.code = item?.code ?? ''
  form.name = item?.name ?? ''
  form.address = item?.address ?? ''
  formError.value = ''
  open.value = true
}

async function save() {
  if (saving.value) return
  const code = form.code.trim()
  const name = form.name.trim()
  const address = form.address.trim()
  if (!code || !name || (group.value === 'locations' && !address)) {
    formError.value = '请填写完整的基础资料'
    return
  }
  formError.value = ''
  saving.value = true
  try {
    const target = editing.value
    if (group.value === 'locations') {
      if (target) await updateLocation(target.itemId, { name, address })
      else await addLocation({ code, name, address })
    } else if (target) {
      await updateDictionary(group.value, target.itemId, { name })
    } else {
      await addDictionary(group.value, { code, name })
    }
    open.value = false
    await load()
  } catch (failure) {
    formError.value = report(failure)
  } finally {
    saving.value = false
  }
}

async function toggle(item: Item) {
  const active = !item.active
  try {
    await ElMessageBox.confirm('确认' + (active ? '启用' : '停用') + '「' + item.name + '」？', '确认状态变更')
    if (group.value === 'locations') await updateLocation(item.itemId, { active })
    else await updateDictionary(group.value, item.itemId, { active })
    await load()
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close') error.value = report(failure)
  }
}

onMounted(load)
</script>

<template>
  <section>
    <div class="page-heading">
      <h1>招聘基础资料</h1>
      <ElButton v-if="session.can('dictionary.write') && group !== 'unit-types'" type="primary" @click="show()">新增条目</ElButton>
    </div>
    <div class="content-panel">
      <ElSegmented v-model="group" :options="groups" aria-label="基础资料分组" @change="switchGroup" />
      <div v-if="error" class="error-row"><ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton></div>
      <ElTable v-loading="loading" :data="items" empty-text="暂无条目" class="spaced-table">
        <ElTableColumn label="编码" prop="code" min-width="126" />
        <ElTableColumn label="名称" prop="name" min-width="160" />
        <ElTableColumn v-if="group === 'locations'" label="地址" prop="address" min-width="220" />
        <ElTableColumn label="状态" width="90">
          <template #default="{ row }"><ElTag :type="row.active ? 'success' : 'info'">{{ row.active ? '启用' : '停用' }}</ElTag></template>
        </ElTableColumn>
        <ElTableColumn v-if="session.can('dictionary.write')" label="操作" width="140">
          <template #default="{ row }">
            <ElButton link type="primary" @click="show(row)">编辑</ElButton>
            <ElButton link :type="row.active ? 'danger' : 'primary'" @click="toggle(row)">{{ row.active ? '停用' : '启用' }}</ElButton>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElPagination class="pagination" :current-page="page" :page-size="20" :total="total"
        layout="total, prev, pager, next" @current-change="(value: number) => { page = value; load() }" />
    </div>
    <ElDialog v-model="open" :title="editing ? '编辑条目' : '新增条目'" width="min(480px, 90vw)">
      <ElForm label-position="top" @submit.prevent="save">
        <ElFormItem label="编码" for="reference-code"><ElInput id="reference-code" v-model="form.code" maxlength="64" :disabled="!!editing" /></ElFormItem>
        <ElFormItem label="名称" for="reference-name"><ElInput id="reference-name" v-model="form.name" :maxlength="group === 'locations' ? 120 : 100" /></ElFormItem>
        <ElFormItem v-if="group === 'locations'" label="地址" for="reference-address">
          <ElInput id="reference-address" v-model="form.address" maxlength="240" />
        </ElFormItem>
        <ElAlert v-if="formError" :title="formError" type="error" :closable="false" class="form-error" />
        <ElButton type="primary" native-type="submit" :loading="saving">保存条目</ElButton>
      </ElForm>
    </ElDialog>
  </section>
</template>
