<script setup lang="ts">
import { useRouter } from 'vue-router'
import HelpCenter from '../../../shared/src/HelpCenter.vue'
import type { Action } from '../../../shared/src/help'
import { useRequestFeedback } from '../useRequestFeedback'
import { useSession } from '../session'

const { report } = useRequestFeedback()
const session = useSession()
const router = useRouter()

function visit(type: Action['type'], month?: string) {
  if (type === 'UNIT_HOURS') void router.push({ path: '/work-hours', query: { status: 'PENDING_UNIT', month } })
  if (type === 'MAKEUP') void router.push('/attendance')
}
</script>

<template>
  <HelpCenter v-if="session.actor" :key="session.actor.accountId" :actor="session.actor" :report="report" @visit="visit" />
</template>
