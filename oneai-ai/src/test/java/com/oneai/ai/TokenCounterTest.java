package com.oneai.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenCounterTest {

    @Test
    void 中文按字符计数() {
        assertThat(TokenCounter.estimate("退款政策")).isEqualTo(4);
    }

    @Test
    void 英文按四字符一个_token() {
        assertThat(TokenCounter.estimate("abcdefgh")).isEqualTo(2);
    }

    @Test
    void 空文本为零() {
        assertThat(TokenCounter.estimate(null)).isZero();
        assertThat(TokenCounter.estimate("   ")).isZero();
    }
}
