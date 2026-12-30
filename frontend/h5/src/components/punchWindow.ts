import type { Attendance, LocationStatus } from '@xiaofeng/api/attendance'

export function punchWindow(item: Attendance, now: number) {
  const start = Date.parse(item.startAt)
  const end = Date.parse(item.endAt)
  const checkIn = item.effectiveCheckInAt || item.checkInAt
  const open = ['PENDING', 'PARTIAL'].includes(item.status) && !item.effectiveCheckOutAt && !item.checkOutAt
  const inStart = start - 30 * 60_000
  const outEnd = end + 60 * 60_000
  const outStart = checkIn ? Date.parse(checkIn) : start
  return {
    inStart, end, outStart, outEnd,
    canIn: open && !checkIn && now >= inStart && now < end,
    canOut: open && (checkIn ? now > outStart : now >= outStart) && now <= outEnd,
  }
}


// 仅需证明本次定位的结果，不传递、记录或缓存个人坐标。
export function locateOnce(): Promise<LocationStatus> {
  return new Promise(resolve => {
    const timer = setTimeout(() => finish('TIMEOUT'), 10000)
    function finish(state: LocationStatus) { clearTimeout(timer); resolve(state) }
    try {
      // #ifdef H5
      if (typeof navigator !== 'undefined') {
        if (!navigator.geolocation) { finish('UNAVAILABLE'); return }
        navigator.geolocation.getCurrentPosition(() => finish('LOCATED'),
          e => finish(e.code === 1 ? 'DENIED' : e.code === 3 ? 'TIMEOUT' : 'UNAVAILABLE'),
          { timeout: 9000, maximumAge: 0 })
        return
      }
      // #endif
      // #ifdef MP-WEIXIN
      uni.getLocation({
        type:'wgs84', success:()=>finish('LOCATED'),
        fail: e => finish(/deny|denied|auth/i.test(e.errMsg) ? 'DENIED' :
          /timeout/i.test(e.errMsg) ? 'TIMEOUT' : 'UNAVAILABLE'),
      })
      // #endif
    } catch { finish('UNAVAILABLE') }
  })
}
