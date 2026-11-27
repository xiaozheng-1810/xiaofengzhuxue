# 登录、字典与特殊响应联调

## 学院字典和会话

1. 从 H5 注册页调用 `GET /api/dictionaries/colleges`。该端点返回 `DictionaryItem[]`，控件使用 `itemId` 作为 `collegeId`，显示 `name`。确认停用学院从新注册选项消失，公开读仍可匿名完成。
2. 注册写请求和登录各自使用当前会话的 CSRF 令牌。登录成功后获取新令牌，校验 `/api/auth/me` 的身份与资格状态。系统管理员用当前令牌新增、编辑或停用字典项。核对后台列表保留停用项，H5 只显示启用项且能读到更新后的名称。退出后确认受保护端点返回 `UNAUTHENTICATED`。

## 上传与下载

- multipart 用浏览器 `FormData`。经营证明上传使用 `form` JSON 分片与 `proof` 文件，制度上传使用 `metadata` JSON 分片与 `file`。用内容类型为 `application/json` 的 Blob 附加 JSON 分片，让浏览器生成 multipart 请求头和 boundary。校验返回的 `INVALID_ARGUMENT`、`FILE_TOO_LARGE` 和 `UNSUPPORTED_MEDIA_TYPE`。
- 导出成功时按 `Content-Type` 读取 XLSX，并从 `Content-Disposition` 的 `filename*` 取名称。先识别 JSON 鉴权或业务错误，再消费文件体，避免把错误 JSON 保存为文件。按端点约定复用当前列表筛选。图片和原文下载分别按其内容类型处理。

## 流式问答

- 使用 `fetch` 发起带 Cookie 和 CSRF 的 `POST /api/ai/chat`，验证 HTTP 状态及 `Content-Type` 后再进入流解析。开始流之前的失败按普通 JSON 处理。
- 按 UTF-8 增量解码，缓冲未结束的 SSE 帧，以空行分帧并兼容 CRLF。按 `meta` 创建回答并记录 `traceId`，`delta` 追加正文，`sources` 连接条款，`fallback` 显示制度原文和咨询入口，`done` 或 `error` 终止。页面离开时取消请求。没有终止事件便断开的连接按中断处理，保留已收到正文并提供契约允许的重试入口。
- 验证正常响应、首字前切换备用、无依据、双通道不可用、正文中断和关闭问答。测试中让同一帧拆在多个网络块，并覆盖中文字符跨块解码。问答降级后独立验证制度原文与本人已确认工时仍可访问。

[接口通用约定](../../../开发文档/接口文档.md#1-通用约定) · [SSE 契约](../../../开发文档/接口文档.md#sse-事件) · [字典端点](../../../开发文档/接口文档.md#10-系统管理数据字典与运行维护)
