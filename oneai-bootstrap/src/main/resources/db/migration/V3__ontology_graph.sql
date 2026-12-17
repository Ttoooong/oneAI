-- 本体（知识图谱）模块建表 + 推理轨迹表。
--
-- 本体模块此前只有实体类、没有对应迁移脚本，生产环境 ddl-auto=validate 会直接启动失败。
-- 这里补齐全部表结构，并新增推理路径追溯表 oneai_ontology_trace。

create table if not exists oneai_ontology_space (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_key varchar(64) not null,
    name varchar(128) not null,
    description varchar(512),
    icon varchar(8),
    status varchar(16) not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_group (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    group_key varchar(128) not null,
    name varchar(128) not null,
    description varchar(512),
    sort_order integer not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_type (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    kind varchar(16) not null,
    api_name varchar(128) not null,
    display_name varchar(128) not null,
    description varchar(1024),
    group_id varchar(36),
    definition_json TEXT,
    status varchar(16) not null,
    instance_count integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_instance (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    type_id varchar(36) not null,
    business_key varchar(256) not null,
    title varchar(512) not null,
    properties_json TEXT,
    search_text varchar(4000),
    source varchar(16) not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_edge (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    relation_type_id varchar(36) not null,
    from_id varchar(36) not null,
    to_id varchar(36) not null,
    properties_json TEXT,
    source varchar(16) not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_mapping (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    name varchar(128) not null,
    source_kind varchar(24) not null,
    source_ref varchar(36),
    target_type_id varchar(36),
    rules_json TEXT,
    status varchar(16) not null,
    last_run_at datetime(6),
    last_run_summary varchar(1024),
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_package (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    name varchar(128) not null,
    version varchar(32) not null,
    content_json TEXT,
    status varchar(16) not null,
    type_count integer not null,
    group_count integer not null,
    created_at datetime(6) not null,
    published_at datetime(6),
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_history (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    target_kind varchar(16) not null,
    target_id varchar(36),
    target_name varchar(256),
    action varchar(16) not null,
    before_json TEXT,
    after_json TEXT,
    operator_id varchar(36),
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create table if not exists oneai_ontology_issue (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    kind varchar(16) not null,
    severity varchar(16) not null,
    code varchar(64) not null,
    message varchar(512) not null,
    target_kind varchar(16),
    target_id varchar(36),
    status varchar(16) not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

-- 推理路径追溯：每次 GraphRAG 检索留下当时的种子、子图与事实快照
create table if not exists oneai_ontology_trace (
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    space_id varchar(36) not null,
    query varchar(1024) not null,
    origin varchar(16) not null,
    seed_titles_json TEXT,
    slice_json TEXT,
    facts_json TEXT,
    text TEXT,
    node_count integer not null,
    edge_count integer not null,
    fact_count integer not null,
    elapsed_ms bigint not null,
    created_at datetime(6) not null,
    primary key (id)
) engine=InnoDB;

create index idx_ontology_space_tenant on oneai_ontology_space (tenant_id, space_key);
create index idx_ontology_group_space on oneai_ontology_group (tenant_id, space_id);
create index idx_ontology_type_space on oneai_ontology_type (tenant_id, space_id, kind);
create index idx_ontology_type_api on oneai_ontology_type (tenant_id, space_id, api_name);
create index idx_ontology_instance_type on oneai_ontology_instance (tenant_id, space_id, type_id);
create index idx_ontology_instance_key on oneai_ontology_instance (tenant_id, space_id, business_key);
create index idx_ontology_edge_from on oneai_ontology_edge (tenant_id, space_id, from_id);
create index idx_ontology_edge_to on oneai_ontology_edge (tenant_id, space_id, to_id);
create index idx_ontology_edge_rel on oneai_ontology_edge (tenant_id, space_id, relation_type_id);
create index idx_ontology_mapping_space on oneai_ontology_mapping (tenant_id, space_id);
create index idx_ontology_package_space on oneai_ontology_package (tenant_id, space_id);
create index idx_ontology_history_space on oneai_ontology_history (tenant_id, space_id, created_at);
create index idx_ontology_issue_space on oneai_ontology_issue (tenant_id, space_id, kind, status);
create index idx_ontology_trace_space on oneai_ontology_trace (tenant_id, space_id, created_at);
