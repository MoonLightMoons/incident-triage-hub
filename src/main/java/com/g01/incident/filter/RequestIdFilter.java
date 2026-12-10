package com.g01.incident.filter;

import com.g01.incident.common.context.RequestContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 为每个请求生成并透传 requestId：写入 MDC（日志）与响应头 X-Request-Id。
 *
 * <p>若客户端已带 X-Request-Id 则沿用，便于跨系统串联调用链。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    private static final int MAX_INBOUND_LENGTH = 64;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = normalize(request.getHeader(RequestContext.REQUEST_ID_HEADER));
        RequestContext.setRequestId(requestId);
        response.setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // 线程复用场景下必须清理，否则 requestId 会串到下一个请求
            RequestContext.clear();
        }
    }

    private String normalize(String inbound) {
        if (inbound != null && !inbound.isBlank() && inbound.length() <= MAX_INBOUND_LENGTH) {
            return inbound.trim();
        }
        return "req-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
