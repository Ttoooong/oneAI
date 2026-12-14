$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$base = "http://localhost:8080"

function Invoke-Json($method, $url, $body, $headers) {
    $params = @{ Method = $method; Uri = $url; TimeoutSec = 40 }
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

function Get-OrCreate($name, $config) {
    $list = Invoke-Json "Get" "$base/api/v1/studio/apps?type=WORKFLOW" $null $h
    $found = $list.data | Where-Object { $_.name -eq $name } | Select-Object -First 1
    if ($found) { return $found }
    return (Invoke-Json "Post" "$base/api/v1/studio/apps" @{ name = $name; type = "WORKFLOW"; config = $config } $h).data
}

function Node($id, $type, $name, $x, $y, $config) {
    return @{ id = $id; type = $type; name = $name; x = $x; y = $y; config = $config }
}

function Edge($id, $source, $target, $handle) {
    $e = @{ id = $id; source = $source; target = $target }
    if ($null -ne $handle) { $e.sourceHandle = $handle }
    return $e
}

function Run-Flow($app, $userInput) {
    # 参数名不能叫 $input：它是 PowerShell 的自动变量，会被覆盖导致请求体无法序列化
    return (Invoke-Json "Post" ("$base/api/v1/studio/apps/" + $app.id + "/workflow/run") @{ input = $userInput } $h).data
}

# 1. 代码节点 + 多条件判断器
$codeGraph = @{
    graph = @{
        nodes = @(
            (Node "start" "START" "开始" 80 160 @{}),
            (Node "code-1" "CODE" "字符统计" 320 160 @{ code = 'return input.length;' }),
            (Node "if-1" "IF_ELSE" "判断长度" 560 160 @{
                logic = "and"
                conditions = @(@{ field = "code-1.text"; operator = "greaterThan"; value = "3" })
            }),
            (Node "answer-t" "ANSWER" "长文本" 800 80 @{ template = 'long={{code-1.text}}' }),
            (Node "answer-f" "ANSWER" "短文本" 800 260 @{ template = 'short={{code-1.text}}' })
        )
        edges = @(
            (Edge "e1" "start" "code-1" $null),
            (Edge "e2" "code-1" "if-1" $null),
            (Edge "e3" "if-1" "answer-t" "true"),
            (Edge "e4" "if-1" "answer-f" "false")
        )
    }
}
$app1 = Get-OrCreate "节点验证-代码与判断" $codeGraph
$run1 = Run-Flow $app1 "hello"
Write-Host ("1 code+if  : status=" + $run1.status + " output=" + $run1.output)
$ok1 = ($run1.status -eq "SUCCESS") -and ($run1.output -eq "long=5")
if ($run1.status -eq "FAILED") { Write-Host ("   error=" + $run1.error) }

$run1b = Run-Flow $app1 "hi"
Write-Host ("1b short   : status=" + $run1b.status + " output=" + $run1b.output)
$ok1b = ($run1b.output -eq "short=2")

# 2. 循环节点
$loopGraph = @{
    graph = @{
        nodes = @(
            (Node "start" "START" "开始" 80 160 @{}),
            (Node "loop-1" "LOOP" "逐项处理" 320 160 @{
                items = "{{input}}"
                template = "- {{index}}. {{item}}"
                maxIterations = 10
            }),
            (Node "answer-1" "ANSWER" "输出" 600 160 @{ template = "{{loop-1.text}}" })
        )
        edges = @(
            (Edge "e1" "start" "loop-1" $null),
            (Edge "e2" "loop-1" "answer-1" $null)
        )
    }
}
$app2 = Get-OrCreate "节点验证-循环" $loopGraph
$run2 = Run-Flow $app2 "a,b,c"
Write-Host ("2 loop      : status=" + $run2.status + " output=" + ($run2.output -replace "`n", " | "))
$ok2 = ($run2.status -eq "SUCCESS") -and ($run2.output -match "3\. c")

# 3. 变量更新 + 引用
$varGraph = @{
    graph = @{
        nodes = @(
            (Node "start" "START" "开始" 80 160 @{}),
            (Node "var-1" "VARIABLE_UPDATE" "写入变量" 320 160 @{ name = "greeting"; value = "hi {{input}}" }),
            (Node "answer-1" "ANSWER" "输出" 600 160 @{ template = "{{var.greeting}}" })
        )
        edges = @(
            (Edge "e1" "start" "var-1" $null),
            (Edge "e2" "var-1" "answer-1" $null)
        )
    }
}
$app3 = Get-OrCreate "节点验证-变量" $varGraph
$run3 = Run-Flow $app3 "oneAI"
Write-Host ("3 variable  : status=" + $run3.status + " output=" + $run3.output)
$ok3 = ($run3.status -eq "SUCCESS") -and ($run3.output -match "oneAI")

# 4. HTTP 节点（调用内置 MCP 的 tools/list）
$httpGraph = @{
    graph = @{
        nodes = @(
            (Node "start" "START" "开始" 80 160 @{}),
            (Node "http-1" "HTTP" "调用 MCP" 320 160 @{
                method = "POST"
                url = "http://localhost:8080/mcp"
                headers = '{"Content-Type":"application/json"}'
                body = '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
            }),
            (Node "answer-1" "ANSWER" "输出" 620 160 @{ template = "{{http-1.text}}" })
        )
        edges = @(
            (Edge "e1" "start" "http-1" $null),
            (Edge "e2" "http-1" "answer-1" $null)
        )
    }
}
$app4 = Get-OrCreate "节点验证-HTTP" $httpGraph
$run4 = Run-Flow $app4 "go"
Write-Host ("4 http      : status=" + $run4.status + " containsCalculator=" + ($run4.output -match "calculator"))
$ok4 = ($run4.status -eq "SUCCESS") -and ($run4.output -match "calculator")

# 5. 分类器分支
$classifyGraph = @{
    graph = @{
        nodes = @(
            (Node "start" "START" "开始" 80 160 @{}),
            (Node "cls-1" "CLASSIFY" "意图分类" 320 160 @{
                query = "{{input}}"
                categories = @(
                    @{ id = "refund"; label = "退款"; description = "退款退货" },
                    @{ id = "other"; label = "其他"; description = "其它问题" }
                )
            }),
            (Node "answer-r" "ANSWER" "退款处理" 620 80 @{ template = "进入退款流程" }),
            (Node "answer-o" "ANSWER" "其他处理" 620 260 @{ template = "进入人工客服" })
        )
        edges = @(
            (Edge "e1" "start" "cls-1" $null),
            (Edge "e2" "cls-1" "answer-r" "refund"),
            (Edge "e3" "cls-1" "answer-o" "other")
        )
    }
}
$app5 = Get-OrCreate "节点验证-分类器" $classifyGraph
$run5 = Run-Flow $app5 "我要退款"
Write-Host ("5 classify  : status=" + $run5.status + " output=" + $run5.output)
$ok5 = ($run5.status -eq "SUCCESS") -and ($run5.output.Length -gt 0)

Write-Host ""
if ($ok1 -and $ok1b -and $ok2 -and $ok3 -and $ok4 -and $ok5) {
    Write-Host "工作流节点验证通过"
    exit 0
}
Write-Host "工作流节点验证失败"
exit 1
