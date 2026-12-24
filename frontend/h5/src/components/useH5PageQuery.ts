import { onHide, onLoad, onShow, onUnload } from '@dcloudio/uni-app'

export function useH5PageQuery(
  path: string,
  apply: (query: Record<string, string | undefined>) => void,
  refresh: () => void | Promise<void>,
) {
  // #ifdef H5
  let current = ''

  function sync() {
    const hash = window.location.hash.slice(1)
    const split = hash.indexOf('?')
    const pathname = split === -1 ? hash : hash.slice(0, split)
    if (pathname !== path) return false
    const query: Record<string, string> = {}
    new URLSearchParams(split === -1 ? '' : hash.slice(split + 1)).forEach((value, key) => { query[key] = value })
    apply(query)
    current = hash
    return true
  }

  function change() {
    if (current !== window.location.hash.slice(1) && sync()) void refresh()
  }

  function unbind() { window.removeEventListener('hashchange', change) }
  // #endif

  onLoad(query => apply(query ?? {}))
  onShow(() => {
    // #ifdef H5
    sync()
    window.addEventListener('hashchange', change)
    // #endif
    void refresh()
  })
  // #ifdef H5
  onHide(unbind)
  onUnload(unbind)
  // #endif
}
