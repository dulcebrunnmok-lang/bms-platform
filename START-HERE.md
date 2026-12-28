# 从这里开始（新电脑 / 第一次运行）

这个仓库可以整目录复制到另一台电脑，按下面三步即可跑起来并让 Trae 接手。

## 0. 前置

- Docker Desktop（启用 WSL2）
- Node.js 20+（只改前端时需要）
- Git（可选，用于提交与同步）
- Trae（用“打开文件夹”打开本目录）
- 建议仓库放在纯英文路径，如 `D:\code\bms-platform`

## 1. 一键启动

在本目录打开 PowerShell 执行：

```powershell
powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1
```

脚本会自动完成：检查 Docker → 生成 `deploy/compose/.env.local`（随机密码，已存在则复用）→ 构建 4 个镜像 → 启动全部容器 → 初始化首个项目与管理员 → 打印访问地址与账号。

首次约 5-10 分钟（主要花在构建镜像）；之后重跑可加 `-SkipBuild` 秒级启动。

## 2. 交给 Trae 执行（可直接复制）

> 请执行仓库根目录的 `deploy/scripts/dev-up.ps1` 完成本地部署（先确认 Docker Desktop 已启动）；成功后告诉我访问地址、管理员账号和初始密码，并验证 http://localhost:8088 能正常登录。若构建或启动失败，请定位原因并修复后重试。

## 3. 验证与开发

| 校验项 | 命令 |
| --- | --- |
| 服务状态 | `docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml ps` |
| 前端构建 | `cd web; npm run build` |
| 前端单测（基线 26 文件 / 173 项） | `cd web; npm run test` |
| 前端 lint | `cd web; npm run lint` |
| 后端构建（含 ArchUnit） | `./gradlew build` |

改代码前请让 Trae 读 [AGENTS.md](AGENTS.md) 与 `.trae/rules/`，提交按 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 常见问题

| 现象 | 处理 |
| --- | --- |
| `Docker 未运行` | 启动 Docker Desktop，等待状态变为 Running |
| 端口被占用（8088/5432/6030/6041） | 关掉占用进程，或改 `.env.local` 里对应端口 |
| 想彻底重来（清空数据） | `docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml down -v`，再执行脚本 |
| 已有镜像、只想重启 | `powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1 -SkipBuild` |
| 登录提示无账号 | 说明数据库是全新的但未初始化：`bash deploy/scripts/init-data.sh --edition local --env-file deploy/compose/.env.local` |
