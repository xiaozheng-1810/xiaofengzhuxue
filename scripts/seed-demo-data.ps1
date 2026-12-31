[CmdletBinding()]
param(
    [switch]$SkipAi,
    [switch]$CheckOnly
)

. (Join-Path $PSScriptRoot 'common.ps1')

$repoRoot = Get-RepoRoot
$python = Assert-Command 'python' '请安装 Python 3 并确保 python 在 PATH 中。'
$seedScript = Join-Path $PSScriptRoot 'seed-demo-data.py'

if ($CheckOnly) {
    Write-Host "演示数据脚本：$seedScript"
    Write-Host '运行前需要后端已启动并完成 Flyway 迁移。'
    return
}

Write-Host '正在生成演示数据（约 1~3 分钟）。请保持后端运行。'
Write-Host '完成后所有演示账号密码均为：123456'
$seedArgs = @($seedScript)
if ($SkipAi) {
    $seedArgs += '--skip-ai'
}
& $python @seedArgs
$exitCode = $LASTEXITCODE
if ($exitCode -ne 0) {
    Write-Warning "演示数据生成失败（退出码 $exitCode）。如果不是手动停止的，请查看上方日志。"
    exit $exitCode
}
Write-Host ''
Write-Host '演示数据已生成。可双击“启动全部.bat”启动应用，然后在登录页使用以下账号：'
Write-Host '  管理员    admin / admin2        密码 123456'
Write-Host '  资助中心  center / center2      密码 123456'
Write-Host '  学生      stu01 ~ stu12        密码 123456'
Write-Host '  用工方    emp01 ~ emp08        密码 123456'
