$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$base = "http://localhost:5173"

function Invoke-Json($method, $url, $body, $headers) {
    $params = @{ Method = $method; Uri = $url; TimeoutSec = 30 }
    if ($headers) { $params.Headers = $headers }
    if ($null -ne $body) {
        $json = $body | ConvertTo-Json -Depth 10 -Compress
        $params.ContentType = "application/json; charset=utf-8"
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    return Invoke-RestMethod @params
}

Write-Host "=== 1. login ==="
$auth = Invoke-Json "Post" "$base/api/v1/auth/login" @{ email = "demo@oneai.local"; password = "password123" } $null
$h = @{ Authorization = "Bearer " + $auth.data.token }
Write-Host ("user: " + $auth.data.user.email)

Write-Host "=== 2. overview ==="
$ov = Invoke-Json "Get" "$base/api/v1/studio/overview" $null $h
Write-Host ("apps=" + $ov.data.apps + " workflows=" + $ov.data.workflows + " agents=" + $ov.data.agents + " skills=" + $ov.data.skills + " mcp=" + $ov.data.mcpServers)

Write-Host "=== 3. workflow run ==="
$flow = Invoke-Json "Post" "$base/api/v1/studio/apps" @{ name = "Studio 验证工作流"; type = "WORKFLOW" } $h
$run = Invoke-Json "Post" ("$base/api/v1/studio/apps/" + $flow.data.id + "/workflow/run") @{ input = "hello" } $h
Write-Host ("status=" + $run.data.status + " steps=" + $run.data.steps.Count + " outputLen=" + $run.data.output.Length)

Write-Host "=== 4. mcp server ==="
$mcp = Invoke-Json "Post" "$base/api/v1/studio/mcp/servers" @{ name = "内置工具集"; endpoint = "http://localhost:8080/mcp"; transport = "HTTP" } $h
Write-Host ("status=" + $mcp.data.status + " tools=" + $mcp.data.tools.Count)
$call = Invoke-Json "Post" ("$base/api/v1/studio/mcp/servers/" + $mcp.data.id + "/tools/call") @{ toolName = "calculator"; arguments = @{ expression = "(12+8)*3" } } $h
Write-Host ("calculator => " + $call.data.content)

Write-Host "=== 5. skills ==="
$skills = Invoke-Json "Get" "$base/api/v1/studio/skills" $null $h
Write-Host ("skills=" + $skills.data.Count)
$skillRun = Invoke-Json "Post" ("$base/api/v1/studio/skills/" + $skills.data[0].id + "/run") @{ input = "oneAI is a retrieval augmented generation platform." } $h
Write-Host ("skill outputLen=" + $skillRun.data.output.Length)

Write-Host "=== 6. agent sse ==="
$agent = Invoke-Json "Post" "$base/api/v1/studio/apps" @{ name = "Studio 验证 Agent"; type = "AGENT" } $h
$sseBody = [System.Text.Encoding]::UTF8.GetBytes('{"message":"hello"}')
$resp = Invoke-WebRequest -Method Post -Uri ("$base/api/v1/studio/apps/" + $agent.data.id + "/completions") -Headers $h -ContentType "application/json" -Body $sseBody -UseBasicParsing -TimeoutSec 60
$events = $resp.Content
$names = ($events -split "`n" | Where-Object { $_ -match "^event:" } | ForEach-Object { $_.Trim() })
Write-Host ("events: " + ($names -join ", "))

$passed = ($run.data.status -eq "SUCCESS") -and ($mcp.data.tools.Count -ge 5) -and ($call.data.content -match "60") -and ($events -match "delta") -and ($skillRun.data.output.Length -gt 0)
if ($passed) {
    Write-Host ""
    Write-Host "编排平台端到端验证通过"
    exit 0
}

Write-Host "编排平台端到端验证失败"
exit 1
