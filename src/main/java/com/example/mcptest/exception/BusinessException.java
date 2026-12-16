package com.example.mcptest.exception;

/** 允许直接展示给工具调用方的业务提示。 */
public final class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
