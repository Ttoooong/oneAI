<div align="center">

# oneAI

### 企业级 AI 应用与知识工程平台

**知识库 RAG · 知识图谱本体 · 可视化工作流 · Agent 编排 · MCP 工具生态 · Skills 技能中心**

<p>
  <img src="https://img.shields.io/badge/Java-17-orange?style=flat-square" alt="Java 17" />
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square" alt="Spring Boot 3.5" />
  <img src="https://img.shields.io/badge/Vue-3.5-42B883?style=flat-square" alt="Vue 3" />
  <img src="https://img.shields.io/badge/Vite-6-646CFF?style=flat-square" alt="Vite 6" />
  <img src="https://img.shields.io/badge/MySQL-8-4479A1?style=flat-square" alt="MySQL 8" />
  <img src="https://img.shields.io/badge/Milvus-2.4-00A1EA?style=flat-square" alt="Milvus 2.4" />
</p>

<p>一套从「知识沉淀」到「知识建模」、再到「智能体落地」的全链路 AI 平台，<br/>
开箱即用的光伏工业场景演示数据，可直接用于客户汇报与 POC 验证。</p>

</div>

---

## 界面预览

### 知识图谱本体：可视化建模与全景图谱

<table>
<tr>
<td width="50%">
<a href="docs/images/ontology-overview.jpg"><img src="docs/images/ontology-overview.jpg" alt="知识图谱本体概览" /></a>
</td>
<td width="50%">
<a href="docs/images/knowledge-graph.jpg"><img src="docs/images/knowledge-graph.jpg" alt="知识图谱全景" /></a>
</td>
</tr>
<tr>
<td align="center"><sub>本体概览：类型 / 实例 / 关系统计、建模覆盖与质量状态</sub></td>
<td align="center"><sub>知识图谱全景：56 个对象实例、93 条关系连线的力导向图</sub></td>
</tr>
</table>

<p align="center">
  <a href="docs/images/knowledge-graph-focus.jpg"><img src="docs/images/knowledge-graph-focus.jpg" alt="知识图谱节点邻域聚焦" width="88%" /></a>
</p>
<p align="center"><sub>节点邻域聚焦：点击任意节点高亮一跳关系网络，查看完整属性与关联关系</sub></p>

### 工作流编排：20 类节点，拖拽即用

<p align="center">
  <a href="docs/images/workflow-editor.jpg"><img src="docs/images/workflow-editor.jpg" alt="工作流可视化编排" width="92%" /></a>
</p>
<p align="center"><sub>可视化画布 + 节点组件面板 + 属性配置面板，支持分支、循环、并行与代码沙箱</sub></p>

<p align="center">
  <a href="docs/images/workflow-run.jpg"><img src="docs/images/workflow-run.jpg" alt="工作流真实运行结果" width="92%" /></a>
</p>
<p align="center"><sub>真实运行与逐步执行结果：输入「200, 315, 0.35」自动测算年收益 11025 万元、碳减排 179644.5 吨</sub></p>

### Agent 平台：知识库 + 技能 + MCP 工具的一站式智能体

<p align="center">
  <a href="docs/images/agent-platform.jpg"><img src="docs/images/agent-platform.jpg" alt="Agent 平台" width="92%" /></a>
</p>
<p align="center"><sub>光伏运维专家、光伏投资测算顾问、光伏组件选型顾问、技术研发助手</sub></p>

### 应用门户：一键发布、即点即用

<p align="center">
  <a href="docs/images/apps-portal.jpg"><img src="docs/images/apps-portal.jpg" alt="应用门户" width="92%" /></a>
</p>
<p align="center"><sub>已发布的工作流与 Agent 统一汇聚到应用门户，直接开启对话</sub></p>

### MCP Hub：真实可用的工具生态

<p align="center">
  <a href="docs/images/mcp-hub.jpg"><img src="docs/images/mcp-hub.jpg" alt="MCP Hub" width="92%" /></a>
</p>
<p align="center"><sub>已接通 DeepWiki、Microsoft Learn、Context7、Cloudflare 官方文档与本地光伏工业工具箱（6 个领域工具）</sub></p>

### Skills Hub：把最佳实践沉淀为可复用技能

<p align="center">
  <a href="docs/images/skills-hub.jpg"><img src="docs/images/skills-hub.jpg" alt="Skills Hub" width="92%" /></a>
</p>
<p align="center"><sub>光伏故障诊断、运行日报、组件选型等业务技能，以及系统化调试、需求澄清等开源方法论技能</sub></p>

---

## 为什么选择 oneAI

| 能力域 | 核心价值 |
|---|---|
| **知识库 RAG** | 支持 11 类数据源与 4 种分块策略，支持常规分块与 QA 问答对训练；向量 / 关键词 / 混合检索（RRF）+ 重排 + 查询扩展，回答带引用溯源 |
| **知识图谱本体** | 对象类型 / 关系类型 / 动作类型 / 函数类型完整建模，支持实例与边管理、声明式映射、治理体检、定义包发布；内置力导向全景图谱与邻域探索 |
| **可视化工作流** | 20 类节点全部真实可执行，覆盖基础、AI、知识库、逻辑、工具五大分组；支持分支、循环、并行、变量、JS 沙箱代码节点，完整运行历史与逐步明细 |
| **Agent 编排** | 可视化绑定系统提示词、知识库、技能与 MCP 工具，支持多变量、开场白、SSE 流式对话与引用展示 |
| **MCP 工具生态** | 标准 JSON-RPC 2.0 over HTTP（Streamable HTTP / SSE）客户端；注册服务器自动发现工具，支持刷新、启停、在线试调用 |
| **Skills 技能中心** | 将提示词方法论沉淀为可复用技能，支持参数声明、版本发布与在线试运行，可被任意 Agent 引用 |
| **模型网关与治理** | OpenAI 兼容 `/v1/*` 网关：多供应商模型目录、别名路由与熔断、租户令牌桶限流、用量计费；审计日志与请求追踪；MCP 健康检查自动降级 |
| **企业级底座** | 全链路多租户隔离、JWT 与 `oai_` API Key、用量统计、ArchUnit 架构分层强制校验、容器化部署 |

---

## 光伏工业场景演示

平台内置了一套完整的**光伏工业全产业链**演示内容，覆盖从电站资产到制造供应链、从运维故障到经营测算的业务闭环。

### 知识图谱本体空间 `pv_industry`

| 建模维度 | 内容 |
|---|---|
| 对象类型（15） | 光伏电站、光伏组件、逆变器、支架系统、汇流箱、箱式变压器、气象站、储能系统、制造商、生产线、电池技术、运维工程师、运维工单、故障记录、备品备件 |
| 关系类型（21） | 电站设备配置（采用组件、配置逆变器、配套箱变/汇流箱/储能等）、制造供应链（厂商制造、电池技术、产线）、运维故障（负责运维、电站工单、故障发生、故障闭环、备件适配） |
| 动作类型（6） | 下发运维工单、逆变器停机隔离、电站紧急停机、调整跟踪支架角度、备件补货申请、故障闭环验收 |
| 函数类型（6） | 系统效率 PR、年发电收益、碳减排量、衰减后组件功率、投资回收期、土地功率密度 |
| 实例与图谱 | **56 个对象实例、93 条关系连线**，治理体检 **0 缺口、0 健康问题** |
| 定义包 | `v1.0` 已发布，支持版本化快照 |

### 开箱即用的演示应用

| 平台 | 演示内容 |
|---|---|
| 工作流 | **光伏电站智能运维工单助手**（多级判断分支 + 代码处置方案）<br/>**光伏发电收益与碳减排测算器**（代码计算 + 变量更新 + 报告输出）<br/>**光伏组件技术选型顾问**（循环遍历 + 场景分支 + 选型建议） |
| Agent | **光伏运维专家**、**光伏投资测算顾问**、**光伏组件选型顾问**（绑定光伏知识库 + 领域技能 + 光伏 MCP 工具箱）<br/>**技术研发助手**（挂载 4 个公网 MCP + 开源方法论技能） |
| 知识库 | **光伏工业场景知识库**：运维故障处置手册、组件技术路线选型指南、收益与碳减排测算说明 |
| MCP | **光伏工业工具箱**：PR 计算、组件衰减核验、发电量估算、收益碳减排测算、组件参数查询、故障处置指南 6 个工具 |
| Skills | 光伏故障诊断报告生成、光伏电站运行日报生成、光伏组件选型对比分析、系统化调试、需求澄清与方案头脑风暴 |

---

## 系统架构

```mermaid
flowchart LR
    U[浏览器 / 开放 API] --> W[Web 前端<br/>Vue 3 + Vite SSR]
    W --> A[oneai-api<br/>REST / SSE / 鉴权]
    A --> KB[知识库引擎<br/>解析 · 分块 · 检索]
    A --> ST[Studio 编排<br/>工作流 · Agent · MCP · Skills]
    A --> GR[oneai-graph<br/>本体建模 · 实例图谱 · 治理]
    KB --> DB[(MySQL 8)]
    KB --> MV[(Milvus 2.4)]
    ST --> DB
    GR --> DB
    ST --> LLM[大模型 / 向量模型]
```

### 模块划分（12 个 Maven 模块）

| 模块 | 职责 |
|---|---|
| `oneai-common` | 统一响应、错误类型、全局异常、请求追踪、SSE 协议 |
| `oneai-contract` | 对外 DTO，不依赖任何实现模块 |
| `oneai-dal` | JPA 实体与仓储、对象存储抽象 |
| `oneai-ai` | 模型抽象与实现（Anthropic / MiniMax / OpenAI / Spring AI / Fake）、ReAct 引擎与工具注册表 |
| `oneai-model-gateway` | OpenAI 兼容模型网关：模型目录、别名路由、熔断、令牌桶限流、用量计费 |
| `oneai-kb` | 知识库、文档解析、分块、检索、向量库适配 |
| `oneai-chat` | 会话管理与流式对话 |
| `oneai-studio` | 应用、工作流引擎、Agent 对话、MCP 客户端、技能、概览 |
| `oneai-graph` | 知识图谱本体：类型、实例、关系、映射、治理、定义包 |
| `oneai-account` | 注册登录、JWT、API Key、用量统计 |
| `oneai-api` | REST 控制器、鉴权过滤器、内置 MCP 端点 |
| `oneai-bootstrap` | 启动类、配置、集成测试 |

分层依赖由 ArchUnit 强制校验：`common` 不得依赖上层，`kb` 不得依赖 `chat/studio`，`studio` 不得依赖 `api/account`。

### 关键设计

- **多租户隔离**：所有业务表带 `tenant_id`；向量检索强制携带租户过滤；跨租户访问统一返回 404
- **SSE 事件协议**：`citations` → `delta` → `done` / `error`，流式生成不占用数据库事务
- **代码节点沙箱**：基于 GraalJS，关闭全部 Java 访问与文件 IO，移除 `load` / `eval`，5 秒超时用 `Context.close(true)` 硬中断（超时脚本会被真正终止，不会残留占用 CPU 的线程）
- **知识图谱引擎**：关系型存储 + 两跳切片展开，内置缺口分析（对象无实例、关系无边）与健康度检查
- **MCP 标准协议**：支持标准 `initialize` 握手、`Mcp-Session-Id` 会话、JSON 与 SSE 两种响应解析，带健康检查与连续失败降级
- **Agent ReAct 编排**：多步推理与工具调用（MCP / 内置 / 插件），每步轨迹落库可回放与审计
- **模型网关**：`/v1/*` OpenAI 兼容协议，按模型别名路由并支持熔断、令牌桶限流、上游用量优先计费
- **文档与查询分别编码**：向量模型区分 `db` / `query` 编码空间

---

## 快速开始

### 环境要求

- JDK 17
- Maven 3.9（或使用仓库内 `mvnw`）
- Node.js 18+
- MySQL 8、Milvus 2.4（可用 `deploy/docker-compose.yml` 一键启动）

### 1. 启动基础设施

```bash
cd deploy
docker compose up -d
```

默认 MySQL：`localhost:3306/oneai`，账号 `oneai/oneai`；Milvus：`localhost:19530`。

### 2. 配置模型

密钥不写入配置文件，全部通过环境变量注入：

```bash
# Windows PowerShell
$env:ONEAI_ANTHROPIC_API_KEY = "sk-..."

# macOS / Linux
export ONEAI_ANTHROPIC_API_KEY="sk-..."
```

需要出网代理时，JDK HttpClient 不读取 `HTTP_PROXY`，需显式配置：

```bash
export ONEAI_AI_PROXY_HOST="127.0.0.1"
export ONEAI_AI_PROXY_PORT="18080"
```

无密钥时可使用本地模拟模型体验完整流程（工作流确定性节点与 MCP 工具调用不受影响）：

```bash
java -jar oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar --oneai.ai.provider=fake
```

### 3. 启动后端

```bash
mvn -B package
java -jar oneai-bootstrap/target/oneai-bootstrap-0.1.0-SNAPSHOT.jar
```

服务地址 http://localhost:8080 ，健康检查 `/actuator/health`。

### 4. 启动前端与光伏 MCP 工具服务

```bash
cd web
npm install
node server/entry.js            # SSR 服务，端口 5173

# 另开终端：本地光伏工业 MCP 工具服务（端口 8090）
node scripts/pv-mcp-server.mjs
```

Windows 可直接一键启动三项服务：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\launch.ps1
```

浏览器打开 http://localhost:5173 ，使用演示账号登录：

| 账号 | 密码 |
|---|---|
| `demo@oneai.local` | `password123` |

> 演示账号与演示应用数据存放在本地数据库；全新环境请先注册账号。

---

## 配置项

| 配置 | 默认值 | 说明 |
|---|---|---|
| `oneai.ai.provider` | `anthropic` | `anthropic` / `minimax` / `openai` / `fake` |
| `oneai.ai.anthropic.base-url` | `https://api.minimax.cn/anthropic` | Anthropic 兼容协议入口 |
| `oneai.ai.anthropic.chat-model` | `minimax-M3` | 对话模型 |
| `oneai.ai.anthropic.max-tokens` | `4096` | 单次生成上限 |
| `oneai.ai.anthropic.embedding-base-url` | `https://api.minimax.cn/v1` | 向量接口地址 |
| `oneai.ai.anthropic.embedding-model` | `embo-01` | 向量模型（1536 维） |
| `oneai.ai.proxy.host` / `port` | 空 / `0` | 模型调用出网代理 |
| `oneai.ai.minimax.base-url` | `https://api.minimaxi.com/v1` | MiniMax OpenAI 兼容端点 |
| `oneai.vector.store` | `milvus` | `milvus` / `memory` |
| `oneai.vector.milvus.collection` | `oneai_chunk_vectors_v2` | 集合名（切换模型维度时需同步更换） |
| `oneai.vector.milvus.dimension` | `1536` | 必须与向量模型维度一致 |
| `oneai.storage.type` / `root` | `local` / `./data/files` | 对象存储配置 |
| `oneai.kb.chunk.max-chars` | `600` | 默认分块大小（按库配置可覆盖） |
| `oneai.security.jwt-secret` | 无默认值 | **必须通过 `ONEAI_JWT_SECRET` 注入**；仓库内的占位密钥会被拒绝启动 |
| `oneai.web.base-url` | `http://localhost:5173` | 前端地址，同时作为默认的 CORS 允许来源 |
| `oneai.web.allowed-origins` | 空 | 额外的 CORS 允许来源（逗号分隔） |
| `oneai.auth.rate-limit.account-failures` | `5` | 单账号连续登录失败上限 |
| `oneai.auth.rate-limit.ip-requests` | `20` | 单 IP 每分钟认证请求上限 |

常用环境变量：`ONEAI_DB_URL`、`ONEAI_DB_USER`、`ONEAI_DB_PASSWORD`、`ONEAI_MILVUS_URL`、`ONEAI_ANTHROPIC_API_KEY`、`ONEAI_MINIMAX_API_KEY`、`ONEAI_AI_PROXY_HOST`、`ONEAI_AI_PROXY_PORT`、`ONEAI_JWT_SECRET`。

---

## API 概览

统一响应结构：

```json
{ "requestId": "...", "success": true, "data": {}, "error": null }
```

| 分类 | 接口 |
|---|---|
| 认证 | `POST /api/v1/auth/register`、`POST /api/v1/auth/login`、`GET /api/v1/me` |
| 知识库 | `GET/POST /api/v1/knowledge-bases`、`POST /{kbId}/documents/{text,file,link}`、`POST /{kbId}/search`、分块与成员子资源 |
| 应用与工作流 | `GET/POST /api/v1/studio/apps`、`POST /{appId}/workflow/run`、`GET /{appId}/runs`、`POST /{appId}/completions`（SSE） |
| 知识图谱本体 | `GET/POST /api/v1/ontology/spaces`、`/types`、`/instances`、`/edges`、`/mappings`、`/issues/analyze`、`/packages`、`/graph/expand`、`/search` |
| MCP | `GET/POST /api/v1/studio/mcp/servers`、`POST /{id}/refresh`、`POST /{id}/tools/call` |
| 技能 | `GET/POST /api/v1/studio/skills`、`POST /{skillId}/run` |
| 模型网关 | `GET /v1/models`、`POST /v1/chat/completions`（流式/非流式）、`POST /v1/embeddings` |
| 模型治理 | `GET /api/v1/models/catalog`、`/providers`、`/definitions`、`/routes`；`GET /api/v1/audit` |
| 开放接口 | `GET /api/v1/usage`、`POST /api/v1/api-keys` |

鉴权：`Authorization: Bearer <JWT 或 oai_ 开头的 API Key>`。

内置 MCP 服务器：`POST /mcp`（JSON-RPC 2.0，无租户数据，不参与鉴权）。

---

## 测试与验证

```bash
mvn -B test
```

覆盖主链路（注册 → 建库 → 入库 → 检索 → 流式对话）、工作流编排、Agent / MCP / 技能、知识图谱本体、架构分层约束等用例。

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
├── oneai-kb/  oneai-chat/  oneai-studio/  oneai-graph/  oneai-account/
├── oneai-model-gateway/  oneai-api/  oneai-bootstrap/
├── web/                           # Vue 3 + Vite SSR
│   ├── src/views/                 # 页面
│   ├── src/components/ontology/   # 知识图谱全景画布与面板
│   ├── src/workflow/              # 工作流节点注册表
│   ├── src/api/                   # 接口封装（含 SSE 客户端）
│   └── server/entry.js            # SSR 服务器与 /api 反向代理
├── scripts/
│   ├── pv-mcp-server.mjs          # 光伏工业领域 MCP 工具服务
│   └── launch.ps1                 # Windows 一键启动
├── docs/images/                   # 产品界面截图
└── deploy/docker-compose.yml
```

---

## 说明

- 前端与后端通过同源 `/api` 代理连接，浏览器只需访问 5173
- 向量集合名与维度绑定，切换向量模型后必须更换集合名并重新入库
- 知识图谱全景图在前端基于全量实例与关系实时布局，支持缩放、平移、拖拽与邻域聚焦
- 生产部署请替换 `ONEAI_JWT_SECRET`，并通过环境变量注入所有密钥
- 本项目为独立实现（clean room）：功能设计参考同类产品的信息架构，代码、数据模型、接口协议与界面均为原创，不包含任何第三方项目的源码
