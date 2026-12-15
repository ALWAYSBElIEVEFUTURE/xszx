package com.yunshu.zhixue.common.response;

/**
 * 批量导入失败时的行级错误明细（业务码 30005 专用）。
 */
public record FileErrorItem(Integer row, String field, String reason) {
}
