package com.oneai.api.web;

import com.oneai.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

/**
 * 从请求中读取 requestId，缺省时兜底生成。
 */
public final class RequestIds {

    private RequestIds() {
    }

    public static String of(HttpServletRequest request) {
        Object id = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return id == null ? UUID.randomUUID().toString() : id.toString();
    }
}
