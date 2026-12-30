<script lang="ts">
import { defineComponent } from 'vue'

export default defineComponent({})
</script>

<style>
page {
  background: #f8f8f5;
  color: #202b27;
  font-family: "PingFang SC", "Microsoft YaHei UI", "Noto Sans CJK SC", sans-serif;
  line-height: 1.5;
}
.mobile-page { min-height: 100dvh; }
.mobile-header {
  background: #123f36;
  color: #fbfcf9;
  padding: calc(18px + env(safe-area-inset-top)) max(20px, calc((100vw - 490px) / 2)) 18px;
}
/* #ifdef MP-WEIXIN */
.mobile-header { padding-top: 98px; }
/* #endif */
.mobile-header .mobile-title { margin: 0; font-size: 22px; font-weight: 700; line-height: 1.35; }
.mobile-brand { display: flex; align-items: center; gap: 9px; font-weight: 700; }
.mobile-icon { display: block; flex: none; width: 34px; height: 34px; border-radius: 9px; }
.mobile-content { max-width: 490px; margin: auto; padding: 20px 16px calc(28px + env(safe-area-inset-bottom)); }
.student-nav ~ .mobile-content { padding-bottom: calc(80px + env(safe-area-inset-bottom)); }
.mobile-card { display: block; padding: 16px; border: 1px solid #e1eae4; border-radius: 16px; background: #fff; box-shadow: 0 5px 20px rgb(23 56 66 / 4%); }
.mobile-card .mobile-card-title { margin: 0 0 8px; font-size: 18px; font-weight: 700; line-height: 1.45; overflow-wrap: anywhere; }
.mobile-card .mobile-card-subtitle { font-size: 16px; margin:14px 0 8px; font-weight:600; }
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
.mobile-link > .navigator-wrap, .mobile-primary > .navigator-wrap { display: flex; align-items: center; justify-content: center; width: 100%; min-height: 44px; }
/* 导航内容默认保留块级排版，横向排列仅用于按钮和列表行。 */
.navigator-wrap { display:block; min-height:32px; }
.mobile-choice .navigator-wrap { display:flex; align-items:center; justify-content:center; }
.mobile-primary {
  box-sizing: border-box;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  border-radius: 10px;
  background: #ffcb42;
  color: #24251b;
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
.mobile-history { list-style:none; margin:12px 0 20px 5px; padding:0 0 0 16px; border-left:2px solid #dbeae1; }
.mobile-history-item { position:relative; margin:0 0 14px; }
.mobile-history-item::before { content:""; position:absolute; left:-22px; top:7px; width:10px; height:10px; background:#176759; border-radius:50%; }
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

.mobile-content{padding-bottom:calc(112px + env(safe-area-inset-bottom))}
.student-nav ~ .mobile-content{padding-bottom:calc(112px + env(safe-area-inset-bottom))}
.mobile-card{border-color:#edeee9;border-radius:20px;box-shadow:0 5px 21px rgba(40,48,42,.035)}
.mobile-primary{background:#ffcb42;color:#24251b;border-radius:13px;min-height:48px;font-size:16px}
.mobile-primary:active{background:#f6b923}
.mobile-link{color:#145747;text-decoration:none;font-weight:600}
.mobile-input{background:#fff;border-color:#bac7c2;border-radius:12px}
.mobile-hint{line-height:1.65}
.mobile-page{font-size:15px;line-height:1.6}
.v2-large{font-size:17px}.v2-large .mobile-hint{font-size:15px}
.v2-between,.v2-row,.v2-head{display:flex;align-items:center;justify-content:space-between;gap:12px}
.v2-title{font-size:22px;font-weight:700}
.v2-setting{border:none;min-height:44px;background:transparent;color:inherit;line-height:44px;font-size:14px;margin:0;padding:0}
.v2-head{justify-content:flex-start;margin-bottom:14px}
.v2-avatar{display:block;width:58px;line-height:58px;text-align:center;flex:none;border-radius:50%;background:#ffe6a2;color:#563d09;font-weight:700;font-size:22px}
.v2-row{border-bottom:1px solid #edf0ea;padding:13px 0;min-height:26px}
.v2-row:last-child{border:none}.v2-row text,.v2-row uni-text{overflow-wrap:anywhere}
.v2-logout{background:white;color:#a02f24;border:1px solid #eaded6;width:100%}

/* #ifdef H5 */
uni-navigator.v2-row>a,uni-navigator.v2-row>.navigator-wrap { display:flex; width:100%; align-items:center; justify-content:space-between; gap:10px }
uni-navigator.mobile-primary>a { display:flex; width:100%; justify-content:center; align-items:center; min-height:32px }
.mobile-card p { margin:6px 0; overflow-wrap:anywhere; }
.mobile-card h2,.mobile-card h3 {overflow-wrap:anywhere}
.mobile-card .mobile-actions, .mobile-card .mobile-primary {margin-top:14px}
.mobile-card .mobile-status {margin:10px 0}
.mobile-card .mobile-field>uni-text {line-height:1.5}
.mobile-input[type=datetime-local],.mobile-input[type=month] {min-width:0;max-width:100%}
/* #endif */

/* 同类筛选与独立操作分开排版，微信自定义按钮宿主也占满网格。 */
.filter-tabs {
  display:grid; grid-auto-flow:column; grid-auto-columns:minmax(0,1fr);
  gap:4px; padding:4px; border-radius:15px; background:#eaf0eb;
}
.filter-tabs .mobile-choice {
  display:flex; align-items:center; justify-content:center; min-width:0;
  padding:0; border:none; background:transparent; font-size:14px; color:#456159;
}
.filter-tabs .mobile-choice.chosen { background:#123f36; color:white; font-weight:600 }
.filter-tabs .navigator-wrap { justify-content:center; width:100%; min-height:44px }
.mobile-card .record-head { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:6px; margin-bottom:6px }
.record-head .mobile-card-title { margin:0; font-size:17px; font-variant-numeric:tabular-nums }
.record-head .mobile-status { margin:0; padding:3px 8px; font-size:13px; color:#125747; flex:none }
.mobile-card .record-link { margin:0; padding:0; justify-content:flex-start; font-size:14px }
.record-link .navigator-wrap { justify-content:flex-start }
.month-query { display:grid; grid-template-columns:minmax(0,1fr) auto; align-items:end; gap:10px }
.month-query .mobile-field { margin:0; min-width:0 }
.mobile-card .month-query .mobile-primary { margin:0; padding:0 16px }
.month-query .filter-tabs,.month-query .mobile-link { grid-column:1/-1; margin-block:0 }
.mobile-value { font-size:23px; line-height:1.4; color:#135b4d; font-weight:700; font-variant-numeric:tabular-nums }
.mobile-card .mobile-actions:empty { display:none }
/* #ifdef H5 */
.mobile-page :focus-visible { outline:3px solid #167663; outline-offset:2px }
.mobile-header :focus-visible,.filter-tabs .chosen:focus-visible { outline-color:#dba21a }
/* #endif */
/* #ifdef MP-WEIXIN */
.mobile-input { display:flex; align-items:center }
.mobile-card .mobile-status { font-size:13px; color:#125747 }
.mobile-card>.mobile-choice,.mobile-card>.mobile-primary,.mobile-card>.mobile-actions { margin-top:12px }
.mobile-card>.mobile-status,.mobile-card>.mobile-hint { margin:6px 0 }
.mobile-actions .mobile-choice { width:auto; flex:1 1 auto; padding:0 6px }
.filter-tabs .mobile-choice { padding:0 }
.mobile-card { overflow-wrap:anywhere }
/* #endif */
</style>
