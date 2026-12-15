package com.yunshu.zhixue.modules.auth.dto;

import jakarta.validation.constraints.Size;

/**
 * 更新当前管理员头像请求：avatar 为站内 /files/** 直链，空值表示恢复默认头像。
 */
public class AvatarUpdateRequest {

    @Size(max = 500, message = "头像地址长度不能超过500个字符")
    private String avatar;

    public String getAvatar() {
        return avatar;
    }

    public void setAvatar(String avatar) {
        this.avatar = avatar;
    }
}
