-- 本体实例全文索引（可选，MySQL 8+）
--
-- 中文检索需要 ngram 分词器；索引建好后把 oneai.graph.search.mode 设为 auto（默认）即可，
-- 应用会优先使用 MATCH ... AGAINST，索引不可用时自动回退 LIKE。
--
-- 注意：该脚本不会由 Flyway 自动执行——它含 MySQL 专有语法（WITH PARSER ngram），
-- 在 H2 等测试库上无法运行。部署时由 DBA 手工执行一次即可。

alter table oneai_ontology_instance
    add fulltext index ft_ontology_instance_search (search_text) with parser ngram;

-- 校验：应能走到 fulltext 索引
explain
select id
from oneai_ontology_instance
where tenant_id = 't'
  and space_id = 's'
  and match(search_text) against('联轴器' in boolean mode);
