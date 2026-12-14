package com.oneai.kb.vector;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryVectorStoreTest {

    @Test
    void 应返回最相似的向量() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                new VectorRecord("c1", "t1", "kb1", "d1", new float[]{1f, 0f}),
                new VectorRecord("c2", "t1", "kb1", "d1", new float[]{0f, 1f})));

        List<VectorMatch> matches = store.search("t1", List.of("kb1"), new float[]{0.9f, 0.1f}, 2);

        assertThat(matches).isNotEmpty();
        assertThat(matches.get(0).chunkId()).isEqualTo("c1");
    }

    @Test
    void 租户之间互相隔离() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(new VectorRecord("c1", "t1", "kb1", "d1", new float[]{1f, 0f})));

        assertThat(store.search("t2", List.of("kb1"), new float[]{1f, 0f}, 5)).isEmpty();
    }

    @Test
    void 按知识库过滤() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                new VectorRecord("c1", "t1", "kb1", "d1", new float[]{1f, 0f}),
                new VectorRecord("c2", "t1", "kb2", "d2", new float[]{1f, 0f})));

        assertThat(store.search("t1", List.of("kb2"), new float[]{1f, 0f}, 5))
                .extracting(VectorMatch::chunkId)
                .containsExactly("c2");
    }

    @Test
    void 删除文档后不可检索() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(new VectorRecord("c1", "t1", "kb1", "d1", new float[]{1f, 0f})));
        store.deleteByDocument("t1", "d1");

        assertThat(store.search("t1", List.of("kb1"), new float[]{1f, 0f}, 5)).isEmpty();
    }
}
