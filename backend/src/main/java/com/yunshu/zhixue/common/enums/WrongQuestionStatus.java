package com.yunshu.zhixue.common.enums;

/**
 * 错题状态。
 */
public enum WrongQuestionStatus {
    TO_REVIEW(1, "待复习"),
    MASTERED(2, "已掌握");

    private final int code;
    private final String label;

    WrongQuestionStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static WrongQuestionStatus fromCode(int code) {
        for (WrongQuestionStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown wrong question status code: " + code);
    }
}
