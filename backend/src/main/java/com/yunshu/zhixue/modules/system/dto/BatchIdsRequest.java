package com.yunshu.zhixue.modules.system.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 批量删除请求（A-M06）。
 */
public class BatchIdsRequest {

    @NotEmpty(message = "请选择要删除的用户")
    @Size(max = 100, message = "单次最多删除100个用户")
    private List<Long> ids;

    public List<Long> getIds() {
        return ids;
    }

    public void setIds(List<Long> ids) {
        this.ids = ids;
    }
}
