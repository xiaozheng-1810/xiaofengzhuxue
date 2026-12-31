Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Get-RepoRoot {
    return (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
}

function Resolve-EnvFilePath {
    param(
        [string]$Path,
        [string]$RepoRoot,
        [string]$OriginalLocation
    )

    if ([string]::IsNullOrWhiteSpace($Path)) {
        return [System.IO.Path]::GetFullPath((Join-Path $RepoRoot '.env'))
    }
    if ([System.IO.Path]::IsPathRooted($Path)) {
        return [System.IO.Path]::GetFullPath($Path)
    }
    return [System.IO.Path]::GetFullPath((Join-Path $OriginalLocation $Path))
}

function Import-DotEnv {
    param([string]$Path)

    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        return $false
    }

    $lineNumber = 0
    foreach ($rawLine in [System.IO.File]::ReadAllLines($Path)) {
        $lineNumber++
        $line = $rawLine.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith('#')) {
            continue
        }
        $separator = $line.IndexOf('=')
        if ($separator -le 0) {
            throw "环境变量文件格式无效（第 $lineNumber 行）：$Path"
        }
        $key = $line.Substring(0, $separator).Trim()
        $value = $line.Substring($separator + 1).Trim()
        if ($key -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
            throw "环境变量名无效（第 $lineNumber 行）：$Path"
        }
        if ($value.Length -ge 2) {
            $first = $value[0]
            $last = $value[$value.Length - 1]
            if (($first -eq '"' -and $last -eq '"') -or ($first -eq "'" -and $last -eq "'")) {
                $value = $value.Substring(1, $value.Length - 2)
            }
        }
        # 进程环境中已经明确设置的变量优先于 .env 文件。
        if ($null -eq [Environment]::GetEnvironmentVariable($key, 'Process')) {
            [Environment]::SetEnvironmentVariable($key, $value, 'Process')
        }
    }
    return $true
}

function Get-ProcessEnvironment {
    param([string]$Name)
    return [Environment]::GetEnvironmentVariable($Name, 'Process')
}

function Set-ProcessEnvironmentDefault {
    param(
        [string]$Name,
        [string]$Value
    )
    if ([string]::IsNullOrWhiteSpace((Get-ProcessEnvironment $Name))) {
        [Environment]::SetEnvironmentVariable($Name, $Value, 'Process')
    }
}

function Assert-RequiredEnvironment {
    param(
        [string[]]$Names,
        [string]$EnvFilePath
    )

    $missing = @()
    foreach ($name in $Names) {
        if ([string]::IsNullOrWhiteSpace((Get-ProcessEnvironment $name))) {
            $missing += $name
        }
    }
    if ($missing.Count -gt 0) {
        $list = $missing -join '、'
        throw "缺少必需的环境变量：$list。请在 $EnvFilePath 中设置（可从 .env.example 复制），或先在当前终端设置后再运行。"
    }
}

function Assert-Command {
    param(
        [string]$Name,
        [string]$Hint
    )

    $command = Get-Command $Name -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $command) {
        throw "未找到 $Name。$Hint"
    }
    return $command.Source
}

function Assert-Jdk21 {
    $javaHome = Get-ProcessEnvironment 'JAVA_HOME'
    if (-not [string]::IsNullOrWhiteSpace($javaHome)) {
        $javaPath = Join-Path $javaHome 'bin\java.exe'
        if (-not (Test-Path -LiteralPath $javaPath -PathType Leaf)) {
            throw "JAVA_HOME 下未找到 bin\java.exe：$javaHome。请将 JAVA_HOME 设置为 JDK 21。"
        }
    } else {
        $javaPath = Assert-Command 'java' '请安装 JDK 21 并将 JAVA_HOME 设置为 JDK 21 的安装目录。'
    }

    $previous = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $versionLine = (& $javaPath -version 2>&1 | Select-Object -First 1 | Out-String).Trim()
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($versionLine -notmatch 'version "(\d+)') {
        throw "无法识别 Java 版本：$versionLine。需要 JDK 21。"
    }
    if ([int]$Matches[1] -ne 21) {
        throw "需要 JDK 21（当前为 $versionLine）。请将 JAVA_HOME 设置为 JDK 21 后重试。"
    }
}

function Assert-Node2425 {
    $nodePath = Assert-Command 'node' '请安装 Node.js 24.15.x，或切换到项目要求的版本。'
    $versionText = (& $nodePath --version | Select-Object -First 1 | Out-String).Trim()
    if ($versionText -notmatch '^v(\d+)\.(\d+)') {
        throw "无法识别 Node.js 版本：$versionText。需要 Node.js 24.15.x 或 24.x。"
    }
    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    if ($major -ne 24 -or $minor -lt 15) {
        throw "需要 Node.js >=24.15.0 且 <25（当前 $versionText）。"
    }
}

function Assert-Pnpm {
    $pnpmPath = Assert-Command 'pnpm' '请安装 pnpm 12.18 并确保 pnpm 在 PATH 中。'
    $versionText = (& $pnpmPath --version | Select-Object -First 1 | Out-String).Trim()
    if ($versionText -notmatch '^(\d+)\.(\d+)') {
        throw "无法识别 pnpm 版本：$versionText。需要 pnpm 12.18。"
    }
    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    if ($major -ne 12 -or $minor -lt 18) {
        throw "需要 pnpm 12.18 或兼容的 12.x（当前 $versionText）。"
    }
    return $pnpmPath
}

function Get-BackendPort {
    $rawPort = Get-ProcessEnvironment 'APP_PORT'
    if ([string]::IsNullOrWhiteSpace($rawPort)) {
        return 8080
    }
    $port = 0
    if (-not [int]::TryParse($rawPort, [ref]$port) -or $port -lt 1 -or $port -gt 65535) {
        throw "APP_PORT 不是有效端口：$rawPort"
    }
    return $port
}

function Assert-PortAvailable {
    param(
        [int]$Port,
        [string]$Label
    )

    $listeners = @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue)
    if ($listeners.Count -eq 0) {
        return
    }
    $owners = @()
    foreach ($processId in ($listeners | Select-Object -ExpandProperty OwningProcess -Unique)) {
        $process = Get-Process -Id $processId -ErrorAction SilentlyContinue
        if ($null -ne $process) {
            $owners += "$($process.ProcessName)(PID $processId)"
        } else {
            $owners += "PID $processId"
        }
    }
    throw "$Label 端口 $Port 已被占用：$($owners -join '、')。请先停止占用该端口的进程。"
}
