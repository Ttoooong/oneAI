$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 仓库根目录由脚本自身位置推导，不再写死 T:\coding\... 这类绝对路径：
# 换机器或换目录后该脚本依然可用。
$root = Split-Path -Parent $PSScriptRoot
$mvn = "mvn.cmd"
$outFile = Join-Path $root "mvn-out.txt"
$errFile = Join-Path $root "mvn-err.txt"

$proc = Start-Process -FilePath $mvn `
    -ArgumentList "-s", (Join-Path $root ".mvn\settings.xml"), "-f", (Join-Path $root "pom.xml"), "-B", "package" `
    -RedirectStandardOutput $outFile `
    -RedirectStandardError $errFile `
    -WorkingDirectory $root `
    -WindowStyle Hidden `
    -PassThru

$proc.WaitForExit(900000) | Out-Null
Write-Host ("exit code: " + $proc.ExitCode)

Get-Content $outFile -Encoding UTF8 | Select-String -Pattern "Tests run|BUILD|FAILURE|ERROR" | Select-Object -Last 30
Get-Content $errFile -Encoding UTF8 | Select-Object -Last 20
