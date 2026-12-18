import { ApiError } from '@xiaofeng/api'
import { reactive, ref } from 'vue'
import { useRequestFeedback } from './useRequestFeedback'

export function useOperation() {
  const { report } = useRequestFeedback()
  const busy = ref(false)
  const error = ref('')

  async function run(operation: () => Promise<void>) {
    if (busy.value) return
    error.value = ''
    busy.value = true
    try { await operation() }
    catch (failure) {
      error.value = failure instanceof ApiError && failure.fields.length
        ? failure.fields.map(issue => issue.message).join('，') : report(failure)
    } finally { busy.value = false }
  }
  return reactive({ busy, error, run })
}

const clock = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium',
})
export const localTime = (value: string) => clock.format(new Date(value))
