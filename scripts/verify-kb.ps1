$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$base = "http://localhost:8080"

function Invoke-Json($method, $url, $body, $headers) {
    $params = @{ Method = $method; Uri = $url; TimeoutSec = 180 }
    if ($headers) { $params.Headers = $headers }
    if ($null -ne $body) {
        $json = $body | ConvertTo-Json -Depth 12 -Compress
        $params.ContentType = "application/json; charset=utf-8"
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    return Invoke-RestMethod @params
}

$auth = Invoke-Json "Post" "$base/api/v1/auth/login" @{ email = "demo@oneai.local"; password = "password123" } $null
$h = @{ Authorization = "Bearer " + $auth.data.token }

Write-Host "=== 1. create kb ==="
$kb = (Invoke-Json "Post" "$base/api/v1/knowledge-bases" @{
    name = "知识库能力验证"
    description = "minimax + hybrid retrieval"
    type = "DATASET"
    settings = @{ chunkMode = "SIZE"; chunkSize = 320; trainingMode = "CHUNK"; searchMode = "HYBRID"; topK = 5; similarity = 0.15 }
} $h).data
$kbId = $kb.id
Write-Host ("kb=" + $kbId + " mode=" + $kb.settings.chunkMode)

Write-Host "=== 2. ingest text ==="
$content = "oneAI 退款政策说明。用户提交退款申请后，系统会在 1 个工作日内完成审核。审核通过后，款项将在 3 到 5 个工作日内原路退回。生鲜类商品因保质期限制，不支持七天无理由退货。会员等级达到 V3 的用户可以申请极速退款，审核通过后 2 小时内到账。若订单使用了优惠券，退款金额按实际支付金额计算。如遇系统故障导致退款失败，可联系人工客服处理。"
$doc = (Invoke-Json "Post" "$base/api/v1/knowledge-bases/$kbId/documents/text" @{ name = "退款政策"; content = $content; tags = @("售后", "退款") } $h).data
Write-Host ("doc=" + $doc.status + " chunks=" + $doc.chunkCount)
$ok1 = ($doc.status -eq "READY") -and ($doc.chunkCount -ge 1)

Write-Host "=== 3. hybrid search ==="
$search = (Invoke-Json "Post" "$base/api/v1/knowledge-bases/$kbId/search" @{ query = "会员极速退款多久到账"; mode = "HYBRID"; topK = 5; similarity = 0.1 } $h).data
Write-Host ("mode=" + $search.mode + " hits=" + $search.hits.Count + " ms=" + $search.durationMs)
if ($search.hits.Count -gt 0) {
    Write-Host ("top score=" + [Math]::Round($search.hits[0].score, 4))
}
$ok2 = ($search.hits.Count -ge 1)

Write-Host "=== 4. keyword search ==="
$kw = (Invoke-Json "Post" "$base/api/v1/knowledge-bases/$kbId/search" @{ query = "优惠券"; mode = "KEYWORD"; topK = 3 } $h).data
Write-Host ("keyword hits=" + $kw.hits.Count)
$ok3 = ($kw.hits.Count -ge 1)

Write-Host "=== 5. switch to QA training and retrain ==="
$null = Invoke-Json "Put" "$base/api/v1/knowledge-bases/$kbId" @{ settings = @{ trainingMode = "QA"; chunkMode = "PARAGRAPH"; chunkSize = 320 } } $h
$retrained = (Invoke-Json "Post" "$base/api/v1/knowledge-bases/$kbId/documents/$($doc.id)/retrain" $null $h).data
Write-Host ("retrain status=" + $retrained.status + " chunks=" + $retrained.chunkCount)
$ok4 = ($retrained.status -eq "READY")

Write-Host "=== 6. chunks with questions ==="
$chunks = (Invoke-Json "Get" "$base/api/v1/knowledge-bases/$kbId/documents/$($doc.id)/chunks" $null $h).data
$withQuestion = @($chunks | Where-Object { $_.question })
Write-Host ("chunks=" + $chunks.Count + " withQuestion=" + $withQuestion.Count)
$ok5 = ($chunks.Count -ge 1) -and ($withQuestion.Count -ge 1)

Write-Host "=== 7. disable a chunk ==="
$first = $chunks[0]
$updated = (Invoke-Json "Put" "$base/api/v1/knowledge-bases/$kbId/chunks/$($first.id)" @{ enabled = $false } $h).data
Write-Host ("enabled=" + $updated.enabled)
$ok6 = ($updated.enabled -eq $false)

Write-Host "=== 8. members ==="
try {
    $member = (Invoke-Json "Post" "$base/api/v1/knowledge-bases/$kbId/members" @{ email = "demo@oneai.local"; role = "ADMIN" } $h).data
    Write-Host ("member added=" + $member.role)
    $ok7 = ($member.role -eq "ADMIN")
} catch {
    $resp = $_.Exception.Response
    if ($resp) {
        $sr = New-Object IO.StreamReader($resp.GetResponseStream())
        $body = $sr.ReadToEnd()
        Write-Host ("member status=" + [int]$resp.StatusCode + " (duplicate is acceptable)")
        $ok7 = ([int]$resp.StatusCode -eq 409)
    } else { $ok7 = $false }
}

Write-Host "=== 9. kb view ==="
$view = (Invoke-Json "Get" "$base/api/v1/knowledge-bases/$kbId" $null $h).data
Write-Host ("docs=" + $view.documentCount + " chunks=" + $view.chunkCount + " tags=" + ($view.tags -join "|"))
$ok8 = ($view.documentCount -ge 1)

Write-Host ""
if ($ok1 -and $ok2 -and $ok3 -and $ok4 -and $ok5 -and $ok6 -and $ok7 -and $ok8) {
    Write-Host "知识库能力验证通过"
    exit 0
}
Write-Host ("知识库能力验证失败: " + ($ok1, $ok2, $ok3, $ok4, $ok5, $ok6, $ok7, $ok8 -join ","))
exit 1
