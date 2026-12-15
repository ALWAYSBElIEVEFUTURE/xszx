package com.yunshu.zhixue.common.enums;

/**
 * 学员性别。
 */
public enum Gender {
    SECRET(0, "保密"),
    MALE(1, "男"),
    FEMALE(2, "女");

    private final int code;
    private final String label;

    Gender(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Gender fromCode(int code) {
        for (Gender value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown gender code: " + code);
    }
}
