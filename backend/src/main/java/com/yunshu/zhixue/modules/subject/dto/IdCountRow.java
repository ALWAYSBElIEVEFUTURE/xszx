package com.yunshu.zhixue.modules.subject.dto;

/**
 * 聚合统计行（id → 计数），供学科卡片与统计卡批量计数使用。
 */
public class IdCountRow {

    private Long id;

    private Long total;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTotal() {
        return total;
    }

    public void setTotal(Long total) {
        this.total = total;
    }
}
