import { ApiError, errorMessage } from '@xiaofeng/api'
import { useRouter } from 'vue-router'
import { useSession } from './session'

export function useRequestFeedback() {
  const session = useSession()
  const router = useRouter()
  const actor = session.actor

  function report(error: unknown) {
    if (error instanceof ApiError && error.code === 'UNAUTHENTICATED' && actor === session.actor) {
      session.clear()
      void router.replace('/login')
    }
    return errorMessage(error)
  }

  return { report }
}
