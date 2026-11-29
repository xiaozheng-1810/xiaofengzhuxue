# xiaofengzhuxue
小蜂助学

## 第一轮开发

第一轮交付工程与部署基线、电脑后台登录、学院维护、操作日志，以及 H5 学院选择。学生注册提交与资格审核进入第二轮。[第一轮职责范围与验收](开发文档/第一轮验收.md#第一轮开发职责范围)

## 第二轮开发

第二轮串联注册与资格审核、招聘排班、扫码考勤、工时核定和月结定稿。学生使用浏览器 H5，用工方可在 H5 和电脑后台办理现场事项与工时审核，资助管理中心使用电脑后台办理审核。配置初始中心账号时，在本地 `.env` 或后端进程环境中填写 `APP_CENTER_USERNAME` 与 `APP_CENTER_PASSWORD`。[第二轮职责范围与验收](开发文档/第二轮验收.md)

## Docker Compose 启动

将 `.env.example` 复制到本地 `.env`，填写数据库密码、数据库 root 密码和初始管理员账号密码。首次启动时会创建数据库并执行 Flyway V1。初始管理员按登录名创建一次。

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

使用 JDK 21、Maven、MySQL 8.0、Node.js 24.15 和 pnpm 12.18。预先创建 `xiaofengzhuxue` 数据库并为应用账号授予该库所需权限。在后端终端设置 `APP_DB_PASSWORD`、`APP_ADMIN_USERNAME`、`APP_ADMIN_PASSWORD`，本机 HTTP 开发设置 `APP_COOKIE_SECURE=false`。数据库默认连接 `127.0.0.1:3306`，账号为 `xiaofeng`，可用 `APP_DB_URL` 和 `APP_DB_USER` 覆盖。

Flyway 在一期 V1 上追加 V2 至 V4。使用独立的本地 MySQL 实例时，迁移账号需要该库的 DDL 与触发器权限。开启二进制日志的实例按其运维策略配置触发器创建许可。可用 `APP_FILE_DIR` 指定本机经营证明目录，并为后端进程提供该目录的读写权限。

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
