package com.oneai.modelgateway;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * 计费：按模型定义的「每百万 token」单价换算成本。
 *
 * <p>价格缺失时成本为 0，但用量仍然记录，避免因为未配置价格丢失计量。
 */
@Component
public class PricingCalculator {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final int SCALE = 8;

    public BigDecimal cost(BigDecimal inputPricePerMillion, BigDecimal outputPricePerMillion,
                           int promptTokens, int completionTokens) {
        BigDecimal input = inputPricePerMillion == null ? BigDecimal.ZERO : inputPricePerMillion;
        BigDecimal output = outputPricePerMillion == null ? BigDecimal.ZERO : outputPricePerMillion;
        BigDecimal promptCost = input.multiply(BigDecimal.valueOf(promptTokens));
        BigDecimal completionCost = output.multiply(BigDecimal.valueOf(completionTokens));
        return promptCost.add(completionCost).divide(MILLION, SCALE, RoundingMode.HALF_UP);
    }
}
