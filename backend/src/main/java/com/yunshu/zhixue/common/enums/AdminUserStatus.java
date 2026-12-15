package com.yunshu.zhixue.common.enums;

/**
 * 后台账号状态。
 */
public enum AdminUserStatus {
    DISABLED(0, "禁用"),
    ENABLED(1, "启用");

    private final int code;
    private final String label;

    AdminUserStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static AdminUserStatus fromCode(int code) {
        for (AdminUserStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown admin user status code: " + code);
    }
}
