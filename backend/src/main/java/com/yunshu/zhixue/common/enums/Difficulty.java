package com.yunshu.zhixue.common.enums;

/**
 * 题目 / 面试题难度。
 */
public enum Difficulty {
    EASY(1, "简单"),
    MEDIUM(2, "中等"),
    HARD(3, "困难");

    private final int code;
    private final String label;

    Difficulty(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Difficulty fromCode(int code) {
        for (Difficulty value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown difficulty code: " + code);
    }
}
