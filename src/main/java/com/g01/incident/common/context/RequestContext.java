package com.g01.incident.common.context;

import org.slf4j.MDC;

/**
 * 请求级上下文：承载 requestId（走 MDC，供日志与响应体共用）。
 */
public final class RequestContext {

    public static final String REQUEST_ID_KEY = "requestId";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private RequestContext() {
    }

    public static String currentRequestId() {
        String value = MDC.get(REQUEST_ID_KEY);
        return value == null ? "-" : value;
    }

    public static void setRequestId(String requestId) {
        MDC.put(REQUEST_ID_KEY, requestId);
    }

    public static void clear() {
        MDC.remove(REQUEST_ID_KEY);
    }
}
