package com.yunshu.zhixue.common.response;

/**
 * 参数校验失败时的字段级错误明细。
 */
public record FieldErrorItem(String field, String reason) {
}
