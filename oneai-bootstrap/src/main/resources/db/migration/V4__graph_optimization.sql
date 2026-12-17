-- 图谱优化：推理轨迹关联消息与反馈字段，并补充关系去重所需的查询索引。

alter table oneai_ontology_trace add column message_id varchar(36);
alter table oneai_ontology_trace add column session_id varchar(36);
alter table oneai_ontology_trace add column useful bit;
alter table oneai_ontology_trace add column feedback varchar(512);

create index idx_ontology_trace_message on oneai_ontology_trace (tenant_id, message_id);

-- 关系查重与分页读取都按 (租户, 空间, 关系类型, 起点, 终点) 命中，补组合索引
create index idx_ontology_edge_unique_lookup
    on oneai_ontology_edge (tenant_id, space_id, relation_type_id, from_id, to_id);
