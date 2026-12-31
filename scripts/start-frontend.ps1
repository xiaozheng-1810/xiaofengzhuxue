[CmdletBinding()]
param(
    [string]$EnvFile = '',
    [switch]$CheckOnly
)

. (Join-Path $PSScriptRoot 'common.ps1')

$repoRoot = Get-RepoRoot
$originalLocation = (Get-Location).Path
$envFilePath = Resolve-EnvFilePath -Path $EnvFile -RepoRoot $repoRoot -OriginalLocation $originalLocation

$envLoaded = Import-DotEnv -Path $envFilePath
if (-not $envLoaded) {
    Write-Host "未找到环境变量文件 $envFilePath，将使用当前终端已设置的环境变量。"
}

Assert-Node2425
$pnpmPath = Assert-Pnpm

$backendPort = Get-BackendPort
$apiTarget = Get-ProcessEnvironment 'APP_DEV_API_TARGET'
if ([string]::IsNullOrWhiteSpace($apiTarget)) {
    $apiTarget = "http://127.0.0.1:$backendPort"
    Set-ProcessEnvironmentDefault -Name 'APP_DEV_API_TARGET' -Value $apiTarget
} else {
    $apiTarget = $apiTarget.Trim()
    if ($apiTarget -notmatch '^https?://') {
        throw "APP_DEV_API_TARGET 需要以 http:// 或 https:// 开头（当前：$apiTarget）。"
    }
}

Assert-PortAvailable -Port 5173 -Label '电脑后台'
Assert-PortAvailable -Port 5174 -Label '手机 H5'

$dependencyPaths = @(
    (Join-Path $repoRoot 'frontend\node_modules'),
    (Join-Path $repoRoot 'frontend\admin\node_modules'),
    (Join-Path $repoRoot 'frontend\h5\node_modules')
)
$missingDependencies = @($dependencyPaths | Where-Object { -not (Test-Path -LiteralPath $_ -PathType Container) })

if ($CheckOnly) {
    Write-Host "前端检查通过：Node.js、pnpm、端口 5173/5174 均可用，API 代理目标为 $apiTarget。"
    if ($missingDependencies.Count -gt 0) {
        Write-Host '前端依赖尚未安装，正式启动时会先执行 pnpm --dir frontend install --frozen-lockfile。'
    }
    return
}

if ($missingDependencies.Count -gt 0) {
    Write-Host '未检测到完整的前端依赖，正在安装（pnpm --dir frontend install --frozen-lockfile）...'
    Push-Location -LiteralPath $repoRoot
    try {
        & $pnpmPath '--dir' 'frontend' 'install' '--frozen-lockfile'
        $installExitCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    if ($installExitCode -ne 0) {
        throw "前端依赖安装失败（pnpm 退出码 $installExitCode）。请查看上方日志。"
    }
}

Write-Host "API 代理目标：$apiTarget"
Write-Host '启动前端：'
Write-Host '  电脑后台：http://localhost:5173/admin/'
Write-Host '  手机 H5 ：http://localhost:5174/h5/'
Write-Host '按 Ctrl+C 停止前端。'

Push-Location -LiteralPath $repoRoot
try {
    & $pnpmPath '--dir' 'frontend' '--filter' '@xiaofeng/admin' '--filter' '@xiaofeng/h5' '--parallel' '--stream' 'dev'
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}
if ($exitCode -ne 0) {
    Write-Warning "前端已停止（pnpm 退出码 $exitCode）。如果不是你手动停止的，请查看上方日志。"
}
