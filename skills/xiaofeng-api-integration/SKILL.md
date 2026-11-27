---
name: xiaofeng-api-integration
description: "在小蜂助学 Vue 3 电脑后台或 uni-app H5 接入、修改或排查后端 API 时使用。统一 TypeScript 类型、同源会话、CSRF、分页、错误、上传下载和 SSE 联调。"
---

# 小蜂助学前后端 API 联调

先看接口文档的通用约定和本次端点，再定位需求、原型及真实调用页。在 `frontend/` 查找已有的请求客户端、接口模块和会话状态。沿用项目既有的类型共享方式。若后端可运行，用 Springdoc 输出核对字段、可空性、权限、响应与内容类型，业务语义按需求与接口文档执行。 [接口文档](../../开发文档/接口文档.md) · [需求索引](../../需求文档/00_需求索引.md) · [原型总览](../../原型图/图纸总览.html) · [技术选型](../../准备文档/技术选型.md)

## 接入顺序

1. 在接口模块定义请求、响应类型和端点函数，在页面处理表单、加载、空态和结果。基础地址统一同源 `/api`。保留 ID、学号和金额的字符串类型，分钟为整数。按契约区分选填字段、显式 `null` 和空字符串，时间点读取带偏移的 ISO 8601，业务月份保留 `YYYY-MM` 字符串。
2. 会话使用浏览器 Cookie。按现有会话机制获取 `GET /api/auth/csrf` 的令牌，所有写请求包含 `X-CSRF-TOKEN`，包括登录、注册和退出。登录或退出后废弃原令牌并重新获取。根据 `GET /api/auth/me` 恢复当前身份，路由和按钮用于引导，授权结果以后端为准。
3. 统一解包 `code/message/data/traceId`，分支按 HTTP 状态与 `code` 处理。受保护端点 `UNAUTHENTICATED` 时清理本地身份与令牌，`INVALID_CREDENTIALS` 留在登录表单反馈。`QUALIFICATION_REQUIRED` 转资格入口，`FORBIDDEN` 提示权限不足，`NOT_FOUND` 使用统一资源不可用提示。`INVALID_ARGUMENT` 的 `data.fields[]` 映射表单。CSRF 失败时更新令牌，再按端点幂等约定处理是否重发。批量 HTTP 200 也要检查每项 `code`。
4. 标为 `Page<T>` 的结果使用 `items/page/pageSize/total`。发送 `page` 和 `pageSize`，筛选变化后回到第一页。按端点定义构造查询参数和截取可见字段。存在重叠请求时避免旧响应覆盖新筛选结果。

涉及登录与字典联调、multipart、文件下载或 `/api/ai/chat` 时，读 [联调示例](references/transport-cases.md)。

## 验收

在实际消费该端点的应用运行相关类型检查与构建，然后走通页面与真实后端的同源请求。验证至少一个契约相关的失败路径。涉及两个应用时分别验证，记录实际使用的端点、HTTP 状态或流事件和未运行的部分。
