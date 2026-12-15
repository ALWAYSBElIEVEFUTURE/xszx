package com.yunshu.zhixue.common.enums;

/**
 * 学习路线状态。
 */
public enum RouteStatus {
    DISABLED(0, "禁用"),
    ENABLED(1, "启用");

    private final int code;
    private final String label;

    RouteStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static RouteStatus fromCode(int code) {
        for (RouteStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown route status code: " + code);
    }
}
