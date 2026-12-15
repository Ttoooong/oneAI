package com.oneai.common.web;

import com.oneai.common.api.ApiError;
import com.oneai.common.api.ApiResult;
import com.oneai.common.api.FieldIssue;
import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.common.text.Redactor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 统一异常处理：把异常映射为 oneAI 自有错误结构，并保持正确的 HTTP 语义。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResult<Void>> handleApi(ApiException ex, HttpServletRequest request) {
        ApiError error = new ApiError(ex.type().name(), Redactor.redact(ex.getMessage()), ex.details());
        return ResponseEntity.status(ex.type().httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResult.fail(requestId(request), error));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResult<Void>> handleInvalidBody(MethodArgumentNotValidException ex,
                                                             HttpServletRequest request) {
        List<FieldIssue> details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldIssue(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return validationResponse(requestId(request), details);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResult<Void>> handleBind(BindException ex, HttpServletRequest request) {
        List<FieldIssue> details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldIssue(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return validationResponse(requestId(request), details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResult<Void>> handleConstraint(ConstraintViolationException ex,
                                                            HttpServletRequest request) {
        List<FieldIssue> details = ex.getConstraintViolations().stream()
                .map(v -> new FieldIssue(String.valueOf(v.getPropertyPath()), v.getMessage()))
                .toList();
        return validationResponse(requestId(request), details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResult<Void>> handleUnreadable(HttpMessageNotReadableException ex,
                                                            HttpServletRequest request) {
        ApiError error = new ApiError(ErrorType.VALIDATION.name(), "请求体格式无法解析", List.of());
        return ResponseEntity.status(ErrorType.VALIDATION.httpStatus())
                .body(ApiResult.fail(requestId(request), error));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResult<Void>> handleConflict(DataIntegrityViolationException ex,
                                                          HttpServletRequest request) {
        ApiError error = new ApiError(ErrorType.CONFLICT.name(), "数据冲突，请检查唯一性字段", List.of());
        return ResponseEntity.status(ErrorType.CONFLICT.httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResult.fail(requestId(request), error));
    }

    /** 未匹配到任何路由时返回 404，而不是把它当成服务端错误。 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNoResource(NoResourceFoundException ex,
                                                            HttpServletRequest request) {
        ApiError error = new ApiError(ErrorType.NOT_FOUND.name(), "接口不存在", List.of());
        return ResponseEntity.status(ErrorType.NOT_FOUND.httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResult.fail(requestId(request), error));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleUnexpected(Exception ex, HttpServletRequest request) {
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        log.error("unexpected error", ex);
        ApiError error = new ApiError(ErrorType.INTERNAL.name(), Redactor.redact(message), List.of());
        return ResponseEntity.status(ErrorType.INTERNAL.httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResult.fail(requestId(request), error));
    }

    private static ResponseEntity<ApiResult<Void>> validationResponse(String requestId,
                                                                      List<FieldIssue> details) {
        ApiError error = new ApiError(ErrorType.VALIDATION.name(), "请求参数校验未通过", details);
        return ResponseEntity.status(ErrorType.VALIDATION.httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResult.fail(requestId, error));
    }

    private static String requestId(HttpServletRequest request) {
        Object id = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return id == null ? UUID.randomUUID().toString() : id.toString();
    }
}
