$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

Set-Location "T:\coding\AIAgent\oneai\web"
$out = "T:\coding\AIAgent\oneai\web\npm-out.txt"
$err = "T:\coding\AIAgent\oneai\web\npm-err.txt"

$proc = Start-Process -FilePath "npm.cmd" `
    -ArgumentList "approve-scripts", "esbuild", "vue-demi" `
    -RedirectStandardOutput $out `
    -RedirectStandardError $err `
    -WorkingDirectory "T:\coding\AIAgent\oneai\web" `
    -WindowStyle Hidden `
    -PassThru
$proc.WaitForExit(300000) | Out-Null
Get-Content $out -Encoding UTF8 -Tail 10
Get-Content $err -Encoding UTF8 -Tail 5

Write-Host "=== 重新安装以执行 postinstall ==="
$proc2 = Start-Process -FilePath "npm.cmd" `
    -ArgumentList "install", "--no-audit", "--no-fund" `
    -RedirectStandardOutput $out `
    -RedirectStandardError $err `
    -WorkingDirectory "T:\coding\AIAgent\oneai\web" `
    -WindowStyle Hidden `
    -PassThru
$proc2.WaitForExit(600000) | Out-Null
Get-Content $out -Encoding UTF8 -Tail 6

Write-Host "=== esbuild 可执行文件检查 ==="
$esbuild = Get-ChildItem "T:\coding\AIAgent\oneai\web\node_modules" -Recurse -Filter "esbuild.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
if ($esbuild) { "found: " + $esbuild.FullName } else { "esbuild.exe not found" }
