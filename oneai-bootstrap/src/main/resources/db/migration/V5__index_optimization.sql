-- 补齐按文档查询分块的索引。
-- 打开文档详情时要按 (tenant_id, document_id) 取分块列表，
-- 之前只有 (tenant_id, kb_id) 索引，这条查询会退化成租户内全表扫描。
create index idx_kb_chunk_document on oneai_kb_chunk (tenant_id, document_id, seq_no);
