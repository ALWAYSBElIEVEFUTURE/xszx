package com.yunshu.zhixue.common.enums;

/**
 * 题目类型（API 取值 = DB 存储值）。
 */
public enum QuestionType {
    SINGLE(1, "单选"),
    MULTIPLE(2, "多选"),
    JUDGE(3, "判断"),
    SHORT_ANSWER(4, "简答");

    private final int code;
    private final String label;

    QuestionType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static QuestionType fromCode(int code) {
        for (QuestionType value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown question type code: " + code);
    }
}
