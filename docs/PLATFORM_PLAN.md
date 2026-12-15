# oneAI 商业 AI 平台底座 · 总体规划

> 状态：M1–M5 MVP 完成（网关 / 路由熔断 / 计费 / 审计 / Skills / MCP 治理 / 图谱 / 账单 / 指标）
> 技术基线：Spring Boot 3.5.16 / Java 21 / Spring AI 1.1.8 / Vue 3 SPA / Neo4j 5（可选）
> 仓库策略：在现有 oneAI 仓库内重构，保留知识库与编排资产，逐步替换 AI 接入层

---

## 1. 决策摘要

| 事项 | 决策 | 理由 |
|---|---|---|
| 项目形态 | 现有仓库重构 | 已有 RAG、工作流、MCP、前端页面可复用，重建成本高于改造成本 |
| 首期范围 | 编排优先 | 编排是平台差异化核心，也能反向验证模型层与工具层抽象 |
| 后端 | Boot 3.5.16 + Java 21 + Spring AI 1.1.8 | Spring AI 1.1.x 基线为 Boot 3.5；不选 Boot 4 / Spring AI 2.x，避免框架大版本漂移 |
| 前端 | Vue 3 + Vite SPA | 现有 Vue 代码可复用；控制台不需要 SSR |
| 图谱 | Neo4j 5 | Cypher 与图算法成熟，Spring Data Neo4j 集成成本低 |
| 多租户 | 共享库 + `tenant_id` + 强制过滤 | 成本最低，配合越权测试与审计保证隔离 |
| 部署 | 单体内模块化，预留拆分边界 | 暂不引入 K8s 与独立网关进程 |

---

## 2. 目标与边界

### 2.1 平台能力

1. **模型网关**：多厂商接入、模型目录、路由降级、限流配额、真实用量计费、密钥托管。
2. **API 网关**：统一鉴权（JWT / API Key）、RBAC、限流、审计、请求追踪。
3. **MCP Hub**：服务注册、工具发现、健康检查、启停、聚合端点、调用审计。
4. **Skills Hub**：技能定义、参数 Schema、版本、试运行、发布，且可作为工具被编排调用。
5. **工作流编排**：图执行、分支、并行、循环、子流程、人工审批、断点续跑、运行轨迹。
6. **ReAct Agent**：真实工具调用循环（模型决策 → 执行 → 回填 → 继续），带步数/超时/预算约束。
7. **知识图谱**：实体关系抽取、图谱存储、图谱增强检索（向量 + 关键词 + 多跳）。
8. **控制台**：租户、模型、路由、密钥、应用、编排、运行轨迹、用量与审计。

### 2.2 本阶段不做

- 真实资金结算与发票（只记录用量与成本）。
- 多区域容灾、跨云部署编排。
- 模型微调与训练平台。

### 2.3 商业底座验收标准

- 租户隔离**可证明**：越权用例覆盖所有资源类型，跨租户统一 404。
- 每个能力有**降级路径**：模型、向量库、工具超时都有确定行为。
- 所有调用**可观测、可计费、可审计**：requestId → 租户 → 应用 → 模型 → 用量 → 成本。
- 能力**可组合**：Agent、工作流、技能、MCP 工具共享同一套工具注册表与检索服务。
- 协议**开放**：OpenAI 兼容 `/v1/*`、MCP JSON-RPC、SSE 事件。

---

## 3. 目标架构

```mermaid
flowchart TB
  subgraph Access[接入层]
    A1[OpenAI 兼容 /v1/*]
    A2[平台 API /api/v1/*]
    A3[聚合 MCP /mcp]
  end
  subgraph Control[控制面]
    C1[租户与成员]
    C2[应用与密钥]
    C3[模型目录与路由]
    C4[配额与用量]
    C5[审计与追踪]
  end
  subgraph Capability[能力层]
    P1[工作流引擎]
    P2[ReAct Agent]
    P3[MCP Hub]
    P4[Skills Hub]
    P5[知识库 RAG]
    P6[知识图谱]
  end
  subgraph Model[模型层 Spring AI]
    M1[ChatClient]
    M2[EmbeddingModel]
    M3[VectorStore]
    M4[ToolCallback]
  end
  subgraph Infra[基础设施]
    I1[(MySQL)]
    I2[(Milvus)]
    I3[(Neo4j)]
    I4[(对象存储)]
  end
  Access --> Control --> Capability --> Model
  Capability --> Infra
  Model --> I1
```

### 3.1 分层依赖约束（ArchUnit 强制）

```
api ──> orchestration / kb / graph / account ──> ai ──> common
                     │
                     └──> dal / contract
```

- `graph` 不得依赖 `orchestration`、`api`
- `ai` 不得依赖任何业务模块（只暴露端口）
- 业务模块不得直接依赖 Spring AI 类型，必须经 `oneai-ai` 暴露的门面

---

## 4. 模块重构映射

M1 **不拆模块**，先在既有模块内演进，M2 再按边界拆分。

| 现有模块 | M1 职责 | M2+ 目标 |
|---|---|---|
| `oneai-common` | 统一响应、错误、SSE、追踪 | 不变 |
| `oneai-contract` | DTO | 新增 Agent/工具/图谱 DTO |
| `oneai-dal` | JPA 实体、仓储、对象存储 | 新增路由、配额、审计、Agent 运行表 |
| `oneai-ai` | 端口 + Spring AI 适配 + ReAct 运行时 | 拆出 `oneai-model-gateway` |
| **新增** `oneai-model-gateway` | 供应商目录、路由熔断、计费、用量 | 网关能力持续增强 |
| `oneai-kb` | RAG 管道（保留） | 增加图谱增强检索 |
| `oneai-chat` | 会话与流式对话 | 不变 |
| `oneai-studio` | 工作流、Agent、MCP、技能 | 拆出 `oneai-orchestration` / `oneai-mcp` / `oneai-skill` |
| `oneai-account` | 认证、API Key、用量 | 增加 RBAC、配额策略 |
| `oneai-api` | REST、鉴权过滤器、内置 MCP | 增加 `/v1/*` 模型网关端点 |
| `oneai-bootstrap` | 启动、配置、集成测试 | 不变 |
| **新增** `oneai-graph` | — | M4：实体关系、图谱检索 |

---

## 5. 领域模型

### 5.1 已有

`tenant`、`tenant_member`、`user`、`api_key`、`app`、`workflow_run`、`chat_session`、`chat_message`、`knowledge_base`、`kb_document`、`kb_chunk`、`kb_member`、`file`、`usage_record`、`mcp_server`、`skill`。

### 5.2 新增

| 表 | 里程碑 | 关键字段 |
|---|---|---|
| `agent_run` | M1 | tenant_id, app_id, status, input, output, step_count, tokens, duration_ms, error |
| `agent_step` | M1 | run_id, seq, type, thought, tool_name, arguments, result, latency_ms, ok |
| `model_provider` | M2 | tenant_id, protocol, base_url, credential_cipher, enabled |
| `model_definition` | M2 | provider_id, model_key, capability, prices |
| `model_route` | M2 | tenant_id, alias, strategy, fallback_chain, weight |
| `quota_policy` | M2 | tenant_id, scope, dimension, limit, window, action |
| `tool_definition` | M1 | tenant_id, source, ref_id, name, schema, enabled |
| `skill_version` | M3 | skill_id, version, prompt, params, published_at |
| `graph_entity` / `graph_relation` | M4 | tenant_id, kb_id, name, type, properties, source_chunk |
| `audit_log` | M2 | tenant_id, actor, action, resource, request_id, detail |

---

## 6. 对外契约

### 6.1 模型网关（OpenAI 兼容，M2）

```
POST /v1/chat/completions   # 支持 stream=true
POST /v1/embeddings
GET  /v1/models
POST /v1/rerank
```

- 请求头：`Authorization: Bearer oai_xxx`
- 响应头：`X-OneAI-Request-Id`、`X-OneAI-Model`、`X-OneAI-Usage`

### 6.2 平台 API

```
GET/POST   /api/v1/studio/tools
POST       /api/v1/studio/apps/{id}/agent/run     # 非流式，返回完整轨迹
POST       /api/v1/studio/apps/{id}/completions   # 流式，扩展事件
GET        /api/v1/studio/apps/{id}/runs          # 运行历史
GET        /api/v1/studio/runs/{runId}            # 运行详情
```

### 6.3 SSE 事件协议

```
event: citations   data: [...]
event: step        data: {"seq":1,"type":"THOUGHT"}
event: tool_call   data: {"id":"...","name":"...","arguments":{}}
event: tool_result data: {"id":"...","ok":true,"content":"...","latencyMs":12}
event: delta       data: 文本增量
event: done        data: {"promptTokens":0,"completionTokens":0,"steps":3}
event: error       data: {"error":{"type":"...","message":"..."}}
```

老客户端只监听 `citations/delta/done` 不受影响。

---

## 7. 关键机制

### 7.1 多租户
- 所有业务表带 `tenant_id`，仓储方法显式接收 tenantId。
- 跨租户访问统一 404。
- 异步任务把 tenantId 写入任务上下文。
- M2 增加自动化越权测试矩阵。

### 7.2 密钥与凭证
- 平台 API Key：只存 SHA-256，明文仅创建时返回一次。
- 模型供应商凭证：AES-GCM 加密存储，主密钥来自 `ONEAI_MASTER_KEY`。
- 禁止把凭证写进日志与审计详情。

### 7.3 限流与配额
- 维度：租户 / API Key / 模型 / 应用。
- 算法：令牌桶。Redis（生产）+ Caffeine（单机与测试）。
- 超限 429，携带 `Retry-After`。

### 7.4 路由与熔断（M2）
- 策略：priority / weighted / cost。
- 失败处理：同模型重试 → 切备用模型 → 结构化错误。
- 熔断：按 provider+model 统计失败率，半开探测。

### 7.5 计费
- 优先上游 usage；缺失时估算并标记 `estimated=true`。
- 价格表按模型 + 生效时间版本化。
- 维度：tenant、user、app、model、kind、tokens、cost。

### 7.6 工具调用
- 统一 `ToolSpec`：名称、描述、JSON Schema、来源、执行器。
- ReAct 约束：`maxSteps`（默认 6，上限 12）、单步超时、总 token/耗时预算。
- 每步落库：思考、工具名、参数、结果、耗时、错误。
- 工具结果截断后回填，避免上下文爆炸。

### 7.7 工作流
- 单节点幂等、可重试、失败可续跑（M1 落运行记录，M2 续跑）。
- 总步数 200、单节点 60s。
- 新增 `AGENT` 节点，把 ReAct 作为可编排单元。
- 变量作用域：`input`、`var.*`、`global.*`、节点输出、`item/index`；修复中文变量名。

### 7.8 可观测与审计
- `X-Request-Id` 贯穿 API → 业务 → 模型 → 工具。
- 指标：QPS、P95、TTFT、token/s、错误率、工具成功率。
- 审计：密钥变更、模型配置变更、工作流发布、跨租户尝试。

---

## 8. 里程碑

### M1 · 编排优先

| 任务 | 验收标准 |
|---|---|
| 构建升级 | Boot 3.5.16 + Java 21 + Spring AI 1.1.8，`mvn test` 全绿 |
| Spring AI 适配层 | Chat / Embedding 端口新增实现，Fake 保留，切换只改配置 |
| ReAct 引擎 | 真实 tool_calls → 执行 → 回填 → 继续，最多 6 步 |
| 工具注册表 | MCP + 技能 + 内置统一 `ToolSpec` |
| 轨迹持久化 | `agent_run` / `agent_step` 落库，可查询与回放 |
| 工作流接入 | 新增 `AGENT` 节点；`TOOL` 节点走统一注册表 |
| SSE 扩展 | step / tool_call / tool_result |
| 前端 | SPA 化；Agent 工具配置；运行轨迹可视化 |
| 测试 | ReAct 多步、工具失败、步数上限、越权 404 |

### M2 · 模型网关与 API 网关
OpenAI 兼容端点、模型目录、路由熔断、限流配额、真实用量、审计。

### M3 · MCP / Skills 产品化
技能版本与发布、工具市场、MCP 健康与凭据、聚合端点、工具级配额。

### M4 · 知识图谱
实体关系抽取、Neo4j 存储、图谱增强检索、图谱可视化。

### M5 · 商业化与交付
计费账单、组织与角色、SSO、审计导出、可观测看板、镜像与私有化部署。

---

## 9. 风险与对策

| 风险 | 影响 | 对策 |
|---|---|---|
| Spring AI 1.x API 漂移 | 适配层返工 | 锁 1.1.8；业务只依赖自有端口 |
| 无 Docker，本地无 MySQL/Milvus/Neo4j | 无法联调 | 保留内存实现；测试用 H2 + 内存向量/图 |
| 一次性重构导致长期不可运行 | 交付停滞 | M1 不拆模块；每步必须可编译可测试 |
| ReAct 死循环 / 成本失控 | 账单事故 | 步数、超时、token 三重预算 |
| 图谱抽取质量不稳定 | 检索噪声 | 规则 + 模型混合，保留来源分块，可人工审核 |
| 多租户越权 | 商业事故 | 强制 tenantId + 越权测试矩阵 + 审计 |
| 环境每轮重新 clone，未提交改动丢失 | 进度归零 | 每个可运行切片提交并推送特性分支 |

---

## 10. 工程约定

- 包结构：`com.oneai.<domain>`，领域内按 `api / service / port / adapter` 分层。
- 端口命名：`XxxPort`；适配器命名：`XxxAdapter` 或 `SpringAiXxx`。
- 禁止业务模块直接 `import org.springframework.ai.*`。
- 对外错误统一 `ApiException` + `ErrorType`。
- 每个里程碑结束必须 `mvn -B test` 通过。
- 提交粒度：一个可运行能力一个提交，不提交半成品。
