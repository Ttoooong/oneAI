package com.oneai.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 错误描述：{@code type} 为稳定的机器可读错误类型，{@code message} 面向人，
 * {@code details} 承载字段级校验问题。
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String type, String message, List<FieldIssue> details) {

    public static ApiError of(String type, String message) {
        return new ApiError(type, message, List.of());
    }
}
