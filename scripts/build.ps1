$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$mvn = "T:\coding\AIAgent\.tools\apache-maven-3.9.9\bin\mvn.cmd"
$outFile = "T:\coding\AIAgent\oneai\mvn-out.txt"
$errFile = "T:\coding\AIAgent\oneai\mvn-err.txt"

$proc = Start-Process -FilePath $mvn `
    -ArgumentList "-s", "T:\coding\AIAgent\oneai\.mvn\settings.xml", "-f", "T:\coding\AIAgent\oneai\pom.xml", "-B", "package" `
    -RedirectStandardOutput $outFile `
    -RedirectStandardError $errFile `
    -WorkingDirectory "T:\coding\AIAgent\oneai" `
    -WindowStyle Hidden `
    -PassThru

$proc.WaitForExit(900000) | Out-Null
Write-Host ("exit code: " + $proc.ExitCode)

Get-Content $outFile -Encoding UTF8 | Select-String -Pattern "Tests run|BUILD|FAILURE|ERROR" | Select-Object -Last 30
Get-Content $errFile -Encoding UTF8 | Select-Object -Last 20
