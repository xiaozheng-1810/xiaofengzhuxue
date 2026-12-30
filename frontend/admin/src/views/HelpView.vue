<script setup lang="ts">
import { useRouter } from 'vue-router'
import HelpCenter from '../../../shared/src/HelpCenter.vue'
import { historyOwner, type Action } from '../../../shared/src/help'
import { useRequestFeedback } from '../useRequestFeedback'
import { useSession } from '../session'

const { report } = useRequestFeedback()
const session = useSession()
const router = useRouter()
defineProps<{ embedded?: boolean }>()
const emit = defineEmits<{ (event: 'visit'): void }>()

function visit(type: Action['type'], month?: string) {
  emit('visit')
  if (type === 'UNIT_HOURS') void router.push({ path: '/work-hours', query: { status: 'PENDING_UNIT', month } })
  if (type === 'MAKEUP') void router.push('/attendance')
}
</script>

<template>
  <HelpCenter v-if="session.actor?.roles.includes('EMPLOYER')" :key="historyOwner(session.actor)"
    :actor="session.actor" :embedded="embedded" :report="report" @visit="visit" />
</template>
