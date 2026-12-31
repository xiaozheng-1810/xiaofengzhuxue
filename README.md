# 小蜂助学

V2.0 第二阶段 · 定位打卡与异常核实已实现，正在新分支收尾。电脑、H5 与微信开发者工具接入同一 Spring Boot 服务和 MySQL。见[前端联调与第二阶段记录](开发文档/V2前端联调.md)和[当前工作状态](开发文档/当前工作状态.md)。V1 验收记录仅供追溯。

## 第一轮开发

第一轮交付工程与部署基线、电脑后台登录、学院维护、操作日志，以及 H5 学院选择。学生注册提交与资格审核进入第二轮。[第一轮职责范围与验收](开发文档/第一轮验收.md#第一轮开发职责范围)

## 第二轮开发

第二轮串联注册与资格审核、招聘排班、扫码考勤、工时核定和月结定稿。学生使用浏览器 H5，用工方可在 H5 和电脑后台办理现场事项与工时审核，资助管理中心使用电脑后台办理审核。配置初始中心账号时，在本地 `.env` 或后端进程环境中填写 `APP_CENTER_USERNAME` 与 `APP_CENTER_PASSWORD`。[第二轮职责范围与验收](开发文档/第二轮验收.md)

## 第三轮开发

学生和用工方从工作台进入「小蜂」。中心可管理制度版本、查看问答日志、导出三类业务报表。管理员在「运行维护」中检查问答通道、下载备份或向独立空库恢复。[第三轮计划](开发文档/第三轮开发计划.md) · [验收记录](开发文档/第三轮验收.md)

### 小蜂问答

1. 从运行环境注入 `DEEPSEEK_API_KEY`，默认远程模型为 `deepseek-flash`。在运行 Ollama 的主机执行 `ollama pull qwen3-embedding:0.6b`。两条通道都使用本地文本向量服务，默认维度 1024。Compose 环境通过 `http://host.docker.internal:11434` 访问，直接运行 Java 时默认连接 `http://127.0.0.1:11434`。可通过 `OLLAMA_BASE_URL` 调整。索引构建读取超时默认 90 秒，可用 `OLLAMA_INDEX_READ_TIMEOUT_SECONDS` 设置正整数，在线检索仍使用 15 秒。较长超时有助于索引构建和模型冷启动，问答响应时延仍需实际测量。
2. 需要备用通道时，准备 `ollama pull qwen3.5:4b`，设置 `OLLAMA_CHAT_ENABLED=true` 再启动后端。演示前检查向量模型和对话模型已加载。本地通道的流式等待默认 20 秒，可通过 `OLLAMA_LOCAL_STREAM_TIMEOUT_SECONDS` 在 1 至 30 秒内调整。备用通道实际响应可能超过性能目标，需按部署环境测量。
3. 使用中心账号进入「制度资料」，上传[示例原文](开发文档/勤工助学演示制度.md)，编号填 `DEMO-WORK-STUDY`，新版本填 `1.1` 并设置生效日。核对切片后发布，勾选所需通道，重建索引并刷新进度。更换制度时使用同一编号上传新版本，生效后重新构建索引；已发布旧版保留可追溯。
4. 管理员可切换优先通道或关闭问答。学生仍可从「小蜂」直接查询已确认工时，所有登录用户可查制度原文。

### 隔离恢复

配置 `APP_RESTORE_DB_URL` 指向名称以 `_restore` 结尾、已创建且无表的独立 MySQL 库。恢复账号须有该库建表、触发器和数据读写权限，可用 `APP_RESTORE_DB_USER`、`APP_RESTORE_DB_PASSWORD` 单独指定。管理员从「运行维护」创建备份，待就绪后填写恢复原因并确认，按任务编号查询结果。文件恢复至备份目录的 `restore-任务编号/files`。Compose 下备份目录位于持久卷中的 `/app/data/backups`。复验时使用新的空库。

## Docker Compose 启动

将 `.env.example` 复制到本地 `.env`，填写数据库密码、数据库 root 密码和初始管理员、中心账号密码。首次启动时会创建数据库并执行 Flyway V1 至 V8。初始管理员按登录名创建一次。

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

本机 HTTP 开发使用示例中的 `APP_COOKIE_SECURE=false`。HTTPS 部署使用客户端信任、且与访问地址匹配的证书。设置 `TLS_CERT_FILE` 与 `TLS_KEY_FILE` 后，使用 HTTPS 配置启动。

```powershell
docker compose -f compose.yaml -f compose.https.yaml up -d --build
```

HTTPS 默认端口为 8443。MySQL 使用 Compose 命名卷保留数据。排查启动过程可用 `docker compose logs backend db web`。

V2 学生端从「我的考勤」或已录用班次进入手动打卡。定位打卡与异常核实已由后端接入（V8 迁移）：定位仅单次主动请求，失败仍可提交并记录为定位异常，原始打卡时间保留，由用工方在考勤核实中填写意见。真机定位授权与手机端传感器尚未验证；原有考勤和补报仍走已有接口。

## 本地开发

### 微信开发者工具本机联调

在仓库根目录运行 `pnpm --dir frontend install --frozen-lockfile` 和 `pnpm --dir frontend --filter @xiaofeng/h5 build:mp-weixin`。导入 `frontend/h5/dist/build/mp-weixin`，使用已在后端注册的真实测试账号。默认连接本机 `http://127.0.0.1:18083`。仅用于电脑开发者工具，不发布、不依赖公网域名。其他目标请在构建进程中指定 `VITE_MP_API_ORIGIN` 为 HTTPS 源地址。正式联调不设置 `VITE_DEMO_MODE`，小蜂使用后端 AI 服务，不需要独立演示脚本。

`原型图/V2` 是静态设计稿，勿将其 5174 预览当作正式站。微信本机联调允许回环地址，若将来发布应恢复域名校验并配置真实 HTTPS 服务。

### 正式应用本地开发

使用 JDK 21、Maven、MySQL 8.0、Node.js 24.15 和 pnpm 12.18。预先创建 `xiaofengzhuxue` 数据库并为应用账号授予该库所需权限。数据库默认连接 `127.0.0.1:3306`，账号为 `xiaofeng`，可用 `APP_DB_URL` 和 `APP_DB_USER` 覆盖。

Flyway 在一期 V1 上追加 V2 至 V8。使用独立的本地 MySQL 实例时，迁移账号需要该库的 DDL 与触发器权限。开启二进制日志的实例按其运维策略配置触发器创建许可。可用 `APP_FILE_DIR` 指定本机经营证明、制度原文和索引根目录，并为后端进程提供该目录的读写权限。

本仓库已生成一份 `.env`（文件已忽略、不会提交）。其中 `APP_LOCAL_MYSQL=auto` 会让后端脚本自动在 `data/local-mysql` 初始化并启动一个仅供本机开发的 MySQL（`127.0.0.1:33306`），无需填写数据库密码；初始系统管理员和中心账号的登录名、密码见 `.env`。也可以把 `.env.example` 复制为 `.env`，改用自己预先创建的 MySQL，并填写 `APP_DB_URL`、`APP_DB_USER`、`APP_DB_PASSWORD`。也可通过 `-EnvFile` 指定其他本地环境文件；同一变量以当前终端已设置的进程环境变量优先。

在资源管理器里双击根目录的 `启动全部.bat`，会打开两个 PowerShell 窗口并启动后端和两个前端，服务就绪后自动打开浏览器。也可以分终端启动，或运行：

```powershell
.\scripts\start-all.ps1 -OpenBrowser
```

也可以分终端启动，并先用 `-CheckOnly` 检查 JDK、Node、pnpm、环境变量和端口：

```powershell
.\scripts\start-backend.ps1
.\scripts\start-frontend.ps1
```

前端脚本在缺少依赖时先执行 `pnpm --dir frontend install --frozen-lockfile`，再并行运行 Admin 和 H5 的 `dev`。电脑后台为 `http://localhost:5173/admin/`，H5 为 `http://localhost:5174/h5/`。Vite 默认把同源 `/api` 转发至 `http://127.0.0.1:8080`，后端 `APP_PORT` 可覆盖代理目标，也可用 `APP_DEV_API_TARGET` 直接指定。按 Ctrl+C 或关闭对应窗口停止服务；本地 MySQL 在首次启动时初始化，数据保留在 `data/local-mysql`，需要重置时先停止服务再删除该目录。

### 演示账号与演示数据

后端启动完成后，双击根目录的 `生成演示数据.bat`（或运行 `python scripts/seed-demo-data.py`），会清空并重建一套完整的本地演示数据：学院、用工单位、岗位与班次、报名与候补、录用、请假、调班、定位考勤异常与补报、三级工时审核、超出月上限的计薪裁定、个人月结公示/补结/申诉调整，以及站内消息、操作日志、制度资料和小蜂问答。脚本可重复执行；制度发布和本地向量索引重建需要本机 Ollama（`qwen3-embedding:0.6b`、`qwen3.5:4b`），不想处理问答时可运行 `python scripts/seed-demo-data.py --skip-ai`。

所有演示账号密码均为 `123456`：

| 角色 | 账号 | 说明 |
| --- | --- | --- |
| 系统管理员 | `admin`、`admin2` | 账号与权限、基础数据、运行维护、制度索引、小蜂问答通道 |
| 资助管理中心 | `center`、`center2` | 资格审核、岗位审批、工时复核、月结与申诉裁定 |
| 学生 | `stu01` ~ `stu12` | 8 名已通过认证（含困难学生 `stu02`、`stu05`、`stu08`），`stu09`、`stu10` 待审核，`stu11` 已退回，`stu12` 无业务数据 |
| 用工方 | `emp01` ~ `emp08` | `emp01`~`emp06` 已入驻；`emp07` 待审核；`emp08` 已退回。`emp01` 图书馆、`emp02` 食堂、`emp03` 信息中心、`emp04` 行政中心、`emp05` 体育馆、`emp06` 会务 |

演示场景可用 `stu01` 查看待确认工时、异常考勤、请假与调班；`stu02` 查看跨单位月结和两种状态的申诉；`stu03` 为待公示草稿和往月补结；`stu04` 为申诉调整后的月结；`stu05` 为候补补位邀请和制度问答；`stu06` 为缺勤、补签通过与驳回、待确认额外工时；`stu07` 本月超过 40 小时上限，等待 `emp02`（杏林食堂）提交超额计薪裁定；`stu08` 为已公示且申诉维持原结算。用工方 `emp01`、`emp02` 有各类待办；中心账号有待审学生、待审单位、待审岗位、待复核工时和待裁定申诉。
