$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 路径从脚本自身位置推导，避免写死某台开发机的目录布局
$root = Split-Path -Parent $PSScriptRoot
$outFile = Join-Path $root "mvn-out.txt"
$errFile = Join-Path $root "mvn-err.txt"

# 优先用仓库自带的 Maven Wrapper；没有则回退到 PATH 上的 mvn
$wrapper = Join-Path $root "mvnw.cmd"
if (Test-Path $wrapper) {
    $mvn = $wrapper
    $mvnArgs = @("-f", (Join-Path $root "pom.xml"), "-B", "package")
} else {
    $mvn = "mvn.cmd"
    $mvnArgs = @("-f", (Join-Path $root "pom.xml"), "-B", "package")
}

$proc = Start-Process -FilePath $mvn `
    -ArgumentList $mvnArgs `
    -RedirectStandardOutput $outFile `
    -RedirectStandardError $errFile `
    -WorkingDirectory $root `
    -WindowStyle Hidden `
    -PassThru

$proc.WaitForExit(900000) | Out-Null
Write-Host ("exit code: " + $proc.ExitCode)

Get-Content $outFile -Encoding UTF8 | Select-String -Pattern "Tests run|BUILD|FAILURE|ERROR" | Select-Object -Last 30
Get-Content $errFile -Encoding UTF8 | Select-Object -Last 20
