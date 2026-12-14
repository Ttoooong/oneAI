package com.oneai.common.api;

/**
 * 字段级错误明细。
 */
public record FieldIssue(String field, String message) {
}
