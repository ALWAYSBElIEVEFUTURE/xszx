package com.yunshu.zhixue.modules.subject.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 上移 / 下移请求（A-S05 / A-S09）。
 */
public class SortRequest {

    @NotNull(message = "排序对象ID不能为空")
    private Long id;

    @NotBlank(message = "移动方向不能为空")
    @Pattern(regexp = "up|down", message = "移动方向只能为 up 或 down")
    private String move;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMove() {
        return move;
    }

    public void setMove(String move) {
        this.move = move;
    }
}
