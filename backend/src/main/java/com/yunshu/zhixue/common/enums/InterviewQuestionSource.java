package com.yunshu.zhixue.common.enums;

/**
 * 面试题来源（1 知识库文档解析为历史值，不再产生）。
 */
public enum InterviewQuestionSource {
    DOCUMENT_PARSE(1, "知识库文档解析"),
    MANUAL(2, "手工录入"),
    EXCEL_IMPORT(3, "手动导入");

    private final int code;
    private final String label;

    InterviewQuestionSource(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static InterviewQuestionSource fromCode(int code) {
        for (InterviewQuestionSource value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown interview question source code: " + code);
    }
}
