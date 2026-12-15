package com.yunshu.zhixue.common.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Web 请求工具。
 */
public final class WebUtils {

    private WebUtils() {
    }

    /**
     * 获取客户端 IP：优先 X-Forwarded-For 第一段，其次 X-Real-IP，最后 remoteAddr。
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
