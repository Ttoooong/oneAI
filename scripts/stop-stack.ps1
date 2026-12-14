$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 停止 scripts\start-stack.ps1 启动的后端与前端进程
$targets = @("java", "node")

foreach ($name in $targets) {
    Get-Process -Name $name -ErrorAction SilentlyContinue |
        Where-Object {
            $path = $_.Path
            $path -and ($path -like "*java*" -or $path -like "*node*")
        } |
        ForEach-Object {
            # 只停掉命令行包含 oneai 的进程，避免误杀其他 java/node
            $cmd = (Get-CimInstance Win32_Process -Filter "ProcessId = $($_.Id)").CommandLine
            if ($cmd -like "*oneai*" -or $cmd -like "*oneai-bootstrap*") {
                Stop-Process -Id $_.Id -Force
                Write-Host "stopped $($_.ProcessName) pid=$($_.Id)"
            }
        }
}

Write-Host "done"
