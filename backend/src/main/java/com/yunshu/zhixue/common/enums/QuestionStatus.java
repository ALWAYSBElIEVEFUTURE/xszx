package com.yunshu.zhixue.common.enums;

/**
 * 题目状态（4 草稿为 DB 预留值，接口不接受该入参）。
 */
public enum QuestionStatus {
    ONLINE(1, "已上架"),
    OFFLINE(2, "已下架"),
    PENDING_REVIEW(3, "待审核"),
    DRAFT(4, "草稿"),
    REJECTED(5, "已驳回");

    private final int code;
    private final String label;

    QuestionStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static QuestionStatus fromCode(int code) {
        for (QuestionStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown question status code: " + code);
    }
}
