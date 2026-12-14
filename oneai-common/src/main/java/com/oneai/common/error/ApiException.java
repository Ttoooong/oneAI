package com.oneai.common.error;

import com.oneai.common.api.FieldIssue;
import java.util.List;

/**
 * 业务异常。由全局异常处理器转换为统一响应。
 */
public class ApiException extends RuntimeException {

    private final ErrorType type;
    private final List<FieldIssue> details;

    public ApiException(ErrorType type, String message) {
        this(type, message, List.of());
    }

    public ApiException(ErrorType type, String message, List<FieldIssue> details) {
        super(message);
        this.type = type;
        this.details = details == null ? List.of() : List.copyOf(details);
    }

    public ErrorType type() {
        return type;
    }

    public List<FieldIssue> details() {
        return details;
    }

    public static ApiException notFound(String message) {
        return new ApiException(ErrorType.NOT_FOUND, message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(ErrorType.FORBIDDEN, message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(ErrorType.CONFLICT, message);
    }

    public static ApiException validation(String message) {
        return new ApiException(ErrorType.VALIDATION, message);
    }

    public static ApiException upstream(String message) {
        return new ApiException(ErrorType.UPSTREAM, message);
    }
}
