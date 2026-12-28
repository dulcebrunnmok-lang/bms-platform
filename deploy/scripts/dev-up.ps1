# 一键本地启动（Windows / PowerShell）
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1
#   powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1 -SkipBuild   # 复用已构建镜像，仅启动
#   powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1 -SkipData    # 跳过初始账号初始化
#
# 完成：检查 Docker → 生成/复用 .env.local（随机密码）→ 构建 4 个镜像 → 启动全部服务
#       → 初始化首个项目与管理员 → 输出访问地址与账号。
# 幂等：重复执行不会覆盖已有 .env.local，也不会重复创建管理员。

param(
    [switch]$SkipBuild,
    [switch]$SkipData
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Set-Location $root

$envFile = 'deploy/compose/.env.local'
$composeFile = 'deploy/compose/docker-compose.local.yml'

function Write-Step([string]$text) {
    Write-Host ""
    Write-Host "==> $text" -ForegroundColor Cyan
}

function New-Secret([int]$length = 24) {
    $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $bytes = New-Object 'byte[]' $length
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $rng.Dispose()
    return (-join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] }))
}

function Set-EnvValue([string]$path, [string]$key, [string]$value) {
    $pattern = '^\s*' + [regex]::Escape($key) + '='
    $lines = @(Get-Content -Path $path)
    $found = $false
    $out = foreach ($line in $lines) {
        if ($line -match $pattern) {
            $found = $true
            "$key=$value"
        } else {
            $line
        }
    }
    if (-not $found) {
        $out = @($out) + "$key=$value"
    }
    Set-Content -Path $path -Value $out -Encoding UTF8
}

function Get-EnvValue([string]$path, [string]$key) {
    $pattern = '^\s*' + [regex]::Escape($key) + '=(.*)$'
    $match = Select-String -Path $path -Pattern $pattern | Select-Object -Last 1
    if ($null -eq $match) {
        return $null
    }
    return $match.Matches[0].Groups[1].Value.Trim()
}

Write-Step '检查 Docker'
docker info 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw 'Docker 未运行：请先启动 Docker Desktop（需启用 WSL2），再重新执行本脚本。'
}

Write-Step '准备环境变量'
if (-not (Test-Path $envFile)) {
    Copy-Item 'deploy/compose/.env.example' $envFile
    foreach ($key in @('POSTGRES_PASSWORD', 'REDIS_PASSWORD', 'TDENGINE_PASSWORD',
            'EMQX_NODE_COOKIE', 'EMQX_DASHBOARD_PASSWORD', 'MINIO_ROOT_PASSWORD',
            'BMS_INIT_ADMIN_PASSWORD')) {
        Set-EnvValue $envFile $key (New-Secret)
    }
    Set-EnvValue $envFile 'BMS_JWT_SECRET' (New-Secret 48)
    Write-Host "已生成 $envFile（含随机密码）"
} else {
    Write-Host "复用已有 $envFile"
}
$version = Get-EnvValue $envFile 'BMS_VERSION'
if ([string]::IsNullOrWhiteSpace($version)) {
    $version = '1.0.0'
    Set-EnvValue $envFile 'BMS_VERSION' $version
}

$images = @(
    @{ Dockerfile = 'web/Dockerfile'; Tag = "bms/web:$version" },
    @{ Dockerfile = 'platform-server/Dockerfile'; Tag = "bms/platform-server:$version" },
    @{ Dockerfile = 'ingest-service/Dockerfile'; Tag = "bms/ingest-service:$version" },
    @{ Dockerfile = 'analytics-service/Dockerfile'; Tag = "bms/analytics-service:$version" }
)

if ($SkipBuild) {
    Write-Step '跳过镜像构建（-SkipBuild）'
} else {
    Write-Step "构建镜像（版本 $version，首次约 5-10 分钟）"
    $env:DOCKER_BUILDKIT = '0'
    foreach ($image in $images) {
        Write-Host "  - $($image.Tag)"
        docker build -f $image.Dockerfile -t $image.Tag .
        if ($LASTEXITCODE -ne 0) {
            throw "镜像构建失败：$($image.Tag)"
        }
    }
}

Write-Step '启动服务'
docker compose --env-file $envFile -f $composeFile up -d --wait --wait-timeout 600
if ($LASTEXITCODE -ne 0) {
    throw '容器启动失败：执行 docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml logs 查看原因。'
}

if ($SkipData) {
    Write-Step '跳过初始账号初始化（-SkipData）'
} else {
    Write-Step '初始化项目与管理员（幂等）'
    $bash = Get-Command bash.exe -ErrorAction SilentlyContinue
    if ($null -eq $bash) {
        $bash = Get-Command bash -ErrorAction SilentlyContinue
    }
    if ($null -ne $bash) {
        & $bash.Source 'deploy/scripts/init-data.sh' '--edition' 'local' '--env-file' $envFile
        if ($LASTEXITCODE -ne 0) {
            Write-Warning '初始化脚本返回非零退出码，若管理员已存在可忽略。'
        }
    } else {
        Write-Warning '未找到 bash（Git Bash）。跳过账号初始化；安装 Git for Windows 后执行：bash deploy/scripts/init-data.sh --edition local --env-file deploy/compose/.env.local'
    }
}

$adminUser = Get-EnvValue $envFile 'BMS_INIT_ADMIN_USERNAME'
$adminPassword = Get-EnvValue $envFile 'BMS_INIT_ADMIN_PASSWORD'
$projectCode = Get-EnvValue $envFile 'BMS_PROJECT_CODE'

Write-Step '完成'
Write-Host '访问地址：http://localhost:8088'
if (-not [string]::IsNullOrWhiteSpace($projectCode)) {
    Write-Host "示例项目：$projectCode"
}
if (-not [string]::IsNullOrWhiteSpace($adminUser)) {
    Write-Host "管理员账号：$adminUser"
}
if (-not [string]::IsNullOrWhiteSpace($adminPassword)) {
    Write-Host "初始密码：$adminPassword（首次登录后请在“用户管理”中修改）"
}
Write-Host ''
Write-Host '常用命令：'
Write-Host "  docker compose --env-file $envFile -f $composeFile ps"
Write-Host "  docker compose --env-file $envFile -f $composeFile logs -f platform"
Write-Host "  docker compose --env-file $envFile -f $composeFile down"
