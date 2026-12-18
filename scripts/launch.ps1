$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# 以独立进程启动 oneAI 全栈（不随当前 Shell 会话结束而退出）
# 根目录由脚本自身位置推导，不写死绝对路径。
$root = Split-Path -Parent $PSScriptRoot
$webDir = Join-Path $root "web"

if (-not (Test-Path "$root\logs")) {
    New-Item -ItemType Directory -Force -Path "$root\logs" | Out-Null
}

$env:ONEAI_DB_URL = "jdbc:mysql://localhost:3306/oneai?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false"
$env:ONEAI_DB_USER = "oneai"
$env:ONEAI_DB_PASSWORD = "oneai"
$env:ONEAI_JWT_SECRET = "local-integration-secret-32bytes-minimum"
$env:ONEAI_DB_DDL = "update"
$env:ONEAI_AI_PROVIDER = "fake"
$env:ONEAI_VECTOR_STORE = "milvus"
$env:ONEAI_MILVUS_URL = "http://localhost:19530"
$env:ONEAI_MILVUS_COLLECTION = "oneai_chunk_vectors_pv64"
$env:ONEAI_MILVUS_DIM = "64"
$env:ONEAI_STORAGE_TYPE = "local"
$env:ONEAI_STORAGE_ROOT = Join-Path $root "data\files"

$jar = Join-Path $root "oneai-bootstrap\target\oneai-bootstrap-0.1.0-SNAPSHOT.jar"
$backend = Start-Process -FilePath "java" `
    -ArgumentList "-jar", $jar, "--server.port=8080" `
    -RedirectStandardOutput "$root\logs\backend.log" `
    -RedirectStandardError "$root\logs\backend.err" `
    -WorkingDirectory $root `
    -WindowStyle Hidden `
    -PassThru

$web = Start-Process -FilePath "node.exe" `
    -ArgumentList "server/entry.js" `
    -RedirectStandardOutput "$root\logs\web.log" `
    -RedirectStandardError "$root\logs\web.err" `
    -WorkingDirectory $webDir `
    -WindowStyle Hidden `
    -PassThru

$pvMcp = Start-Process -FilePath "node.exe" `
    -ArgumentList "scripts/pv-mcp-server.mjs" `
    -RedirectStandardOutput "$root\logs\pv-mcp.log" `
    -RedirectStandardError "$root\logs\pv-mcp.err" `
    -WorkingDirectory $root `
    -WindowStyle Hidden `
    -PassThru

Write-Host "backend pid=$($backend.Id) frontend pid=$($web.Id) pv-mcp pid=$($pvMcp.Id)"
