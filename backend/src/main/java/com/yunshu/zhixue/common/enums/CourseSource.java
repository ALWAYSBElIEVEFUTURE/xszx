package com.yunshu.zhixue.common.enums;

/**
 * 课程来源。
 */
public enum CourseSource {
    BILIBILI(1, "B站"),
    OTHER(2, "其他");

    private final int code;
    private final String label;

    CourseSource(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static CourseSource fromCode(int code) {
        for (CourseSource value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown course source code: " + code);
    }
}
