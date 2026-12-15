package com.yunshu.zhixue.common.enums;

/**
 * 阶段状态。
 */
public enum StageStatus {
    DISABLED(0, "禁用"),
    ENABLED(1, "启用");

    private final int code;
    private final String label;

    StageStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static StageStatus fromCode(int code) {
        for (StageStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown stage status code: " + code);
    }
}
