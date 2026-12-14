package com.oneai.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 统一响应体：{@code requestId} 便于排障，{@code success} 表示业务成败，
 * 失败时 {@code error} 非空、{@code data} 为空。HTTP 状态码正常参与语义表达。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApiResult<T>(String requestId, boolean success, T data, ApiError error) {

    public static <T> ApiResult<T> ok(String requestId, T data) {
        return new ApiResult<>(requestId, true, data, null);
    }

    public static <T> ApiResult<T> fail(String requestId, ApiError error) {
        return new ApiResult<>(requestId, false, null, error);
    }
}
