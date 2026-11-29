<template>
  <nav class="student-nav" aria-label="学生业务">
    <navigator url="/pages/jobs/index" open-type="redirect">岗位</navigator>
    <navigator url="/pages/my-shifts/index" open-type="redirect">我的班次</navigator>
    <navigator url="/pages/attendance/index" open-type="redirect">考勤</navigator>
    <navigator url="/pages/work-hours/index" open-type="redirect">工时</navigator>
    <navigator url="/pages/settlements/index" open-type="redirect">结算</navigator>
    <navigator url="/pages/messages/index" open-type="redirect">消息</navigator>
    <navigator url="/pages/qualification/index" open-type="redirect">我的</navigator>
  </nav>
</template>

<style scoped>
.student-nav {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-evenly;
  background: #fff;
  border-bottom: 1px solid #d5dfda;
}
.student-nav navigator { display: grid; place-items: center; min-height: 44px; padding: 0 7px; color: #12655f; font-size: 14px; font-weight: 600; }
</style>
