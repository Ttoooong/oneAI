$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 路径从脚本自身位置推导，避免写死某台开发机的目录布局
$webDir = Join-Path (Split-Path -Parent $PSScriptRoot) "web"
$out = Join-Path $webDir "build-out.txt"
$err = Join-Path $webDir "build-err.txt"

$proc = Start-Process -FilePath "npm.cmd" `
    -ArgumentList "run", "build" `
    -RedirectStandardOutput $out `
    -RedirectStandardError $err `
    -WorkingDirectory $webDir `
    -WindowStyle Hidden `
    -PassThru

$proc.WaitForExit(900000) | Out-Null
Write-Host ("exit code: " + $proc.ExitCode)
Get-Content $out -Encoding UTF8 -Tail 30
Get-Content $err -Encoding UTF8 -Tail 25

Write-Host "=== 产物 ==="
if (Test-Path (Join-Path $webDir "dist\client\index.html")) { "OK dist/client/index.html" } else { "MISSING dist/client/index.html" }
