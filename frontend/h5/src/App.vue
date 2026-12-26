<script lang="ts">
import { defineComponent } from 'vue'

export default defineComponent({})
</script>

<style>
page {
  background: #f3f7f3;
  color: #173842;
  font-family: "PingFang SC", "Microsoft YaHei UI", "Noto Sans CJK SC", sans-serif;
  line-height: 1.5;
}
.mobile-page { min-height: 100dvh; }
.mobile-header {
  background: radial-gradient(ellipse at 85% 85%, #28695c, #174740 70%);
  color: #fbfcf9;
  padding: calc(22px + env(safe-area-inset-top)) max(20px, calc((100vw - 450px) / 2)) 26px;
}
/* #ifdef MP-WEIXIN */
.mobile-header { padding-top: 98px; }
/* #endif */
.mobile-header .mobile-title { margin: 13px 0 0; font-size: 24px; line-height: 1.25; letter-spacing: .02em; }
.mobile-brand { display: flex; align-items: center; gap: 9px; font-weight: 700; }
.mobile-icon { display: block; flex: none; width: 34px; height: 34px; border-radius: 9px; }
.mobile-content { max-width: 490px; margin: auto; padding: 20px 16px calc(28px + env(safe-area-inset-bottom)); }
.student-nav ~ .mobile-content { padding-bottom: calc(80px + env(safe-area-inset-bottom)); }
.mobile-card { display: block; padding: 20px; border: 1px solid #e1eae4; border-radius: 16px; background: #fff; box-shadow: 0 5px 20px rgb(23 56 66 / 4%); }
.mobile-card .mobile-card-title { margin: 0 0 12px; font-size: 19px; }
.mobile-card .mobile-card-subtitle { font-size: 16px; }
.mobile-field { margin-bottom: 17px; }
.mobile-field > text, .mobile-field > uni-text { display: block; margin-bottom: 6px; font-weight: 600; }
.mobile-field input[type='file'] { max-width: 100%; }
.mobile-input {
  display: block;
  box-sizing: border-box;
  width: 100%;
  height: 48px;
  padding: 0 11px;
  border: 1px solid #c7d7cf;
  border-radius: 10px;
  background: #fbfdfb;
  color: #173842;
  font: inherit;
}
.mobile-input:disabled { background: #f3f7f3; opacity: 1; }
.mobile-input:focus-visible, .mobile-link:focus-visible, .mobile-primary:focus-visible {
  outline: 2px solid #12655f;
  outline-offset: 3px;
}
.mobile-primary, .mobile-link { display: flex; align-items: center; justify-content: center; min-height: 44px; font: inherit; }
.mobile-primary {
  box-sizing: border-box;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  border-radius: 10px;
  background: #12655f;
  color: #fff;
  font-weight: 700;
}
.mobile-primary:disabled { opacity: .55; }
.mobile-link {
  width: fit-content;
  margin: 4px auto 0;
  padding: 4px 8px;
  border: 0;
  background: transparent;
  color: #12655f;
  text-decoration: underline;
}
.mobile-switch { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-bottom: 18px; }
.mobile-switch button { min-height: 44px; border: 1px solid #d5dfda; border-radius: 8px; background: #fff; color: #173842; font: inherit; }
.mobile-switch .selected { border-color: #12655f; background: #d8efdf; font-weight: 700; }
.mobile-hint { color: #546b67; font-size: 13px; }
.mobile-error { color: #a72525; }
.mobile-status { width: fit-content; padding: 4px 10px; border-radius: 8px; background: #e5f3eb; font-weight: 600; }
.mobile-history { padding-inline-start: 1.4em; }
.mobile-history-item { margin: 0 0 8px; }
.mobile-history-time { display: block; color: #546b67; font-size: 13px; }
.mobile-history-reason { margin: 4px 0; overflow-wrap: anywhere; }
.mobile-stack { margin-bottom: 14px; }
.mobile-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.mobile-choice { min-height: 44px; padding: 8px 14px; border: 1px solid #b9d2c6; border-radius: 10px; background: #f8fcf9; color: #12655f; font: inherit; }
/* #ifdef MP-WEIXIN */
.mobile-choice { display: flex; align-items: center; justify-content: center; box-sizing: border-box; width: 100%; padding: 0; }
/* #endif */
.mobile-choice.chosen { background: #d8efdf; border-color: #12655f; font-weight: 700; }
.mobile-choice:disabled { opacity: .55; }
.mobile-subsection { margin-top: 10px; padding-top: 8px; border-top: 1px solid #d5dfda; }
</style>
