$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 通过 SSR 服务（5173）做端到端验证，覆盖前端代理链路
$base = "http://localhost:5173"
$ct = "application/json; charset=utf-8"

function Invoke-Json {
    param([string]$Method, [string]$Url, [hashtable]$Headers, [object]$Body)
    $request = @{
        Method      = $Method
        Uri         = $Url
        ContentType = $ct
    }
    if ($null -ne $Headers) { $request["Headers"] = $Headers }
    if ($null -ne $Body) {
        $json = $Body | ConvertTo-Json -Depth 6 -Compress
        $request["Body"] = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    $response = Invoke-WebRequest @request
    $text = [System.Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
    return $text | ConvertFrom-Json
}

Write-Host "=== 1. 注册 ==="
$suffix = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$auth = Invoke-Json -Method Post -Url "$base/api/v1/auth/register" -Body @{
    email      = "web-$suffix@oneai.local"
    password   = "password123"
    tenantName = "网页演示空间"
}
$token = $auth.data.token
$headers = @{ Authorization = "Bearer $token" }
Write-Host ("租户: " + $auth.data.tenant.name + " | 用户: " + $auth.data.user.email)

Write-Host "=== 2. 创建知识库 ==="
$kb = Invoke-Json -Method Post -Url "$base/api/v1/knowledge-bases" -Headers $headers -Body @{
    name        = "售后知识库"
    description = "客服问答"
}
$kbId = $kb.data.id
Write-Host ("知识库: " + $kb.data.name + " (" + $kbId + ")")

Write-Host "=== 3. 文本入库 ==="
$doc = Invoke-Json -Method Post -Url "$base/api/v1/knowledge-bases/$kbId/documents/text" -Headers $headers -Body @{
    name    = "退款政策"
    content = "退款政策：购买后 7 天内支持无理由退款。退款申请需提供订单号，审核通过后 3 个工作日内原路退回。会员订阅类商品不支持退款。"
}
Write-Host ("状态: " + $doc.data.status + " | 分块: " + $doc.data.chunkCount)

Write-Host "=== 4. 检索 ==="
$search = Invoke-Json -Method Post -Url "$base/api/v1/knowledge-bases/$kbId/search" -Headers $headers -Body @{
    query = "退款"
    topK  = 3
}
Write-Host ("命中 " + $search.data.hits.Count + " 条，首条得分 " + [math]::Round($search.data.hits[0].score, 4))

Write-Host "=== 5. 流式对话（经 SSR 代理） ==="
$session = Invoke-Json -Method Post -Url "$base/api/v1/chat/sessions" -Headers $headers -Body @{ title = "网页测试" }
$chatBody = @{
    sessionId        = $session.data.id
    knowledgeBaseIds = @($kbId)
    message          = "退款政策是什么？"
} | ConvertTo-Json -Depth 5 -Compress
$resp = Invoke-WebRequest -Method Post -Uri "$base/api/v1/chat/completions" `
    -ContentType $ct `
    -Headers @{ Authorization = "Bearer $token"; Accept = "text/event-stream" } `
    -Body ([System.Text.Encoding]::UTF8.GetBytes($chatBody))
$sse = [System.Text.Encoding]::UTF8.GetString($resp.RawContentStream.ToArray())
$events = ($sse -split "`n" | Where-Object { $_ -like "event:*" }) -join ", "
Write-Host ("事件: " + $events)

Write-Host "=== 6. API Key 与用量 ==="
$key = Invoke-Json -Method Post -Url "$base/api/v1/api-keys" -Headers $headers -Body @{ name = "演示 Key" }
Write-Host ("Key 前缀: " + $key.data.prefix + "...")
$usage = Invoke-Json -Method Get -Url "$base/api/v1/usage?windowDays=30" -Headers $headers
Write-Host ("用量: 总token=" + $usage.data.summary.totalTokens + " 请求数=" + $usage.data.summary.requestCount)

Write-Host ""
if ($search.data.hits.Count -gt 0 -and $events -match "delta" -and $key.data.prefix) {
    Write-Host "端到端验证通过"
    exit 0
} else {
    Write-Host "端到端验证失败"
    exit 1
}
