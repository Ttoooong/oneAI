package com.oneai.modelgateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * 凭据加密与计费换算。
 */
class CredentialAndPricingTest {

    @Test
    void 加密后可解密且密文不含明文() {
        ProviderCredentialCipher cipher = new ProviderCredentialCipher("master-key-for-test");
        String encrypted = cipher.encrypt("sk-secret-value");

        assertThat(encrypted).doesNotContain("sk-secret-value");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("sk-secret-value");
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    void 不同密文可解密且主密钥不匹配时失败() {
        ProviderCredentialCipher first = new ProviderCredentialCipher("master-key-a");
        ProviderCredentialCipher second = new ProviderCredentialCipher("master-key-b");
        String encrypted = first.encrypt("token");

        assertThat(first.decrypt(encrypted)).isEqualTo("token");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> second.decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("解密失败");
    }

    @Test
    void 成本按每百万token换算() {
        PricingCalculator calculator = new PricingCalculator();
        BigDecimal cost = calculator.cost(new BigDecimal("2"), new BigDecimal("8"), 500_000, 250_000);
        assertThat(cost).isEqualByComparingTo(new BigDecimal("3.00000000"));
    }

    @Test
    void 未配置价格时成本为零() {
        assertThat(new PricingCalculator().cost(null, null, 1000, 1000))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }
}
