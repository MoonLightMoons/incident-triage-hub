package com.g01.incident.common;

import com.g01.incident.common.context.RequestContext;

/**
 * 统一响应封装，固定四字段：code / message / data / requestId。
 *
 * <p>所有 Controller 的返回值必须经由此类包装；requestId 由 RequestIdFilter 写入 MDC 后在此自动带出，
 * 便于客户端报错时与服务端日志串联。
 *
 * @param <T> 业务载荷类型，无载荷时为 {@link Void}
 */
public class Result<T> {

    private final int code;
    private final String message;
    private final T data;
    private final String requestId;

    private Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.requestId = RequestContext.currentRequestId();
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.SUCCESS.code(), ErrorCode.SUCCESS.defaultMessage(), data);
    }

    public static Result<Void> ok() {
        return new Result<>(ErrorCode.SUCCESS.code(), ErrorCode.SUCCESS.defaultMessage(), null);
    }

    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.code(), errorCode.defaultMessage(), null);
    }

    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.code(), message, null);
    }

    /** 失败但需附带结构化载荷（如参数校验的 fieldErrors 数组）。 */
    public static <T> Result<T> fail(ErrorCode errorCode, String message, T data) {
        return new Result<>(errorCode.code(), message, data);
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public T getData() {
        return data;
    }

    public String getRequestId() {
        return requestId;
    }
}
