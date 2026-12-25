# 安全检查清单（T72）

> 版本：v1.0　日期：2026-12-25
> 范围：平台核心服务、数据接入、Web 前端、AI 分析服务、部署配置与依赖
> 说明：本文是工程侧的技术自查清单，不能替代等保测评机构的正式测评。

## 1. 结论摘要

| 检查项 | 结果 |
|---|---|
| 生产运行时依赖高危漏洞 | **0 个 high / 0 个 critical**（前端生产依赖、Python 依赖、Java 依赖升级后） |
| 前端生产依赖中危 | 1 个（ECharts XSS，仅影响不可信图表配置，见 7.1） |
| 开发/测试依赖高危 | 5 个（vite/vitest/tinypool/jsdom/parse5，不进入生产镜像，见 7.2） |
| 默认密码/弱密钥 | 提供自动检查脚本，未发现示例值（部署后必须执行一次） |
| 证书轮换 | 流程已定义（见第 4 节） |
| 等保相关技术措施 | 已映射（见第 3 节），剩余项见第 7 节 |

## 2. 检查方法

```bash
# 默认密码与密钥
bash deploy/scripts/check-default-passwords.sh

# 依赖扫描（前端 + Python）
bash deploy/scripts/scan-dependencies.sh

# 后端全量测试（升级依赖后回归）
#   平台：345 个测试通过
#   接入、网关、公共库：通过
```

Java 依赖使用 OSV 数据库（`https://api.osv.dev`）对 `runtimeClasspath` 全量依赖逐包扫描，
并与修复版本比对；扫描口径与结果见第 6 节。

## 3. 等保 2.0 三级相关技术措施

| 控制项 | 实现 | 验证方式 |
|---|---|---|
| 身份鉴别 | JWT Access/Refresh；Refresh 轮换后旧令牌吊销；登录失败锁定；BCrypt 密码哈希；密码策略（≥10 位、≥3 类字符） | IAM 单元测试与登录接口手工验证 |
| 访问控制 | RBAC 权限码；数据权限按项目 + 空间子树；跨项目访问返回 404；控制点位白名单 | 单元测试（多租户过滤、数据权限） |
| 安全审计 | AOP 记录所有写操作（操作人、时间、对象、结果）；审计日志不提供修改接口；控制指令全生命周期审计 | 审计表只读检查、控制流程测试 |
| 入侵防范 | Bean Validation + JSON Schema 校验；MyBatis 参数化 SQL；上传大小限制（Nginx 50 MB）；仅暴露 80/443/8883 | 契约校验、接口测试、`docker compose ps` 端口检查 |
| 数据完整性 | 全链路 TLS 1.2/1.3；网关 mTLS；密码哈希；备份文件校验（`pg_restore --list`、`tar -tzf`） | 证书检查、备份脚本 |
| 数据保密性 | 证书私钥 600；`.env` 600；EMQX Dashboard 仅 127.0.0.1；数据库端口不对外 | `check-default-passwords.sh`、端口检查 |
| 备份恢复 | PostgreSQL（pg_dump/pg_restore）与 TDengine（冷备）脚本；部署后演练 | `docs/deployment.md` 8.3 |
| 剩余风险 | 内部 MQTT 1883 未启用密码认证、开发依赖漏洞、无 WAF/IDS | 见第 7 节 |

## 4. 证书轮换流程

### 4.1 服务端证书（Nginx / EMQX）

1. 到期前 30 天用企业 CA 签发新证书，SAN 覆盖实际访问域名；
2. 备份旧证书：`cp server.crt server.crt.bak-$(date +%F)`，私钥同理；
3. 替换 `$BMS_HOME/certs/server.crt` 与 `server.key`，权限保持 600；
4. 重启入口：`docker compose ... restart web`；
5. EMQX 使用同一套服务端证书，需 `restart emqx`（会短暂断开所有网关，安排在维护窗口）；
6. 验证：浏览器证书链、`openssl s_client -connect host:443`、网关重连。

### 4.2 CA 轮换

1. 生成新 CA，签发新的 server 与全部网关证书；
2. EMQX 的 `cacertfile` 改为“旧 CA + 新 CA”合并的 CA bundle，保证新旧网关都能连接；
3. 分批更新网关证书，确认每个网关重连成功；
4. 全部切换后移除旧 CA，再次重启 EMQX 验证。

### 4.3 网关证书

1. 保持 CN 为 `{projectCode}/{gatewayCode}`，用新 CA 签发；
2. 下发到网关并重载（网关只需重连 MQTT）；
3. 在平台确认网关状态在线、配置版本未变；
4. 旧证书作废：从 CA 侧吊销或从 ACL/网关清单移除；私钥泄露时立即执行本流程。

### 4.4 JWT 密钥

1. 生成新的 64 位十六进制值，写入 `.env` 的 `BMS_JWT_SECRET`；
2. 重启平台核心服务（标准版滚动重启 platform-a/b）；
3. 所有用户需重新登录；旧 Access Token 立即失效；
4. 若怀疑泄露，同时检查审计日志中的异常登录与写操作。

### 4.5 服务密码

| 对象 | 轮换方式 | 影响 |
|---|---|---|
| PostgreSQL | `ALTER USER ... PASSWORD`，同步 `.env` 后重启 platform/ingest | 平台与接入短暂重连 |
| Redis | 修改 `requirepass`，同步 `.env` 后重启相关服务 | 会话与缓存重建 |
| TDengine | `ALTER USER root PASS`，同步 `.env` 后重启 platform/ingest | 查询短暂中断 |
| EMQX Dashboard | Dashboard 或环境变量 `EMQX_DASHBOARD__DEFAULT_PASSWORD` | 仅影响运维登录 |
| MinIO | `mc admin user` 或控制台 | 文件访问短暂中断 |
| 管理员账号 | 用户管理页面修改；遗忘时用 `init-data.sh --reset-password` | 无 |

## 5. 默认密码检查

部署后必须执行：

```bash
bash deploy/scripts/check-default-passwords.sh
```

检查内容：

- `POSTGRES_PASSWORD`、`REDIS_PASSWORD`、`TDENGINE_PASSWORD`、`MINIO_ROOT_PASSWORD`、
  `EMQX_DASHBOARD_PASSWORD`、`BMS_JWT_SECRET` 不能为空；
- 不能等于常见默认值（`postgres`、`taosdata`、`minioadmin`、`public`、`bms_dev_only` 等）；
- 长度要求：JWT ≥32，PostgreSQL/Redis/TDengine ≥12，MinIO ≥8；
- `.env` 权限必须为 600/400；
- 初始管理员密码仍存在时给出告警，提示登录后修改并删除。

`init-deploy.sh` 会为以上字段生成随机值；开发环境 compose 中的 `bms_dev_only` 等值仅用于本机，
不得用于生产。

## 6. 依赖漏洞扫描结果

### 6.1 前端（npm audit）

| 范围 | critical | high | moderate | 结论 |
|---|---:|---:|---:|---|
| 生产依赖（`--omit=dev`） | 0 | 0 | 1 | 通过（ECharts 中危见 7.1） |
| 全部依赖（含 dev） | 3 | 2 | 11 | 仅构建/测试环境，见 7.2 |

### 6.2 Python（pip-audit）

`analytics-service` 虚拟环境：**未发现已知漏洞**。

### 6.3 Java（OSV 扫描 + 版本修复）

基线（Spring Boot 3.3.5）扫描到 39 个受影响组件、162 条漏洞记录，其中包含多个 high/critical
（Spring Framework、Spring Security、Tomcat、Netty、Jackson、Guava 等）。已执行升级：

| 组件 | 升级前 | 升级后 |
|---|---|---|
| Spring Boot | 3.3.5 | 3.5.16 |
| Spring Framework | 6.1.14 | 6.2.19 |
| Spring Security | 6.3.4 | 6.5.11 |
| Tomcat Embed | 10.1.31 | 10.1.63（`resolutionStrategy` 强制） |
| Netty | 4.1.114 | 4.1.137.Final（强制） |
| Jackson | 2.17.2 | 2.21.4 |
| MyBatis-Plus | 3.5.7 | 3.5.19（配套 `mybatis-plus-jsqlparser-4.9`） |

按 OSV 记录中的修复版本逐条比对，基线扫描中的 high/critical 均有对应修复版本且当前版本已满足，
剩余 0 条 high/critical。升级后回归测试：

- `:platform-server:test`：345 个测试通过（1 跳过）；
- `:ingest-service:test`、`:edge-gateway:test`：通过；
- `:shared-lib:test` 无测试源。

> 说明：OSV 复核请求受当前网络限制未完成（API 连接超时），因此“0 剩余”是基于基线扫描结果与
> 修复版本比对得出。CI 必须在新版本上重新执行全量扫描（见第 8 节），并以 CI 结果为准。

## 7. 遗留风险与整改计划

### 7.1 ECharts XSS（中危，生产依赖）

- 影响：ECharts < 6.1.0 在不可信的图表配置/数据下可能触发 XSS；
- 缓解：图表配置仅来自平台管理员与后端受控数据，不接受终端用户任意配置；入口建议增加 CSP；
- 计划：升级到 ECharts 6.x（major，需回归全部图表页面）。

建议在 Nginx 入口增加 CSP（需先验证 Element Plus 与组态 SVG）：

```nginx
add_header Content-Security-Policy "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self' ws: wss:; font-src 'self' data:" always;
```

### 7.2 开发/测试依赖（不进入生产）

| 组件 | 级别 | 影响面 |
|---|---|---|
| vite ≤6.4.5 | critical | 仅 `vite dev` 开发服务器（生产由 Nginx 托管静态文件） |
| vitest / tinypool | critical | 仅测试运行器与 worker |
| jsdom / parse5 | high | 仅 jsdom 测试环境 |

生产镜像构建阶段执行 `npm run build` 后只把 `dist` 复制到 Nginx，不包含上述依赖。
计划：升级 vite 8 / vitest 5 / jsdom 28，并回归前端测试。

### 7.3 内部 MQTT 1883（中危）

- 现状：平台服务通过 compose 内部网络连接 EMQX 1883，未启用密码认证，ACL 按用户名限制主题；
- 缓解：1883 不发布到宿主机，仅同一 compose 网络可达；8883 对网关强制 mTLS；
- 风险：同网络内被攻陷的容器可伪造 `svc-*` 用户名；
- 计划：为平台服务签发客户端证书并支持 Paho TLS（代码改造），或为 1883 启用内置数据库认证。

### 7.4 其他

- 未执行第三方渗透测试与等保测评；
- 未部署 WAF、IDS/IPS、日志集中审计（属部署环境安全建设范围）；
- 备份恢复演练需在首次部署后完成并记录。

## 8. CI 集成建议

```yaml
# 每次合并请求
- npm audit --omit=dev --audit-level=high   # web
- python -m pip_audit                        # analytics-service
- gradle test                                # 后端回归
- node contracts/scripts/validate.mjs        # 契约校验

# 每周定时
- osv-scanner --sbom=build/sbom.json         # 或 OWASP Dependency-Check
- npm audit                                 # 含 dev，跟踪升级计划
```

阻断规则：生产依赖出现 high/critical 时阻断合并；确需例外时记录 CVE、影响面、缓解措施与责任人，
并在下一次迭代修复。
