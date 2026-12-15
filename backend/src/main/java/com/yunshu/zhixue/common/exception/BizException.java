package com.yunshu.zhixue.common.exception;

import com.yunshu.zhixue.common.response.FieldErrorItem;
import com.yunshu.zhixue.common.response.FileErrorItem;

import java.util.List;

/**
 * 业务异常：携带业务错误码与面向用户的提示信息，由全局异常处理器统一转换为响应。
 */
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<FieldErrorItem> fieldErrors;
    private final List<FileErrorItem> fileErrors;

    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage(), null, null);
    }

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null, null);
    }

    public BizException(ErrorCode errorCode, String message, List<FieldErrorItem> fieldErrors) {
        this(errorCode, message, fieldErrors, null);
    }

    private BizException(ErrorCode errorCode, String message, List<FieldErrorItem> fieldErrors,
                         List<FileErrorItem> fileErrors) {
        super(message);
        this.errorCode = errorCode;
        this.fieldErrors = fieldErrors;
        this.fileErrors = fileErrors;
    }

    public static BizException ofFileErrors(String message, List<FileErrorItem> fileErrors) {
        return new BizException(ErrorCode.IMPORT_VALIDATION_FAILED, message, null, fileErrors);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public List<FieldErrorItem> getFieldErrors() {
        return fieldErrors;
    }

    public List<FileErrorItem> getFileErrors() {
        return fileErrors;
    }
}
