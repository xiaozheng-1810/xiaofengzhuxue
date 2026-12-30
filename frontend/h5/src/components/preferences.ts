import { reactive } from 'vue'
const key='xiaofeng.display.v2'
export const preferences=reactive({large:false,quiet:false,privateNumber:true,...read()})
function read():Partial<Record<'large'|'quiet'|'privateNumber',boolean>> {
  try { return uni.getStorageSync(key)||{} } catch { return {} }
}
export function setPreference(option:'large'|'quiet'|'privateNumber',value:boolean) {
  preferences[option]=value
  try {uni.setStorageSync(key,{...preferences})} catch {uni.showToast({title:'偏好仅本次有效',icon:'none'})}
}
export function requestLogout(){
  uni.showModal({title:'退出当前账号？',content:'退出后需重新登录。',confirmText:'退出',success:async result=>{
    if(!result.confirm)return
    try {
      await signOut()
    } catch(failure) {
      if(!(failure instanceof ApiError && failure.code==='UNAUTHENTICATED')){
        uni.showToast({title:errorMessage(failure),icon:'none'});return
      }
    }
    uni.reLaunch({url:'/pages/login/index'})
  }})
}
import { ApiError, errorMessage, signOut } from '@xiaofeng/api'
