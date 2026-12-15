# oneAI

多租户知识库增强对话平台：知识库 RAG、可视化工作流、Agent 编排、MCP 工具与技能中心，全部自研实现。

后端 Java 21 + Spring Boot 3.5 + Spring AI 1.1.8，前端 Vue 3 + Vite SPA，向量库 Milvus，关系库 MySQL，图谱可选 Neo4j。

> 本项目为独立实现（clean room）。功能设计参考了同类产品的信息架构，但代码、数据模型、接口协议与界面均为原创，不包含任何第三方项目的源码。

---

## 功能

### 知识库平台

- **多种数据来源**：本地上传、手工文本、网页链接抓取
- **文件格式**：txt / md / csv / json / html / docx / **pdf** / **xlsx** / **pptx** / zip / gz
- **四种分块策略**：固定长度、按段落、按字符、**AI 语义分块**（模型合并同主题段落，失败自动回退）
- **两种训练模式**：常规分块、**QA 问答对**（模型为每个分块生成问题）
- **三种检索模式**：向量、关键词、**混合**（RRF 融合）
- **准确度增强**：相似度阈值、**模型重排**、**查询扩展**、按标签过滤
- **文档管理**：状态与失败原因、重新训练、删除、标签
- **分块管理**：查看、编辑、新增、删除、启停，内容变更后自动重算向量
- **协作**：知识库成员，OWNER / ADMIN / MEMBER / VIEWER

### 工作流平台

20 类节点，全部可真实执行：

| 分组 | 节点 |
|---|---|
| 基础 | 流程开始、文本拼接、指定回复、注释 |
| AI | AI 对话、问题优化、分类器、内容提取 |
| 知识库 | 知识库搜索、知识库合并、读取文件 |
| 逻辑 | 判断器（多条件 AND/OR）、变量更新、全局变量、代码运行（JS 沙箱）、循环、并行处理、用户选择 |
| 工具 | 工具调用（MCP）、HTTP 请求 |

- 可视化画布：拖拽、端口连线、网格吸附、缩放、一键适应视图
- 分支节点按命中的出口走不同路径（true/false、分类类别、用户选项）
- 运行历史与逐步执行明细（输入、输出、耗时）
- 变量引用：`{{节点ID.text}}`、`{{input}}`、`{{var.名称}}`、`{{global.名称}}`、`{{item}}`

### Agent / MCP / Skills

- **Agent 平台**：绑定系统提示、知识库、技能、MCP 工具，右侧实时预览对话（SSE 流式 + 引用）
- **MCP Hub**：注册 MCP 服务器即自动发现工具，支持刷新、启停、试调用；内置一个可用的 MCP 服务器（`/mcp`），提供计算、时间、UUID、文本统计、JSON 格式化五个工具
- **Skills Hub**：技能沉淀与在线试运行，首次访问内置三个技能
- **API Key 与用量**：`oai_` 前缀开放密钥，按租户统计 token 与调用次数

### 模型网关与平台治理

- **OpenAI 兼容网关**：`/v1/chat/completions`（流式）、`/v1/embeddings`、`/v1/models`，任何 OpenAI SDK 可直接接入
- **模型目录与路由**：供应商（openai / minimax / spring-ai / fake）× 模型定义 × 路由别名，支持优先级 / 权重降级与失败率熔断（半开探测）
- **凭据安全**：供应商密钥与 MCP 请求头 AES-256-GCM 加密存储，接口只回显是否已配置
- **真实用量计费**：优先使用上游 usage，缺失时本地估算并标记；按每百万 token 价格换算成本
- **审计追踪**：`X-OneAI-Request-Id` 贯穿请求，密钥 / 模型配置 / 技能发布 / 网关调用全部留痕
- **工具治理**：技能版本发布（提示词快照）、MCP 健康检查与聚合工具目录、TOOL / SKILL 维度每分钟配额
- **知识图谱**：规则抽取实体关系，默认落关系库，可切 Neo4j；图谱增强检索按实体命中 + 多跳扩展回取原文
- **可观测**：Micrometer 指标 `oneai.gateway.chat / embedding / errors`，`/actuator` 暴露

---

## 架构

```
api  ──> studio / chat / kb / account ──> dal / ai ──> contract ──> common
```

12 个 Maven 模块：

| 模块 | 职责 |
|---|---|
| `oneai-common` | 统一响应、错误类型、全局异常、请求追踪、SSE 协议 |
| `oneai-contract` | 对外 DTO，不依赖任何实现模块 |
| `oneai-dal` | JPA 实体与仓储、对象存储抽象 |
| `oneai-ai` | 模型端口与适配（Spring AI / OpenAI 兼容 / MiniMax / Fake）、ReAct 运行时、工具注册 |
| `oneai-model-gateway` | 供应商目录、路由熔断、凭据加密、用量计费 |
| `oneai-graph` | 图谱抽取、GraphStore 端口（JDBC / 内存 / Neo4j）、图谱增强检索 |
| `oneai-kb` | 知识库、解析、分块、检索、向量库适配 |
| `oneai-chat` | 会话与流式对话 |
| `oneai-studio` | 应用、工作流引擎、Agent 对话、MCP 客户端、技能、概览 |
| `oneai-account` | 注册登录、JWT、API Key、用量、计费汇总、审计 |
| `oneai-api` | REST 控制器、鉴权过滤器、内置 MCP 端点 |
| `oneai-bootstrap` | 启动类、配置、集成测试 |

分层依赖由 ArchUnit 强制校验（`ArchitectureTest`），`common` 不得依赖上层，`kb` 不得依赖 `chat/studio`，`studio` 不得依赖 `api/account`。

### 关键设计

- **多租户隔离**：所有业务表带 `tenant_id`；向量检索强制携带租户过滤；跨租户访问统一返回 404，不暴露资源存在性
- **SSE 事件协议**：`citations`（JSON）→ `delta`（文本增量）→ `done` / `error`
- **流式生成不占用事务**：模型生成在事务外执行，避免长连接持有数据库连接
- **代码节点沙箱**：Nashorn ES5 执行，`ClassFilter` 拒绝一切 Java 类访问，限时 5 秒
- **文档与查询分别编码**：MiniMax 向量模型区分 `db` / `query` 两种编码空间

---

## 快速开始

### 依赖

- JDK 17
- Maven 3.9（或使用仓库内 `mvnw`）
- Node.js 18+
- MySQL 8、Milvus 2.4（可用 `deploy/docker-compose.yml` 启动）

### 1. 启动基础设施

```bash
cd deploy
docker compose up -d
```

默认 MySQL：`localhost:3306/oneai`，账号 `oneai/oneai`；Milvus：`localhost:19530`。

### 2. 配置模型密钥

不要把密钥写进配置文件，通过环境变量注入：

```bash
# Windows PowerShell
$env:ONEAI_MINIMAX_API_KEY = "sk-..."

# macOS / Linux
export ONEAI_MINIMAX_API_KEY="sk-..."
```

未配置密钥时可切换为本地模拟模型（无需外网）：

```bash
java -jar oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar --oneai.ai.provider=fake
```

### 3. 启动后端

```bash
mvn -B package
java -jar oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar
```

服务地址 http://localhost:8080 ，健康检查 `/actuator/health`。

### 4. 启动前端

```bash
cd web
npm install
node server/entry.js      # SSR 服务，端口 5173
```

浏览器打开 http://localhost:5173 ，注册账号或使用演示账号：

| 账号 | 密码 |
|---|---|
| `demo@oneai.local` | `password123` |

> 演示账号仅在本地数据库存在；新环境请先注册。

---

## 配置项

| 配置 | 默认值 | 说明 |
|---|---|---|
| `oneai.ai.provider` | `fake` | `fake` / `openai` / `minimax` / `spring-ai` |
| `oneai.ai.minimax.base-url` | `https://api.minimaxi.com/v1` | 兼容 OpenAI 协议的对话端点 |
| `oneai.ai.minimax.chat-model` | `MiniMax-M3` | 对话模型 |
| `oneai.ai.minimax.embedding-model` | `embo-01` | 向量模型（1536 维） |
| `oneai.vector.store` | `milvus` | `milvus` / `memory` |
| `oneai.vector.milvus.collection` | `oneai_chunk_vectors_v2` | 集合名，换模型维度时需一并更换 |
| `oneai.vector.milvus.dimension` | `1536` | 必须与向量模型维度一致 |
| `oneai.storage.type` | `local` | 对象存储类型 |
| `oneai.storage.local.root` | `./data/files` | 本地存储根目录 |
| `oneai.kb.chunk.max-chars` | `600` | 默认分块大小 |
| `oneai.security.master-key` | 开发默认值 | 供应商凭据与 MCP 请求头加密主密钥，生产必须改 |
| `oneai.gateway.circuit.min-samples` | `5` | 触发熔断的最小样本数 |
| `oneai.gateway.circuit.open-seconds` | `30` | 熔断打开时长，超时后放行一次半开探测 |
| `oneai.graph.store` | `jdbc` | `jdbc` / `memory` / `neo4j` |
| `oneai.graph.neo4j.url` | `http://localhost:7474` | Neo4j HTTP 事务接口地址 |

常用环境变量：`ONEAI_DB_URL`、`ONEAI_DB_USER`、`ONEAI_DB_PASSWORD`、`ONEAI_MILVUS_URL`、`ONEAI_MINIMAX_API_KEY`、`ONEAI_JWT_SECRET`、`ONEAI_MASTER_KEY`、`ONEAI_GRAPH_STORE`。

---

## API 概览

统一响应结构：

```json
{ "requestId": "...", "success": true, "data": {}, "error": null }
```

| 分类 | 接口 |
|---|---|
| 认证 | `POST /api/v1/auth/register`、`POST /api/v1/auth/login`、`GET /api/v1/me` |
| 知识库 | `GET/POST /api/v1/knowledge-bases`、`PUT/DELETE /{kbId}`、`POST /{kbId}/documents/{text,file,link}`、`POST /{kbId}/search`、分块与成员子资源 |
| 应用与工作流 | `GET/POST /api/v1/studio/apps`、`POST /{appId}/workflow/run`、`GET /{appId}/runs`、`POST /{appId}/completions`（SSE） |
| MCP | `GET/POST /api/v1/studio/mcp/servers`、`POST /{id}/refresh`、`POST /api/v1/studio/mcp/health`、`GET /api/v1/studio/mcp/aggregate/tools`、`POST /{id}/tools/call` |
| 技能 | `GET/POST /api/v1/studio/skills`、`POST /{skillId}/run`、`POST /{skillId}/publish`、`GET /{skillId}/versions` |
| 工具配额 | `GET/POST /api/v1/studio/quotas`、`DELETE /{policyId}` |
| 模型网关 | `POST /v1/chat/completions`、`POST /v1/embeddings`、`GET /v1/models`（`oai_` Key 鉴权） |
| 模型目录 | `GET /api/v1/models/catalog`、`/providers`、`/definitions`、`/routes` 增删改查 |
| 知识图谱 | `GET /api/v1/knowledge-bases/{kbId}/graph`、`/stats`、`POST /{kbId}/graph/ingest`、`POST /{kbId}/graph/search` |
| 治理 | `GET /api/v1/usage`、`GET /api/v1/billing/summary`、`GET /api/v1/audit`、`POST /api/v1/api-keys` |

鉴权：`Authorization: Bearer <JWT 或 oai_ 开头的 API Key>`。

内置 MCP 服务器：`POST /mcp`（JSON-RPC 2.0，无租户数据，不参与鉴权）。

---

## 测试与验证

```bash
mvn -B test
```

覆盖：主链路（注册→建库→入库→检索→流式对话）、编排（工作流/Agent/MCP/技能/概览）、架构分层约束，共 16 个用例。

端到端脚本（需服务已启动）：

```powershell
scripts\verify-web.ps1               # 经 SSR 代理的网页链路
scripts\verify-studio.ps1            # 应用、工作流、MCP、技能、Agent
scripts\verify-workflow-nodes.ps1    # 代码节点、判断器、循环、变量、HTTP、分类器
scripts\verify-kb.ps1                # 分块、QA 训练、混合检索、分块管理、成员
```

---

## 目录结构

```
oneai/
├── oneai-common/  oneai-contract/  oneai-dal/  oneai-ai/
├── oneai-kb/  oneai-chat/  oneai-studio/  oneai-account/
├── oneai-api/  oneai-bootstrap/
├── web/                     # Vue 3 + Vite SSR
│   ├── src/views/           # 页面
│   ├── src/workflow/        # 工作流节点注册表
│   ├── src/api/             # 接口封装（含 SSE 客户端）
│   └── server/entry.js      # SSR 服务器与 /api 反向代理
├── deploy/docker-compose.yml
└── scripts/                 # 构建与端到端验证脚本
```

---

## 说明

- 前端与后端通过同源 `/api` 代理连接，浏览器只需访问 5173
- 向量集合名与维度绑定，切换向量模型后必须更换集合名并重新入库
- 生产部署请替换 `ONEAI_JWT_SECRET`，并通过环境变量注入所有密钥
