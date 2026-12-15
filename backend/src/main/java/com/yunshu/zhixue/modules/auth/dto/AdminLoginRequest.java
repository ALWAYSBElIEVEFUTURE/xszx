package com.yunshu.zhixue.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端后台登录请求（A-A01）：account 为用户名或手机号。
 */
public class AdminLoginRequest {

    @NotBlank(message = "请输入管理员账号")
    @Size(max = 50, message = "账号长度不能超过50个字符")
    private String account;

    @NotBlank(message = "请输入登录密码")
    @Size(max = 100, message = "密码长度不合法")
    private String password;

    public String getAccount() {
        return account;
    }

    public void setAccount(String account) {
        this.account = account;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
