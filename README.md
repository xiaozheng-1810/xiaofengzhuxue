# 小蜂助学

毕业答辩候选版 V1.0。电脑后台和正式 H5 连接 Spring Boot 服务，微信开发者工具使用独立的内存样例。参见[答辩演示脚本](开发文档/答辩演示脚本.md)、[当前工作状态](开发文档/当前工作状态.md)和[收尾任务清单](开发文档/收尾任务清单.md)。

## 第一轮开发

第一轮交付工程与部署基线、电脑后台登录、学院维护、操作日志，以及 H5 学院选择。学生注册提交与资格审核进入第二轮。[第一轮职责范围与验收](开发文档/第一轮验收.md#第一轮开发职责范围)

## 第二轮开发

第二轮串联注册与资格审核、招聘排班、扫码考勤、工时核定和月结定稿。学生使用浏览器 H5，用工方可在 H5 和电脑后台办理现场事项与工时审核，资助管理中心使用电脑后台办理审核。配置初始中心账号时，在本地 `.env` 或后端进程环境中填写 `APP_CENTER_USERNAME` 与 `APP_CENTER_PASSWORD`。[第二轮职责范围与验收](开发文档/第二轮验收.md)

## 第三轮开发

学生和用工方从工作台进入「小蜂」。中心可管理制度版本、查看问答日志、导出三类业务报表。管理员在「运行维护」中检查问答通道、下载备份或向独立空库恢复。[第三轮计划](开发文档/第三轮开发计划.md) · [验收记录](开发文档/第三轮验收.md)

### 小蜂问答

1. 从运行环境注入 `DEEPSEEK_API_KEY`，默认远程模型为 `deepseek-flash`。在运行 Ollama 的主机执行 `ollama pull qwen3-embedding:0.6b`。两条通道都使用本地文本向量服务，默认维度 1024。Compose 环境通过 `http://host.docker.internal:11434` 访问，直接运行 Java 时默认连接 `http://127.0.0.1:11434`。可通过 `OLLAMA_BASE_URL` 调整。索引构建读取超时默认 90 秒，可用 `OLLAMA_INDEX_READ_TIMEOUT_SECONDS` 设置正整数，在线检索仍使用 15 秒。较长超时有助于索引构建和模型冷启动，问答响应时延仍需实际测量。
2. 需要备用通道时，准备 `ollama pull qwen3.5:4b`，设置 `OLLAMA_CHAT_ENABLED=true` 再启动后端。演示前检查向量模型和对话模型已加载。本地通道的流式等待默认 20 秒，可通过 `OLLAMA_LOCAL_STREAM_TIMEOUT_SECONDS` 在 1 至 30 秒内调整。备用通道实际响应可能超过性能目标，需按部署环境测量。
3. 使用中心账号进入「制度资料」，上传[示例原文](开发文档/勤工助学演示制度.md)，编号填 `DEMO-WORK-STUDY`，设置版本和生效日。核对切片后发布，勾选所需通道，重建索引并刷新进度。更换制度时使用同一编号上传新版本，生效后重新构建索引。
4. 管理员可切换优先通道或关闭问答。学生仍可从「小蜂」直接查询已确认工时，所有登录用户可查制度原文。

### 隔离恢复

配置 `APP_RESTORE_DB_URL` 指向名称以 `_restore` 结尾、已创建且无表的独立 MySQL 库。恢复账号须有该库建表、触发器和数据读写权限，可用 `APP_RESTORE_DB_USER`、`APP_RESTORE_DB_PASSWORD` 单独指定。管理员从「运行维护」创建备份，待就绪后填写恢复原因并确认，按任务编号查询结果。文件恢复至备份目录的 `restore-任务编号/files`。Compose 下备份目录位于持久卷中的 `/app/data/backups`。复验时使用新的空库。

## Docker Compose 启动

将 `.env.example` 复制到本地 `.env`，填写数据库密码、数据库 root 密码和初始管理员、中心账号密码。首次启动时会创建数据库并执行 Flyway V1 至 V7。初始管理员按登录名创建一次。

```powershell
docker compose up -d --build
docker compose ps
```

默认在本机访问以下入口。

| 入口 | 地址 |
| --- | --- |
| 电脑后台 | http://localhost:8080/admin/ |
| 手机 H5 | http://localhost:8080/h5/ |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |

本机 HTTP 开发使用示例中的 `APP_COOKIE_SECURE=false`。HTTPS 部署使用客户端信任、且与访问地址匹配的证书。设置 `TLS_CERT_FILE` 与 `TLS_KEY_FILE` 后，使用 HTTPS 配置启动。真机测试时将 `WEB_HTTPS_BIND` 设为手机可访问的主机地址，并设置 `VITE_ENABLE_CAMERA_CHECK=true` 后重建前端。

```powershell
docker compose -f compose.yaml -f compose.https.yaml up -d --build
```

HTTPS 默认端口为 8443。MySQL 使用 Compose 命名卷保留数据。排查启动过程可用 `docker compose logs backend db web`。

二期正式考勤入口位于学生 H5 的「考勤 → 扫码考勤」，使用可信 HTTPS 进行手机真机验证。经营证明保存在 `proof-files` 数据卷，通过授权接口访问。

## 本地开发

### 微信模拟演示

首次运行先执行 `pnpm --dir frontend install --frozen-lockfile`。微信小程序的业务使用前端模拟数据。运行 `pnpm --dir frontend --filter @xiaofeng/h5 build:mp-weixin`，在微信开发者工具导入 `frontend/h5/dist/build/mp-weixin`，选择测试号或无 AppID 模式。登录页提供学生和用工方演示账号，密码均为 `123456`。数据保存在运行内存，重新启动后重置。

制度问答使用真实 DeepSeek。单独打开终端，在已设置 `DEEPSEEK_API_KEY` 的环境中执行 `pnpm --dir frontend --filter @xiaofeng/h5 demo:ai`，演练期间保持运行。Node.js 24 辅助进程只监听本机 `127.0.0.1:5176`。微信开发者工具本机调试时需允许访问本地 HTTP 地址。手机上的回环地址无法访问电脑。浏览器模拟预览使用 `http://127.0.0.1:5174/h5/`。不要把密钥放入 VITE 变量或客户端。

在同一窗口从首页切换学生和用工方，可从报名演练到查看月结申诉裁定，也可演练注册补交、候补、请假、调班、漏签退补报、工时异议和额外计薪。基础样例为 180 分钟、时薪 20 元，中心复核与维持原金额的裁定由前端模拟。模型不可用时可查阅本地制度。浏览器预览可设置 `VITE_DEMO_MODE=true` 后启动 H5。[演练步骤和验收范围](开发文档/第四轮验收.md)

在仓库根目录运行 `node --test frontend/h5/tests/*.test.*` 可离线检查小程序传输、模拟业务和问答校验。修改问答辅助脚本后需重启 `demo:ai` 进程。

### 正式应用本地开发

使用 JDK 21、Maven、MySQL 8.0、Node.js 24.15 和 pnpm 12.18。预先创建 `xiaofengzhuxue` 数据库并为应用账号授予该库所需权限。在后端终端设置 `APP_DB_PASSWORD`、`APP_ADMIN_USERNAME`、`APP_ADMIN_PASSWORD`，本机 HTTP 开发设置 `APP_COOKIE_SECURE=false`。数据库默认连接 `127.0.0.1:3306`，账号为 `xiaofeng`，可用 `APP_DB_URL` 和 `APP_DB_USER` 覆盖。

Flyway 在一期 V1 上追加 V2 至 V7。使用独立的本地 MySQL 实例时，迁移账号需要该库的 DDL 与触发器权限。开启二进制日志的实例按其运维策略配置触发器创建许可。可用 `APP_FILE_DIR` 指定本机经营证明、制度原文和索引根目录，并为后端进程提供该目录的读写权限。

```powershell
mvn -f backend/pom.xml spring-boot:run
```

安装前端依赖，再在不同终端启动两个应用。

```powershell
pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend --filter @xiaofeng/admin dev
pnpm --dir frontend --filter @xiaofeng/h5 dev
```

电脑后台为 `http://localhost:5173/admin/`，H5 为 `http://localhost:5174/h5/`。Vite 默认把同源 `/api` 转发至 `http://127.0.0.1:8080`，可用 `APP_DEV_API_TARGET` 覆盖。
