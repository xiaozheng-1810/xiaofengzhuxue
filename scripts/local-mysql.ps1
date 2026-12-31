function Test-TruthyValue {
    param([string]$Value)
    return ($Value -match '^(1|true|yes|on|auto)$')
}

function Get-LocalMysqlConfig {
    $repoRoot = Get-RepoRoot
    $enabled = Test-TruthyValue (Get-ProcessEnvironment 'APP_LOCAL_MYSQL')
    $port = 33306
    $rawPort = Get-ProcessEnvironment 'APP_LOCAL_MYSQL_PORT'
    if (-not [string]::IsNullOrWhiteSpace($rawPort)) {
        $parsed = 0
        if (-not [int]::TryParse($rawPort, [ref]$parsed) -or $parsed -lt 1024 -or $parsed -gt 65535) {
            throw "APP_LOCAL_MYSQL_PORT 不是有效端口：$rawPort"
        }
        $port = $parsed
    }
    $dataDir = Join-Path $repoRoot 'data\local-mysql'
    $rawDir = Get-ProcessEnvironment 'APP_LOCAL_MYSQL_DIR'
    if (-not [string]::IsNullOrWhiteSpace($rawDir)) {
        if ([System.IO.Path]::IsPathRooted($rawDir)) {
            $dataDir = [System.IO.Path]::GetFullPath($rawDir)
        } else {
            $dataDir = [System.IO.Path]::GetFullPath((Join-Path $repoRoot $rawDir))
        }
    }
    return [pscustomobject]@{ Enabled = $enabled; Port = $port; DataDir = $dataDir }
}

function Find-MysqlBinDirectory {
    $commands = @(Get-Command 'mysqld.exe', 'mysqld' -ErrorAction SilentlyContinue)
    foreach ($command in $commands) {
        if ($command -and $command.Source) {
            $directory = Split-Path -Parent $command.Source
            if ((Test-Path -LiteralPath (Join-Path $directory 'mysqld.exe')) -and
                (Test-Path -LiteralPath (Join-Path $directory 'mysql.exe'))) {
                return $directory
            }
        }
    }
    $roots = @("$env:ProgramFiles\MySQL", "${env:ProgramFiles(x86)}\MySQL")
    foreach ($root in $roots) {
        if (-not (Test-Path -LiteralPath $root)) {
            continue
        }
        $candidates = @(Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending)
        foreach ($candidate in $candidates) {
            $bin = Join-Path $candidate.FullName 'bin'
            if ((Test-Path -LiteralPath (Join-Path $bin 'mysqld.exe')) -and
                (Test-Path -LiteralPath (Join-Path $bin 'mysql.exe'))) {
                return $bin
            }
        }
    }
    throw '未找到 MySQL 8（mysqld.exe / mysql.exe）。请安装 MySQL 8.0 或 8.4，或将其 bin 目录加入 PATH。'
}

function Get-LastLogLines {
    param(
        [string]$Path,
        [int]$Count = 12
    )
    if (-not (Test-Path -LiteralPath $Path)) {
        return ''
    }
    return ((Get-Content -LiteralPath $Path -Tail $Count -ErrorAction SilentlyContinue) -join [Environment]::NewLine)
}

function Initialize-LocalMysql {
    param(
        [string]$DataDir,
        [int]$Port,
        [string]$Database,
        [string]$User,
        [string]$Password
    )

    if ($Database -notmatch '^[A-Za-z0-9_]+$') {
        throw "本地 MySQL 数据库名无效：$Database"
    }
    if ($User -notmatch '^[A-Za-z0-9_]+$') {
        throw "本地 MySQL 用户名无效：$User"
    }
    if ([string]::IsNullOrWhiteSpace($Password)) {
        throw '本地 MySQL 需要设置 APP_DB_PASSWORD。'
    }

    $binDir = Find-MysqlBinDirectory
    $mysqld = Join-Path $binDir 'mysqld.exe'
    $mysql = Join-Path $binDir 'mysql.exe'

    $isListening = @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue).Count -gt 0
    if (-not $isListening) {
        $initialized = Test-Path -LiteralPath (Join-Path $DataDir 'mysql')
        if (-not $initialized) {
            Write-Host "首次运行：正在初始化本地 MySQL 数据目录 $DataDir ..."
            $dataParent = Split-Path -Parent $DataDir
            if (-not (Test-Path -LiteralPath $dataParent)) {
                New-Item -ItemType Directory -Path $dataParent -Force | Out-Null
            }
            # --initialize 要求数据目录为空；日志不能写进数据目录。
            $initLog = Join-Path $dataParent 'local-mysql-initialize.log'
            $previous = $ErrorActionPreference
            try {
                $ErrorActionPreference = 'Continue'
                & $mysqld '--initialize-insecure' "--datadir=$DataDir" '--console' *> $initLog
                $initExitCode = $LASTEXITCODE
            } finally {
                $ErrorActionPreference = $previous
            }
            if ($initExitCode -ne 0) {
                throw "本地 MySQL 初始化失败（退出码 $initExitCode）。$(Get-LastLogLines $initLog)"
            }
        }

        Write-Host "正在启动本地 MySQL（127.0.0.1:$Port，数据目录 $DataDir）..."
        $stdoutLog = Join-Path $DataDir 'mysqld-stdout.log'
        $stderrLog = Join-Path $DataDir 'mysqld-stderr.log'
        $arguments = @(
            "--datadir=$DataDir",
            "--port=$Port",
            '--bind-address=127.0.0.1',
            '--mysqlx=0',
            '--character-set-server=utf8mb4',
            '--collation-server=utf8mb4_0900_ai_ci',
            '--default-time-zone=+00:00',
            '--log-bin-trust-function-creators=ON',
            '--console'
        )
        $serverProcess = Start-Process -FilePath $mysqld -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog
        $deadline = (Get-Date).AddSeconds(45)
        $ready = $false
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Milliseconds 500
            if ($serverProcess.HasExited) {
                break
            }
            if (@(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue).Count -gt 0) {
                $ready = $true
                break
            }
        }
        if (-not $ready) {
            throw "本地 MySQL 启动失败（端口 $Port）。$(Get-LastLogLines $stderrLog)"
        }
    }

    $escapedPassword = $Password.Replace('\', '\\').Replace("'", "''")
    $setupSql = @"
CREATE DATABASE IF NOT EXISTS ``$Database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS '$User'@'%' IDENTIFIED BY '$escapedPassword';
ALTER USER '$User'@'%' IDENTIFIED BY '$escapedPassword';
GRANT ALL PRIVILEGES ON ``$Database``.* TO '$User'@'%';
FLUSH PRIVILEGES;
"@
    $previous = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $setupOutput = @(& $mysql '--protocol=TCP' '-h' '127.0.0.1' "-P$Port" '-u' 'root' '--default-character-set=utf8mb4' '-e' $setupSql 2>&1)
        $setupExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($setupExitCode -ne 0) {
        throw "本地 MySQL 初始化数据库或账号失败（端口 $Port 可能被其他程序占用）。$($setupOutput -join [Environment]::NewLine)"
    }

    $previousMysqlPwd = [Environment]::GetEnvironmentVariable('MYSQL_PWD', 'Process')
    try {
        $ErrorActionPreference = 'Continue'
        [Environment]::SetEnvironmentVariable('MYSQL_PWD', $Password, 'Process')
        $verifyOutput = @(& $mysql '--protocol=TCP' '-h' '127.0.0.1' "-P$Port" '-u' $User '-D' $Database '--default-character-set=utf8mb4' '-N' '-e' 'SELECT 1;' 2>&1)
        $verifyExitCode = $LASTEXITCODE
    } finally {
        [Environment]::SetEnvironmentVariable('MYSQL_PWD', $previousMysqlPwd, 'Process')
        $ErrorActionPreference = $previous
    }
    if ($verifyExitCode -ne 0 -or ($verifyOutput -join '').Trim() -ne '1') {
        throw "本地 MySQL 已启动，但应用账号无法连接 $Database。$($verifyOutput -join [Environment]::NewLine)"
    }
    Write-Host "本地 MySQL 已就绪：127.0.0.1:$Port/$Database，应用账号 $User。"
}
