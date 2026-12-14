# oneAI 演示脚本：注册 -> 建库 -> 文本入库 -> 检索 -> 流式对话
# 用法：先启动服务，然后执行  .\scripts\demo.ps1  （可用 -BaseUrl 指定地址）
param(
    [string]$BaseUrl = "http://localhost:8080"
)

$ErrorActionPreference = "Stop"

# 统一按 UTF-8 字节收发，避免 PowerShell 5 默认编码导致中文乱码
function Invoke-Json {
    param([string]$Method, [string]$Url, [hashtable]$Headers, [object]$Body)
    $request = @{
        Method      = $Method
        Uri         = $Url
        ContentType = "application/json; charset=utf-8"
    }
    if ($null -ne $Headers) {
        $request["Headers"] = $Headers
    }
    if ($null -ne $Body) {
        $json = $Body | ConvertTo-Json -Depth 6 -Compress
        $request["Body"] = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    $response = Invoke-WebRequest @request
    $text = [System.Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
    return $text | ConvertFrom-Json
}

Write-Host "== 1. 注册租户与账号 =="
$suffix = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$auth = Invoke-Json -Method Post -Url "$BaseUrl/api/v1/auth/register" -Body @{
    email      = "demo-$suffix@oneai.local"
    password   = "password123"
    tenantName = "演示空间"
}
$token = $auth.data.token
$headers = @{ Authorization = "Bearer $token" }
Write-Host ("租户：" + $auth.data.tenant.name + "，用户：" + $auth.data.user.email)

Write-Host "== 2. 创建知识库 =="
$kb = Invoke-Json -Method Post -Url "$BaseUrl/api/v1/knowledge-bases" -Headers $headers -Body @{
    name        = "售后知识库"
    description = "客服问答资料"
}
$kbId = $kb.data.id
Write-Host ("知识库：" + $kb.data.name + "（" + $kbId + "）")

Write-Host "== 3. 文本入库（自动切分与向量化） =="
$document = Invoke-Json -Method Post -Url "$BaseUrl/api/v1/knowledge-bases/$kbId/documents/text" -Headers $headers -Body @{
    name    = "退款政策"
    content = "退款政策：购买后 7 天内支持无理由退款。退款申请需提供订单号，审核通过后 3 个工作日内原路退回。会员订阅类商品不支持退款。"
}
Write-Host ("文档状态：" + $document.data.status + "，分块数：" + $document.data.chunkCount)

Write-Host "== 4. 检索 =="
$search = Invoke-Json -Method Post -Url "$BaseUrl/api/v1/knowledge-bases/$kbId/search" -Headers $headers -Body @{
    query = "退款"
    topK  = 3
}
Write-Host ("命中 " + $search.data.hits.Count + " 条：")
$search.data.hits | ForEach-Object {
    Write-Host ("  - [" + [math]::Round($_.score, 4) + "] " + $_.documentName + "：" + $_.snippet)
}

Write-Host "== 5. 流式对话（RAG） =="
$session = Invoke-Json -Method Post -Url "$BaseUrl/api/v1/chat/sessions" -Headers $headers -Body @{
    title = "退款咨询"
}
$chatBody = @{
    sessionId        = $session.data.id
    knowledgeBaseIds = @($kbId)
    message          = "退款政策是什么？"
} | ConvertTo-Json -Depth 5 -Compress
$response = Invoke-WebRequest -Method Post -Uri "$BaseUrl/api/v1/chat/completions" `
    -ContentType "application/json; charset=utf-8" `
    -Headers @{ Authorization = "Bearer $token"; Accept = "text/event-stream" } `
    -Body ([System.Text.Encoding]::UTF8.GetBytes($chatBody))
$sse = [System.Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
$sse.Split("`n") | Where-Object { $_ -match "^(event|data):" } | Select-Object -First 12 | ForEach-Object { Write-Host $_ }

Write-Host "== 完成 =="
