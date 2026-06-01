# 企业级工时管理系统

技术栈：Spring Boot 3 + Java 17 + MyBatis-Plus + Spring Security/JWT + WebSocket；文件存储支持 **本机目录** 或 **MinIO**；Vue3 + Vite + TS + Pinia + Element Plus + UnoCSS；UniApp（员工端）。

## 目录结构

- `backend/` — 后端 API（默认端口 **8080**）
- `web/` — Web 管理端 + 员工端（Vite 默认 **5173**）
- `miniapp/` — UniApp 小程序/H5
- `docs/schema.sql` — MySQL 建表脚本（手工维护/对照用）
- `backend/src/main/resources/db/bootstrap.sql` — 首次启动自动建表（`CREATE TABLE IF NOT EXISTS`，不删数据）
- `deploy/` — `docker-compose` 与 Nginx 示例

## 环境要求

- JDK 17、Maven 3.8+
- Node.js 18+（前端与小程序）
- MySQL 8.0（本地或 Docker）
- MinIO：仅当 `app.storage.mode=minio` 时需要（本地开发可用本机目录，见下）

## 数据库初始化

**默认（推荐）**：保证 MySQL 已启动且账号密码与 `application.yml` 一致。JDBC URL 已带 `createDatabaseIfNotExist=true`，**首次连接会自动创建 `workhours` 库**；若当前库中**尚无 `users` 表**，启动时会执行 `db/bootstrap.sql` 建表；若 **`users` 表已有至少一条用户**，则认为满足基本运行条件，**不建表、不写演示数据**。

若 `users` 表存在但**无用户**，仍会插入演示账号与示例项目/任务/公告等（`app.init.enabled=true` 时）。

可选：仍可用手工脚本覆盖或对照结构：

```bash
mysql -h127.0.0.1 -uroot -p123456 < docs/schema.sql
```

修改 [`backend/src/main/resources/application.yml`](backend/src/main/resources/application.yml) 中的数据源；若使用 MinIO，再配置 `app.minio` 与 `app.storage.mode: minio`。

**文件存储（上传 / 项目附件）**  
- **默认 `app.storage.mode: local`**：文件写入 `app.storage.local.root`（默认 `./data/local-files`，已加入 `.gitignore`），通过 `GET /api/files/public?k=objectKey` 访问（匿名可读，便于前端直接打开链接）。无需启动 MinIO。  
- **生产或对象存储**：设置 `app.storage.mode: minio`，并配置 `app.minio.*`，与原先行为一致。

关闭自动初始化：`app.init.enabled: false`。

**Redis（可选）**：默认配置 **不自动连接 Redis**（便于本机仅起 MySQL）。若需多实例下 WebSocket 通知广播，请启动 Redis 后删除 `backend/src/main/resources/application.yml` 中 `spring.autoconfigure.exclude` 里对 `RedisAutoConfiguration` 的排除项。

**接口文档**：后端启动后访问 `http://localhost:8080/swagger-ui.html`（OpenAPI：`/v3/api-docs`）。

演示账号（仅在用户表为空时写入）：

| 账号   | 密码     | 角色   |
|--------|----------|--------|
| admin  | admin123 | 管理员 |
| user1  | user123  | 员工   |

**批量测试数据（可选）**：`app.mock-data.enabled: true`（默认已开）时，启动后会自动写入 **幂等** 数据：`【模拟】项目001`～`100`、`mock_u01`～`mock_u10`（密码统一 `test123`）、**50** 条任务（覆盖待接受、驳回审批、进行中、待审核、打回、已完成、已取消等状态，已完成任务带 `work_logs`）。若库中已有 ≥100 个以 `【模拟】项目` 开头的项目则跳过。也可登录管理员后 `POST /api/admin/mock-data/seed` 手动再执行一次（同样幂等）。不需要时设 `app.mock-data.enabled: false`。

## 启动后端

```bash
cd backend
mvn spring-boot:run
```

或使用：

```bash
mvn -DskipTests package
java -jar target/workhours-backend-1.0.0.jar
```

## 启动 Web 前端

```bash
cd web
npm install
copy .env.example .env
npm run dev
```

浏览器访问控制台输出的地址（默认 `http://localhost:5173`）。环境变量 `VITE_API_BASE`、`VITE_WS_BASE` 指向后端 HTTP 与 WebSocket（见 `web/.env.example`）。

## 启动 UniApp（H5 示例）

```bash
cd miniapp
npm install
npm run dev:h5
```

上传接口：`POST /api/files/upload`（multipart 字段名 `file`），需携带 `Authorization: Bearer <token>`。若后端返回统一包装 `{ code, data }`，小程序端需取 `data` 中的 `hash`、`url`（与 Web 端 axios 解包行为对齐时可自行解析）。

## Docker Compose（MySQL / Redis / MinIO / Nginx）

```bash
cd deploy
docker compose up -d
```

说明：

- MySQL 端口 `3306`，root 密码与 `application.yml` 示例一致时为 `123456`，库名 `workhours`。
- 仍需在本机启动后端与前端；`deploy/nginx/default.conf` 使用 `host.docker.internal` 反代到本机 8080/5173，可按部署环境修改。

## API 说明（摘要）

- `POST /api/auth/login`、`/api/auth/register` — 返回 `{ token, user }`（经统一 `R` 包装时，前端已配置解包）。
- `GET /api/users/me` — 当前用户
- `GET/POST/PUT/DELETE /api/projects`、`/api/users`（部分需管理员）
- `GET /api/tasks` — 分页；任务操作见 `TaskController`（接受、驳回、延期、提交、审核等）
- `POST /api/files/upload` — 文件上传（MD5 去重 + MinIO）
- `GET /api/notifications/unread-count`、`WebSocket /ws/notifications?token=...`
- `GET /api/work-hours/export` — 管理员导出 Excel（EasyExcel）

## 注意事项

- 提交任务前需至少绑定 **一个 FILE 与一个 VIDEO** 类型附件（先上传拿到 `hash`，再 `POST /api/tasks/{id}/attach`）。
- MinIO 未启动时，后端启动会因桶初始化失败而报错，请先启动 MinIO 或调整配置。




- 项目页面：条件变更后自动查询（关键字防抖约 0.4s）；列表展示创建时间、修改时间（`projects.updated_at`，库迁移自动补列）。

## 安全与生产部署说明

> [!WARNING]
> 本项目默认配置中的数据库密码、JWT 密钥以及 MinIO 凭据仅供本地演示使用。开源后部署至公网前，**请务必修改默认凭证与安全密钥**。

1. **数据库密码**：默认使用 `123456`。在生产环境部署时，建议使用环境变量覆盖，例如：`MYSQL_PASSWORD`。
2. **JWT 签名密钥 (Secret)**：默认使用 `WorkHoursEnterpriseJwtSecretKeyMustBeLongEnough256Bits!!`。在生产环境部署前，必须在 `application.yml` 中更换为更复杂的随机秘钥，或通过系统环境变量 `JWT_SECRET` 注入。
3. **MinIO 默认凭据**：本地容器中默认账户密码为 `minioadmin`。生产部署时应设置强密码。
4. **服务器 IP 地址**：所有生产相关的 Nginx 配置文件 (如 `nginx.conf`) 及配置文件中的 `YOUR_HOST` 占位符，均需在部署时替换为您服务器的真实域名或公网 IP。

## 生产部署参考

服务器里后端启动命令：
```bash
/www/server/java/jdk-17.0.8/bin/java -Xms256M -Xmx1024M -jar /www/wwwroot/workhours/api/workhours-backend-1.0.0.jar --spring.profiles.active=prod
```
服务器启动时请注意加上参数：`--spring.profiles.active=prod`