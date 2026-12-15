-- oneAI 初始数据库结构（MySQL 8 / H2 MySQL 模式兼容）
-- 后续结构变更请新增 V2__xxx.sql，禁止直接修改本文件。

create table oneai_account_token (
    created_at datetime(6) not null,
    expires_at datetime(6) not null,
    used_at datetime(6),
    type varchar(16) not null,
    id varchar(36) not null,
    user_id varchar(36) not null,
    token varchar(64) not null,
    primary key (id)
);

create table oneai_api_key (
    enabled boolean not null,
    created_at datetime(6) not null,
    expires_at datetime(6),
    last_used_at datetime(6),
    key_prefix varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    key_hash varchar(64) not null,
    name varchar(64) not null,
    scopes varchar(128),
    primary key (id)
);

create table oneai_app (
    published boolean not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    icon varchar(16),
    type varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(128) not null,
    description varchar(512),
    config text,
    primary key (id)
);

create table oneai_app_share (
    enabled boolean not null,
    access_count bigint not null,
    created_at datetime(6) not null,
    expires_at datetime(6),
    last_access_at datetime(6),
    app_id varchar(36) not null,
    created_by varchar(36),
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    token varchar(64) not null,
    name varchar(128) not null,
    password_hash varchar(256),
    primary key (id)
);

create table oneai_chat_log (
    completion_tokens integer not null,
    feedback integer not null,
    prompt_tokens integer not null,
    created_at datetime(6) not null,
    feedback_at datetime(6),
    source varchar(16) not null,
    app_id varchar(36),
    id varchar(36) not null,
    session_id varchar(36),
    share_id varchar(36),
    tenant_id varchar(36) not null,
    user_id varchar(64),
    feedback_note varchar(512),
    answer text not null,
    question text not null,
    primary key (id)
);

create table oneai_chat_message (
    created_at datetime(6) not null,
    role varchar(16) not null,
    id varchar(36) not null,
    session_id varchar(36) not null,
    tenant_id varchar(36) not null,
    content text not null,
    primary key (id)
);

create table oneai_chat_session (
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    user_id varchar(36) not null,
    title varchar(128),
    primary key (id)
);

create table oneai_file (
    created_at datetime(6) not null,
    size_bytes bigint not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    user_id varchar(36),
    content_type varchar(128),
    object_key varchar(512) not null,
    filename varchar(255) not null,
    primary key (id)
);

create table oneai_kb_annotation (
    applied_at datetime(6),
    created_at datetime(6) not null,
    status varchar(16) not null,
    chunk_id varchar(36) not null,
    created_by varchar(36),
    document_id varchar(36) not null,
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    note varchar(512),
    question varchar(1000),
    correction mediumtext not null,
    primary key (id)
);

create table oneai_kb_chunk (
    enabled boolean not null,
    page_no integer,
    seq_no integer not null,
    token_count integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6),
    document_id varchar(36) not null,
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    content mediumtext not null,
    question text,
    primary key (id)
);

create table oneai_kb_document (
    char_count integer not null,
    chunk_count integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6),
    source_type varchar(16) not null,
    status varchar(16) not null,
    type varchar(16) not null,
    file_id varchar(36),
    folder_id varchar(36),
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(128) not null,
    tags varchar(512),
    error_message varchar(1024),
    raw_content mediumtext,
    primary key (id)
);

create table oneai_kb_member (
    created_at datetime(6) not null,
    role varchar(16) not null,
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    user_id varchar(36) not null,
    primary key (id)
);

create table oneai_kb_training_job (
    attempts integer not null,
    progress integer not null,
    created_at datetime(6) not null,
    finished_at datetime(6),
    started_at datetime(6),
    status varchar(16) not null,
    document_id varchar(36) not null,
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    message varchar(1024),
    primary key (id)
);

create table oneai_kb_web_source (
    enabled boolean not null,
    interval_minutes integer not null,
    created_at datetime(6) not null,
    last_sync_at datetime(6),
    updated_at datetime(6),
    last_status varchar(16),
    document_id varchar(36),
    id varchar(36) not null,
    kb_id varchar(36) not null,
    tenant_id varchar(36) not null,
    last_hash varchar(64),
    name varchar(256),
    last_error varchar(1024),
    url varchar(1024) not null,
    primary key (id)
);

create table oneai_knowledge_base (
    embedding_dim integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6),
    status varchar(16) not null,
    type varchar(16) not null,
    id varchar(36) not null,
    parent_id varchar(36),
    tenant_id varchar(36) not null,
    embedding_model varchar(64) not null,
    name varchar(64) not null,
    description varchar(500),
    tags varchar(512),
    settings text,
    primary key (id)
);

create table oneai_mcp_server (
    enabled boolean not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    status varchar(16) not null,
    transport varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(128) not null,
    endpoint varchar(512) not null,
    last_error varchar(1024),
    headers text,
    tools text,
    primary key (id)
);

create table oneai_plugin (
    enabled boolean not null,
    created_at datetime(6) not null,
    updated_at datetime(6),
    method varchar(16) not null,
    type varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(128) not null,
    description varchar(512),
    url varchar(1024) not null,
    headers text,
    schema mediumtext,
    primary key (id)
);

create table oneai_skill (
    builtin boolean not null,
    enabled boolean not null,
    usage_count integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    category varchar(32) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    name varchar(128) not null,
    description varchar(512),
    params text,
    prompt text,
    primary key (id)
);

create table oneai_tenant (
    created_at datetime(6) not null,
    status varchar(16) not null,
    id varchar(36) not null,
    name varchar(64) not null,
    slug varchar(64) not null,
    primary key (id)
);

create table oneai_tenant_invite (
    created_at datetime(6) not null,
    expires_at datetime(6),
    used_at datetime(6),
    role varchar(16) not null,
    created_by varchar(36),
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    used_by varchar(36),
    token varchar(64) not null,
    email varchar(128),
    primary key (id)
);

create table oneai_tenant_quota (
    monthly_requests bigint not null,
    monthly_tokens bigint not null,
    rate_limit_per_minute integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6),
    plan varchar(16) not null,
    tenant_id varchar(36) not null,
    primary key (tenant_id)
);

create table oneai_tenant_member (    created_at datetime(6) not null,
    role varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    user_id varchar(36) not null,
    primary key (id)
);

create table oneai_usage_record (
    completion_tokens integer not null,
    prompt_tokens integer not null,
    created_at datetime(6) not null,
    kind varchar(16) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    user_id varchar(36),
    model varchar(64) not null,
    primary key (id)
);

create table oneai_user (
    email_verified boolean not null,
    created_at datetime(6) not null,
    status varchar(16) not null,
    id varchar(36) not null,
    display_name varchar(64),
    password_hash varchar(100),
    email varchar(190) not null,
    primary key (id)
);

create table oneai_workflow_run (
    duration_ms integer not null,
    finished_at datetime(6),
    started_at datetime(6) not null,
    status varchar(16) not null,
    app_id varchar(36) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    error varchar(1024),
    input text,
    output text,
    steps text,
    primary key (id)
);

create table oneai_workflow_trigger (
    enabled boolean not null,
    interval_minutes integer,
    created_at datetime(6) not null,
    last_run_at datetime(6),
    updated_at datetime(6),
    last_status varchar(16),
    type varchar(16) not null,
    app_id varchar(36) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    token varchar(64) not null,
    name varchar(128),
    last_error varchar(1024),
    input varchar(4000),
    primary key (id)
);

create table oneai_workflow_version (
    version integer not null,
    created_at datetime(6) not null,
    app_id varchar(36) not null,
    created_by varchar(36),
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    note varchar(200),
    config mediumtext not null,
    primary key (id)
);

create index idx_api_key_tenant on oneai_api_key (tenant_id);
alter table oneai_api_key add constraint uk_api_key_hash unique (key_hash);
create index idx_account_token_user on oneai_account_token (user_id, type);
alter table oneai_account_token add constraint uk_account_token unique (token);

create index idx_app_tenant on oneai_app (tenant_id, type);

create index idx_share_tenant_app on oneai_app_share (tenant_id, app_id);
alter table oneai_app_share add constraint uk_app_share_token unique (token);

create index idx_chat_log_tenant on oneai_chat_log (tenant_id, created_at);
create index idx_chat_log_app on oneai_chat_log (tenant_id, app_id);

create index idx_chat_message_session on oneai_chat_message (tenant_id, session_id);
create index idx_chat_session_tenant_user on oneai_chat_session (tenant_id, user_id);
create index idx_file_tenant on oneai_file (tenant_id);

create index idx_kb_annotation_kb on oneai_kb_annotation (tenant_id, kb_id);
create index idx_kb_chunk_kb on oneai_kb_chunk (tenant_id, kb_id);
create index idx_kb_document_kb on oneai_kb_document (tenant_id, kb_id);
create index idx_kb_member_kb on oneai_kb_member (tenant_id, kb_id);
create index idx_training_job_kb on oneai_kb_training_job (tenant_id, kb_id, created_at);
create index idx_kb_web_source_kb on oneai_kb_web_source (tenant_id, kb_id);
create index idx_kb_tenant on oneai_knowledge_base (tenant_id);

create index idx_mcp_server_tenant on oneai_mcp_server (tenant_id);
create index idx_plugin_tenant on oneai_plugin (tenant_id);
create index idx_skill_tenant on oneai_skill (tenant_id);

alter table oneai_tenant add constraint uk_tenant_slug unique (slug);

create index idx_tenant_invite_tenant on oneai_tenant_invite (tenant_id);
alter table oneai_tenant_invite add constraint uk_tenant_invite_token unique (token);

create index idx_tenant_member_user on oneai_tenant_member (user_id);
alter table oneai_tenant_member add constraint uk_tenant_member unique (tenant_id, user_id);

create index idx_usage_tenant_time on oneai_usage_record (tenant_id, created_at);

alter table oneai_user add constraint uk_user_email unique (email);

create index idx_workflow_run_app on oneai_workflow_run (tenant_id, app_id, started_at);
create index idx_workflow_trigger_app on oneai_workflow_trigger (tenant_id, app_id);
alter table oneai_workflow_trigger add constraint uk_workflow_trigger_token unique (token);
create index idx_workflow_version_app on oneai_workflow_version (tenant_id, app_id, version);
