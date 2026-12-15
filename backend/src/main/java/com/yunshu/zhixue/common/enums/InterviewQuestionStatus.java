package com.yunshu.zhixue.common.enums;

/**
 * 面试题状态。
 */
public enum InterviewQuestionStatus {
    ONLINE(1, "已上架"),
    OFFLINE(2, "已下架");

    private final int code;
    private final String label;

    InterviewQuestionStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static InterviewQuestionStatus fromCode(int code) {
        for (InterviewQuestionStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown interview question status code: " + code);
    }
}
