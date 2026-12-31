[CmdletBinding()]
param(
    [string]$EnvFile = '',
    [switch]$OpenBrowser
)

. (Join-Path $PSScriptRoot 'common.ps1')

$repoRoot = Get-RepoRoot
$originalLocation = (Get-Location).Path
$envFilePath = Resolve-EnvFilePath -Path $EnvFile -RepoRoot $repoRoot -OriginalLocation $originalLocation
$backendScript = Join-Path $PSScriptRoot 'start-backend.ps1'
$frontendScript = Join-Path $PSScriptRoot 'start-frontend.ps1'

# 先在当前进程完成检查，避免打开两个无法正常工作的窗口。
& $backendScript -EnvFile $envFilePath -CheckOnly
& $frontendScript -EnvFile $envFilePath -CheckOnly

$shellPath = (Get-Process -Id $PID).Path
$backendArgs = "-NoProfile -ExecutionPolicy Bypass -NoExit -File `"$backendScript`" -EnvFile `"$envFilePath`""
$frontendArgs = "-NoProfile -ExecutionPolicy Bypass -NoExit -File `"$frontendScript`" -EnvFile `"$envFilePath`""

$backendProcess = Start-Process -FilePath $shellPath -ArgumentList $backendArgs -WorkingDirectory $repoRoot -PassThru
$frontendProcess = Start-Process -FilePath $shellPath -ArgumentList $frontendArgs -WorkingDirectory $repoRoot -PassThru

$backendPort = Get-BackendPort
$frontendUrls = @('http://localhost:5173/admin/', 'http://localhost:5174/h5/')
Write-Host "已在新窗口启动后端（PID $($backendProcess.Id)）：http://localhost:$backendPort"
Write-Host "已在新窗口启动前端（PID $($frontendProcess.Id)）："
Write-Host '  电脑后台：http://localhost:5173/admin/'
Write-Host '  手机 H5 ：http://localhost:5174/h5/'

if ($OpenBrowser) {
    Write-Host '等待服务就绪后打开浏览器（最多 150 秒）...'
    $deadline = (Get-Date).AddSeconds(150)
    $ready = $false
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 2
        $allUp = $true
        foreach ($url in @("http://127.0.0.1:$backendPort/api/posts") + $frontendUrls) {
            try {
                $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
                if ($response.StatusCode -ne 200) {
                    $allUp = $false
                    break
                }
            } catch {
                $allUp = $false
                break
            }
        }
        if ($allUp) {
            $ready = $true
            break
        }
    }
    if (-not $ready) {
        Write-Warning '等待超时，服务可能仍在启动；已先打开浏览器，请稍候刷新或查看两个新窗口的日志。'
    }
    foreach ($url in $frontendUrls) {
        Start-Process $url
    }
}
Write-Host '在对应窗口按 Ctrl+C 停止服务，或直接关闭窗口。'
