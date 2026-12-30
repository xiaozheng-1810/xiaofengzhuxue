import { errorMessage } from '@xiaofeng/api'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useSession } from './session'

export function useLogout() {
  const session = useSession()
  const router = useRouter()
  const busy = ref(false)
  async function logout() {
    if (busy.value) return
    busy.value = true
    try {
      await ElMessageBox.confirm('未保存的内容将丢失。确定退出当前账号吗？', '退出登录', {
        confirmButtonText: '退出登录', cancelButtonText: '取消', type: 'warning',
      })
      await session.logout()
      await router.replace('/login')
    } catch (error) {
      if (error !== 'cancel' && error !== 'close') ElMessage.error(errorMessage(error))
    } finally { busy.value = false }
  }
  return { busy, logout }
}
