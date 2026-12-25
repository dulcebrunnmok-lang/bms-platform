# 部署手册（T71）

> 版本：v1.0　日期：2026-12-25
> 适用：`platform-server`、`ingest-service`、`web`、`analytics-service`（可选）
> 目标：在全新 Linux 服务器上 1 小时内完成部署，并完成一次备份恢复演练。

## 1. 部署形态

| 形态 | 文件 | 适用规模 | 组成 |
|---|---|---|---|
| 精简版 | `deploy/compose/docker-compose.lite.yml` | 1 万点以内 / 演示 / 单项目 | 单实例平台、单实例接入、PostgreSQL、Redis、TDengine、EMQX、MinIO、Web |
| 标准版 | `deploy/compose/docker-compose.standard.yml` | 1~5 万点生产项目 | 平台 ×2、接入 ×2、Web（Nginx 轮询）、同一套依赖服务 |

标准版不包含 PostgreSQL/Redis 主备与多节点 TDengine。关键数据建议使用云数据库或独立集群，
在 `deploy/compose/.env` 中把连接地址改为外部服务；Nginx 双活与 Keepalived 属于集群版（Kubernetes/Helm）范围。

## 2. 前置条件

### 2.1 服务器

| 项目 | 精简版 | 标准版 |
|---|---|---|
| CPU / 内存 | 8 vCPU / 16 GB | 16 vCPU / 32 GB（可拆分为多台） |
| 磁盘 | 200 GB SSD（时序数据按 2 年保留估算） | 500 GB+ SSD |
| 操作系统 | Ubuntu 22.04 / Rocky Linux 9 / openEuler 22.03 | 同上 |
| Docker | 24+，含 compose 插件（`docker compose version`） | 同上 |

### 2.2 网络与端口

| 端口 | 用途 | 暴露范围 |
|---|---|---|
| 80 / 443 | Web 入口（HTTP/HTTPS） | 办公网 / VPN |
| 8883 | 网关 MQTT over TLS（双向证书） | 仅 OT 区网关 |
| 18083 | EMQX Dashboard | 仅 127.0.0.1（SSH 隧道访问） |

PostgreSQL（5432）、Redis（6379）、TDengine（6030/6041）、MinIO（9000/9001）、
EMQX 内部监听（1883）均**不发布到宿主机**，只在 compose 内部网络可达。

### 2.3 部署包

需要把以下内容放到服务器（如 `/opt/bms-src`）：

```
deploy/                     # compose、脚本、Nginx、EMQX 配置
platform-server/Dockerfile
ingest-service/Dockerfile
web/Dockerfile
analytics-service/Dockerfile
contracts/、gradle/、settings.gradle.kts、build.gradle.kts、gradle.properties
shared-lib/、timeseries-lib/、platform-server/、ingest-service/、web/、analytics-service/
```

推荐在构建机执行 `docker compose build` 后 `docker save` 导出镜像（`bms/*`），
服务器上 `docker load` 后使用 `--no-build` 部署；这样 1 小时目标不受源码构建时间影响。

## 3. 一小时部署步骤

| 时间 | 步骤 |
|---|---|
| 0~10 分钟 | 安装 Docker、解压部署包、开放 80/443/8883 |
| 10~15 分钟 | 执行 `init-deploy.sh`，自动生成 `.env`、证书、目录 |
| 15~30 分钟 | 启动依赖与初始化 TDengine（脚本内自动完成） |
| 30~40 分钟 | 启动平台、接入、Web，等待健康检查通过 |
| 40~50 分钟 | 创建首个项目与管理员，登录并验证采集/推送链路 |
| 50~60 分钟 | 执行一次 PostgreSQL 与 TDengine 备份恢复演练 |

### 3.1 一键部署

```bash
cd /opt/bms-src
sudo bash deploy/scripts/init-deploy.sh --edition lite
```

标准版：

```bash
sudo bash deploy/scripts/init-deploy.sh --edition standard
```

启用 HTTPS（生成自签证书，生产请替换为企业证书）：

```bash
sudo bash deploy/scripts/init-deploy.sh --edition lite --tls --host bms.example.com
```

使用预构建镜像（跳过源码构建）：

```bash
sudo bash deploy/scripts/init-deploy.sh --edition standard --no-build
```

脚本会：

1. 检查 Docker 与 compose；
2. 从 `.env.prod.example` 生成 `deploy/compose/.env`，为所有密码、JWT 密钥、EMQX Cookie 生成随机值；
3. 在 `$BMS_HOME/certs` 生成 CA、服务端证书与示例网关证书（`demo/gw01`）；
4. 创建数据目录；
5. 启动 PostgreSQL / Redis / TDengine / EMQX / MinIO；
6. 修改 TDengine root 密码并执行 `deploy/tdengine/init-tdengine.sql` 与 `streams.sql`；
7. 启动平台、接入、Web（`ANALYTICS_ENABLED=true` 时同时启动 AI 服务）；
8. 创建项目与管理员（`init-data.sh`）。

完成后按屏幕输出访问系统。初始管理员密码在 `.env` 的 `BMS_INIT_ADMIN_PASSWORD`。

### 3.2 手工部署（等价命令）

```bash
cp deploy/compose/.env.prod.example deploy/compose/.env
# 编辑 .env：填写所有密码、BMS_JWT_SECRET、BMS_PROJECT_CODE 等
chmod 600 deploy/compose/.env

export COMPOSE_FILE=deploy/compose/docker-compose.lite.yml
export ENV_FILE=deploy/compose/.env

docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" up -d postgres redis tdengine emqx minio
# 首次部署修改 TDengine root 密码
docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" exec -T tdengine \
  taos -uroot -ptaosdata -s "ALTER USER root PASS '<新密码>';"

COMPOSE_FILE="$COMPOSE_FILE" ENV_FILE="$ENV_FILE" TAOS_PASSWORD='<新密码>' \
  bash deploy/scripts/init-tdengine.sh

docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" up -d
bash deploy/scripts/init-data.sh --edition lite --env-file "$ENV_FILE"
```

## 4. 证书

### 4.1 服务端证书

- `$BMS_HOME/certs/server.crt` / `server.key` 由 Nginx 使用（启用 HTTPS 时）；
- EMQX 使用同一套 `server.crt` / `server.key` / `ca.crt` 作为 8883 的服务端证书；
- 生产环境必须用企业 CA 或公网 CA 签发的证书替换自签证书，证书 SAN 必须包含访问域名。

### 4.2 网关证书

- 网关证书 CN 必须是 `{projectCode}/{gatewayCode}`（`mqtt-protocol.md` 2.1）；
- 签发示例：

```bash
bash deploy/scripts/gen-prod-certs.sh --dir /opt/bms/certs --host bms.example.com \
  --gateway demo/gw01
```

- 把 `gw-demo-gw01.crt` / `.key` 与 `ca.crt` 下发到网关；私钥权限 600；
- 轮换流程与检查项见 `docs/security-checklist.md`（T72）。

### 4.3 启用 HTTPS

```bash
# 生成/替换证书后
sed -i 's|^WEB_NGINX_CONF=.*|WEB_NGINX_CONF=../nginx/lite-tls.conf|' deploy/compose/.env
docker compose --env-file deploy/compose/.env -f deploy/compose/docker-compose.lite.yml up -d web
```

标准版把 `lite-tls.conf` 换成 `standard-tls.conf`。启用后 80 端口自动跳转到 443。

## 5. 初始化数据

`init-data.sh` 幂等创建：

- 项目（`BMS_PROJECT_CODE`，用于 MQTT 主题前缀）；
- 管理员用户（`BMS_INIT_ADMIN_USERNAME` / `BMS_INIT_ADMIN_PASSWORD`）；
- `ADMIN` 角色：绑定当前全部权限码，数据权限为整个项目。

后续模块迁移新增的权限码不会自动授予已有 ADMIN 角色，重新执行一次 `init-data.sh` 即可补齐。
重置管理员密码：

```bash
bash deploy/scripts/init-data.sh --edition lite --reset-password
```

> 登录后请立即在“用户管理”中修改初始密码，并从 `.env` 删除 `BMS_INIT_ADMIN_PASSWORD`。

## 6. 验证清单

```bash
# 容器状态
docker compose --env-file deploy/compose/.env -f deploy/compose/docker-compose.lite.yml ps

# 平台健康（容器内端口不对外发布）
docker compose --env-file deploy/compose/.env -f deploy/compose/docker-compose.lite.yml \
  exec -T platform curl -fsS http://localhost:8080/actuator/health
# Web 入口
curl -I http://localhost/

# 登录（返回 accessToken 即成功）
curl -sS -X POST http://localhost/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"<初始密码>"}'
```

业务链路验证：

1. 登录后创建空间、设备与点位；
2. 配置网关与通道，下发配置；
3. 网关上线后，在监控页面确认实时值刷新；
4. 断开网关，确认 90 秒内状态变为离线；
5. 恢复网关，确认补传数据与 BACKFILL 标记。

## 7. 升级

```bash
# 1) 备份 + 构建/加载新镜像 + 重建 + 健康检查
sudo bash deploy/scripts/upgrade.sh --edition lite --version 1.0.1
sudo bash deploy/scripts/upgrade.sh --edition standard --version 1.0.1 --no-build
```

- 数据库结构由平台启动时的 Flyway 自动迁移；
- 升级脚本默认先做 PostgreSQL 与 TDengine 冷备；
- 健康检查失败时脚本退出并给出回滚提示：把 `BMS_VERSION` 改回旧版本后重跑 `--no-build`，
  数据异常时使用第 8 节恢复。

## 8. 备份与恢复

### 8.1 备份

```bash
# 全量（PostgreSQL + TDengine 冷备）
bash deploy/scripts/backup-all.sh --edition lite

# 单独执行
bash deploy/scripts/backup-postgres.sh --edition lite
bash deploy/scripts/backup-tdengine.sh --edition lite
```

- 产物：`$BMS_HOME/backups/postgres/bms-*.dump`、`$BMS_HOME/backups/tdengine/tdengine-*.tar.gz`；
- 保留 `BACKUP_RETENTION_DAYS`（默认 14 天）；
- TDengine 为冷备，会短暂中断采集，建议安排在凌晨（cron 示例见 `backup-all.sh` 头部）。

### 8.2 恢复

```bash
# PostgreSQL（会重建数据库，先自动备份当前库）
bash deploy/scripts/restore-postgres.sh \
  --file /opt/bms/backups/postgres/bms-20260101-020000.dump --yes

# TDengine（会替换数据目录，旧目录保留为 tdengine.bak-<时间>）
bash deploy/scripts/restore-tdengine.sh \
  --file /opt/bms/backups/tdengine/tdengine-20260101-020000.tar.gz --yes
```

### 8.3 恢复演练（验收要求）

建议在部署完成后立即执行一次，并记录耗时：

1. 记录当前项目数、用户数、最近 1 小时的点位数据条数；
2. 执行 `backup-all.sh`，记录备份文件大小与耗时；
3. 停止业务写入（或选择维护窗口）；
4. 执行 PostgreSQL 恢复与 TDengine 恢复；
5. 启动后核对第 1 步的记录，登录抽查历史曲线；
6. 记录恢复总耗时（RTO）与丢失的数据时间范围（RPO，取决于备份频率）。

建议目标：RPO ≤ 24 小时（每日备份）、RTO ≤ 30 分钟（精简版单机）。

## 9. 常见故障

| 现象 | 排查 |
|---|---|
| `platform` 反复重启 | `docker compose logs platform`；检查 `SPRING_DATASOURCE_*`、`BMS_JWT_SECRET` 是否为空 |
| 登录 401/403 | 检查 `init-data.sh` 是否执行、管理员是否绑定 ADMIN 角色与数据权限 |
| 页面能打开但接口 502 | Web 容器的 Nginx upstream 与平台容器名不一致；标准版检查 `platform-a/b` 健康状态 |
| 网关连不上 8883 | 证书 CN 是否为 `project/gw`、是否用同一 CA 签发、防火墙是否放行 |
| 实时值不刷新 | 检查 ingest 是否连上 EMQX（`docker compose logs ingest`）、点位是否属于该网关 |
| TDengine 启动失败 | 检查数据目录权限与磁盘；冷备恢复后确认数据目录完整性 |
| 控制指令一直 TIMEOUT | 网关是否在线、是否回执；按“执行结果未知”处理，检查现场状态 |

## 10. 安全与运维约定

- `.env` 权限 600，禁止提交；所有密码使用随机值，不使用示例值；
- EMQX Dashboard 只监听 127.0.0.1，通过 SSH 隧道访问；
- 网关私钥只下发到对应网关，不放在平台服务器共享目录；
- 证书、密码轮换流程见 `docs/security-checklist.md`；
- 定期执行备份并至少每季度做一次恢复演练；
- 监控指标接入见 T62 的 Grafana 看板（`deploy/grafana/bms-overview.json`）。

## 11. 验证状态

本部署包在开发环境完成了以下检查：

- `docker-compose.lite.yml` / `docker-compose.standard.yml` 通过 YAML 解析；
- 服务依赖（`depends_on`）、构建上下文与 Dockerfile、相对挂载路径逐项核对；
- compose 引用的环境变量与 `.env.prod.example` 对照，无缺失项；
- 部署脚本按步骤人工复核（当前开发机未安装 Docker，无法执行 `docker compose config`、
  实际拉起容器或完成备份恢复演练）。

首次部署必须按第 6 节验证清单逐项确认，并按 8.3 完成一次备份恢复演练并记录 RTO/RPO。
