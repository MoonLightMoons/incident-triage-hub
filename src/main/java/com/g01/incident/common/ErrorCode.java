package com.g01.incident.common;

import org.springframework.http.HttpStatus;

/**
 * 全局业务错误码字典。
 *
 * <p>与《API 契约》§7 一一对应。对外响应同时包含 HTTP 状态码与业务码，
 * 客户端应以业务码为准做分支处理。新增错误码前须先同步契约文档。
 */
public enum ErrorCode {

    SUCCESS(200, HttpStatus.OK, "成功"),

    PARAM_INVALID(40001, HttpStatus.BAD_REQUEST, "请求参数校验未通过"),
    AUTH_FAILED(40101, HttpStatus.UNAUTHORIZED, "认证失败，请重新登录"),
    ROLE_FORBIDDEN(40301, HttpStatus.FORBIDDEN, "当前角色无权执行该操作"),
    DATA_FORBIDDEN(40302, HttpStatus.FORBIDDEN, "无权访问该数据"),
    RESOURCE_NOT_FOUND(40401, HttpStatus.NOT_FOUND, "目标资源不存在"),

    STATUS_CONFLICT(40901, HttpStatus.CONFLICT, "当前状态不支持该操作"),
    DUPLICATE_SUBMIT(40902, HttpStatus.CONFLICT, "检测到重复提交"),
    VERSION_CONFLICT(40903, HttpStatus.CONFLICT, "数据版本已过期或已被他人抢先处理，请刷新后重试"),
    DUPLICATE_RESOURCE(40904, HttpStatus.CONFLICT, "唯一标识已被占用"),
    LAST_ADMIN_PROTECTED(40905, HttpStatus.CONFLICT, "系统必须保留至少一名启用状态的管理员"),

    SYSTEM_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "系统内部错误"),
    DB_UNAVAILABLE(50301, HttpStatus.SERVICE_UNAVAILABLE, "数据库连接不可用");

    private final int code;
    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int code() {
        return code;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
