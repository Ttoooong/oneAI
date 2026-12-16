-- Agent ReAct 轨迹、模型网关、审计、技能版本与 MCP 健康检查

create table oneai_agent_run (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    app_id varchar(36) not null,
    user_id varchar(36),
    status varchar(16) not null,
    input_text TEXT,
    output_text TEXT,
    prompt_tokens integer not null,
    completion_tokens integer not null,
    step_count integer not null,
    duration_ms bigint not null,
    error TEXT,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_agent_step (
    id varchar(36) not null,
    run_id varchar(36) not null,
    tenant_id varchar(36) not null,
    seq integer not null,
    type varchar(16) not null,
    thought TEXT,
    tool_name varchar(96),
    arguments TEXT,
    result_text TEXT,
    latency_ms bigint not null,
    ok bit not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_audit_log (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    actor_id varchar(36),
    action varchar(64) not null,
    resource varchar(64) not null,
    resource_id varchar(64),
    request_id varchar(64),
    detail TEXT,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_model_provider (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(64) not null,
    protocol varchar(32) not null,
    base_url varchar(512),
    credential_cipher varchar(2048),
    enabled bit not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_model_definition (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    provider_id varchar(36) not null,
    model_key varchar(128) not null,
    display_name varchar(128),
    capability varchar(16) not null,
    context_window integer not null,
    input_price_per_million decimal(18,6),
    output_price_per_million decimal(18,6),
    enabled bit not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_model_route (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    alias varchar(64) not null,
    strategy varchar(16) not null,
    targets TEXT not null,
    enabled bit not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_quota_policy (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    scope varchar(16) not null,
    target varchar(128) not null,
    limit_per_minute integer not null,
    enabled bit not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table oneai_skill_version (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    skill_id varchar(36) not null,
    version integer not null,
    prompt TEXT,
    params TEXT,
    changelog varchar(512),
    published_by varchar(36),
    published_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create index idx_agent_run_app_time on oneai_agent_run (tenant_id, app_id, created_at);
create index idx_agent_run_tenant_time on oneai_agent_run (tenant_id, created_at);
create index idx_agent_step_run_seq on oneai_agent_step (tenant_id, run_id, seq);
create index idx_audit_tenant_time on oneai_audit_log (tenant_id, created_at);
create index idx_audit_action on oneai_audit_log (tenant_id, action);
create index idx_model_provider_tenant on oneai_model_provider (tenant_id);
create index idx_model_definition_provider on oneai_model_definition (tenant_id, provider_id);
create index idx_model_route_alias on oneai_model_route (tenant_id, alias);
create index idx_quota_policy_target on oneai_quota_policy (tenant_id, scope, target);
create index idx_skill_version_skill on oneai_skill_version (tenant_id, skill_id, version);

alter table oneai_mcp_server add column last_checked_at datetime(6);
alter table oneai_mcp_server add column consecutive_failures integer not null default 0;
alter table oneai_skill add column published_version integer not null default 0;
alter table oneai_usage_record add column provider_id varchar(36);
alter table oneai_usage_record add column model_definition_id varchar(36);
alter table oneai_usage_record add column route_alias varchar(64);
alter table oneai_usage_record add column request_id varchar(64);
alter table oneai_usage_record add column cost decimal(18,8);
alter table oneai_usage_record add column estimated bit not null default 0;
