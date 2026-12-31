[CmdletBinding()]
param(
    [string]$EnvFile = '',
    [switch]$CheckOnly
)

. (Join-Path $PSScriptRoot 'common.ps1')
. (Join-Path $PSScriptRoot 'local-mysql.ps1')

$repoRoot = Get-RepoRoot
$originalLocation = (Get-Location).Path
$envFilePath = Resolve-EnvFilePath -Path $EnvFile -RepoRoot $repoRoot -OriginalLocation $originalLocation

$envLoaded = Import-DotEnv -Path $envFilePath
if (-not $envLoaded) {
    Write-Host "未找到环境变量文件 $envFilePath，将使用当前终端已设置的环境变量。"
}

$localMysql = Get-LocalMysqlConfig
$useLocalDatabase = $false
$dbUrl = Get-ProcessEnvironment 'APP_DB_URL'
if ($localMysql.Enabled) {
    if ([string]::IsNullOrWhiteSpace($dbUrl)) {
        $dbUrl = "jdbc:mysql://127.0.0.1:$($localMysql.Port)/xiaofengzhuxue?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
        [Environment]::SetEnvironmentVariable('APP_DB_URL', $dbUrl, 'Process')
    }
    if ($dbUrl -match "(?i)(?:127\.0\.0\.1|localhost):$($localMysql.Port)(?:/|\?|$)") {
        $useLocalDatabase = $true
    } else {
        Write-Host "提示：APP_LOCAL_MYSQL 已启用，但 APP_DB_URL 不指向本地端口 $($localMysql.Port)，将使用 APP_DB_URL 指定的数据库。"
    }
}
if ($useLocalDatabase) {
    Set-ProcessEnvironmentDefault -Name 'APP_DB_USER' -Value 'xiaofeng'
}

$jdkHome = Get-ProcessEnvironment 'JAVA_HOME'
$mvnPath = Assert-Command 'mvn' '请安装 Maven 3.9 并确保 mvn 在 PATH 中。'
Assert-Jdk21
Assert-RequiredEnvironment -Names @('APP_DB_PASSWORD') -EnvFilePath $envFilePath

$dbUser = Get-ProcessEnvironment 'APP_DB_USER'
$dbPassword = Get-ProcessEnvironment 'APP_DB_PASSWORD'
$databaseName = 'xiaofengzhuxue'
if ($dbUrl -match '^jdbc:mysql://[^/]+/([^?]+)') {
    $databaseName = $Matches[1]
}
if ($useLocalDatabase) {
    if ($CheckOnly) {
        $mysqlBinDirectory = Find-MysqlBinDirectory
        Write-Host "本地 MySQL：启动后端时会自动使用 $($localMysql.DataDir)（127.0.0.1:$($localMysql.Port)/$databaseName）。"
    } else {
        Initialize-LocalMysql -DataDir $localMysql.DataDir -Port $localMysql.Port -Database $databaseName -User $dbUser -Password $dbPassword
    }
}

$adminUsername = Get-ProcessEnvironment 'APP_ADMIN_USERNAME'
$adminPassword = Get-ProcessEnvironment 'APP_ADMIN_PASSWORD'
if ([string]::IsNullOrWhiteSpace($adminUsername) -ne [string]::IsNullOrWhiteSpace($adminPassword)) {
    throw 'APP_ADMIN_USERNAME 和 APP_ADMIN_PASSWORD 需要同时设置。'
}
if ([string]::IsNullOrWhiteSpace($adminUsername)) {
    Write-Warning '未设置 APP_ADMIN_USERNAME / APP_ADMIN_PASSWORD；首次建库不会创建系统管理员账号。'
}

$centerUsername = Get-ProcessEnvironment 'APP_CENTER_USERNAME'
$centerPassword = Get-ProcessEnvironment 'APP_CENTER_PASSWORD'
if ([string]::IsNullOrWhiteSpace($centerUsername) -ne [string]::IsNullOrWhiteSpace($centerPassword)) {
    throw 'APP_CENTER_USERNAME 和 APP_CENTER_PASSWORD 需要同时设置。'
}

Set-ProcessEnvironmentDefault -Name 'APP_COOKIE_SECURE' -Value 'false'
$cookieSecure = Get-ProcessEnvironment 'APP_COOKIE_SECURE'
if ($cookieSecure -ne 'false') {
    Write-Host "提示：当前 APP_COOKIE_SECURE=$cookieSecure。本机通过 HTTP 访问前端开发站时，登录 Cookie 需要设置为 false。"
}

$backendPort = Get-BackendPort
Assert-PortAvailable -Port $backendPort -Label '后端'

if ($CheckOnly) {
    Write-Host "后端检查通过：JDK 21、Maven、环境变量和端口 $backendPort 均可用。"
    if ($useLocalDatabase) {
        Write-Host "数据库：本地 MySQL（127.0.0.1:$($localMysql.Port)/$databaseName，自动启动）"
    } elseif (-not [string]::IsNullOrWhiteSpace((Get-ProcessEnvironment 'APP_DB_URL'))) {
        Write-Host '数据库：APP_DB_URL 指定的 MySQL'
    } else {
        Write-Host '数据库：默认本机 MySQL（127.0.0.1:3306/xiaofengzhuxue）'
    }
    return
}

if ($jdkHome) {
    Write-Host "JDK：$jdkHome"
}
Write-Host "启动后端：http://localhost:$backendPort"
Write-Host "接口文档：http://localhost:$backendPort/swagger-ui/index.html"
Write-Host '按 Ctrl+C 停止后端。'

Push-Location -LiteralPath $repoRoot
try {
    & $mvnPath '-f' 'backend/pom.xml' 'spring-boot:run'
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}
if ($exitCode -ne 0) {
    Write-Warning "后端已停止（Maven 退出码 $exitCode）。如果不是你手动停止的，请查看上方日志。"
}
