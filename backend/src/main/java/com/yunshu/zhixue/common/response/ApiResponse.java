package com.yunshu.zhixue.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 统一响应结构（04 文档 D4-1 方案 A）。
 * 成功：HTTP 2xx + {code:0, message:"ok", data}；
 * 失败：真实 HTTP 状态码 + {code:业务码, message, data:null, fieldErrors}。
 */
public class ApiResponse<T> {

    private int code;
    private String message;
    private T data;
    private List<FieldErrorItem> fieldErrors;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<FileErrorItem> fileErrors;

    public ApiResponse() {
    }

    public ApiResponse(int code, String message, T data, List<FieldErrorItem> fieldErrors, List<FileErrorItem> fileErrors) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.fieldErrors = fieldErrors;
        this.fileErrors = fileErrors;
    }

    public static <T> ApiResponse<T> ok() {
        return new ApiResponse<>(0, "ok", null, null, null);
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "ok", data, null, null);
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null, null, null);
    }

    public static <T> ApiResponse<T> fail(int code, String message, List<FieldErrorItem> fieldErrors) {
        return new ApiResponse<>(code, message, null, fieldErrors, null);
    }

    public static <T> ApiResponse<T> failWithFileErrors(int code, String message, List<FileErrorItem> fileErrors) {
        return new ApiResponse<>(code, message, null, null, fileErrors);
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public List<FieldErrorItem> getFieldErrors() {
        return fieldErrors;
    }

    public void setFieldErrors(List<FieldErrorItem> fieldErrors) {
        this.fieldErrors = fieldErrors;
    }

    public List<FileErrorItem> getFileErrors() {
        return fileErrors;
    }

    public void setFileErrors(List<FileErrorItem> fileErrors) {
        this.fileErrors = fileErrors;
    }
}
