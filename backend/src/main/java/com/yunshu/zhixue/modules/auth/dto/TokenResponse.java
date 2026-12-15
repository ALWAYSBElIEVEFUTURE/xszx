package com.yunshu.zhixue.modules.auth.dto;

/**
 * 双令牌响应：accessToken 放 Authorization 头，refreshToken 放 X-Refresh-Token 头。
 */
public record TokenResponse(String accessToken, String refreshToken) {
}
