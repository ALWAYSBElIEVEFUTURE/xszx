package com.yunshu.zhixue.common.enums;

/**
 * 学员账号状态。
 */
public enum StudentStatus {
    DISABLED(0, "已禁用"),
    ENABLED(1, "已启用");

    private final int code;
    private final String label;

    StudentStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static StudentStatus fromCode(int code) {
        for (StudentStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown student status code: " + code);
    }
}
