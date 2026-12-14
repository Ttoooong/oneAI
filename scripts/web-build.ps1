$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$webDir = "T:\coding\AIAgent\oneai\web"
$out = "$webDir\build-out.txt"
$err = "$webDir\build-err.txt"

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
if (Test-Path "$webDir\dist\server\entry-server.js") { "OK dist/server/entry-server.js" } else { "MISSING dist/server/entry-server.js" }
if (Test-Path "$webDir\dist\client\client.html") { "OK dist/client/client.html" } else { "MISSING dist/client/client.html" }
