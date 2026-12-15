package com.yunshu.zhixue.modules.system.dto;

/**
 * 重置密码响应（A-M07）：仅返回一次明文默认密码，不落库。
 */
public record ResetPasswordResponse(String defaultPassword) {
}
