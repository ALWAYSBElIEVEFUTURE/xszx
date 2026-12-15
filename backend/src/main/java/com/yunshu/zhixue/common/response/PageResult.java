package com.yunshu.zhixue.common.response;

import java.util.List;

/**
 * 分页响应结构（04 文档 2.4）：{ list, total, page, pageSize }。
 */
public record PageResult<T>(List<T> list, long total, long page, long pageSize) {

    public static <T> PageResult<T> of(List<T> list, long total, long page, long pageSize) {
        return new PageResult<>(list, total, page, pageSize);
    }
}
