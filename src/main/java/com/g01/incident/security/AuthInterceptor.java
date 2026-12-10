package com.g01.incident.security;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 认证与角色准入拦截器。
 *
 * <p>校验顺序（不可调整，验收 QA-15 依赖）：
 * 1) 令牌签名与有效期；2) 服务端账号状态实时复核（启用状态、最新角色、token_version）；
 * 3) 写入线程级身份上下文；4) {@link RequireRole} 角色准入。
 *
 * <p>afterCompletion 无论成功或异常都必须清理线程上下文，避免线程复用导致身份串用。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);

    private final JwtTokenProvider tokenProvider;
    private final AuthStateProvider authStateProvider;

    public AuthInterceptor(JwtTokenProvider tokenProvider, AuthStateProvider authStateProvider) {
        this.tokenProvider = tokenProvider;
        this.authStateProvider = authStateProvider;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String token = tokenProvider.extractBearer(request.getHeader("Authorization"));
        if (token == null) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "缺少有效的访问令牌");
        }

        Claims claims;
        try {
            claims = tokenProvider.parse(token).getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("jwt rejected: type={}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.AUTH_FAILED, "访问令牌无效或已过期");
        }

        Long userId;
        try {
            userId = JwtTokenProvider.subjectAsUserId(claims);
        } catch (NumberFormatException ex) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "访问令牌无效");
        }

        UserRole role = resolveRole(userId, JwtTokenProvider.tokenVersionClaim(claims),
                JwtTokenProvider.roleClaim(claims));
        String username = JwtTokenProvider.usernameClaim(claims);

        UserContext.set(new UserContext.LoginUser(userId, username, role));
        enforceRole(handlerMethod, role);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }

    private UserRole resolveRole(Long userId, int tokenVersion, String roleSnapshot) {
        AuthState state = authStateProvider.load(userId);
        if (state == null) {
            // 阶段一尚未接入 sys_user 实时校验，退化为信任令牌快照；阶段二由 SysUserAuthStateProvider 接管
            return parseRole(roleSnapshot);
        }
        if (!state.active()) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "账号已停用，请重新登录");
        }
        if (state.tokenVersion() != tokenVersion) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "登录状态已失效，请重新登录");
        }
        return state.role();
    }

    private UserRole parseRole(String roleSnapshot) {
        if (roleSnapshot == null) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "访问令牌缺少角色信息");
        }
        try {
            return UserRole.valueOf(roleSnapshot);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.AUTH_FAILED, "访问令牌角色信息非法");
        }
    }

    private void enforceRole(HandlerMethod handlerMethod, UserRole currentRole) {
        RequireRole annotation = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(), RequireRole.class);
        if (annotation == null) {
            annotation = AnnotatedElementUtils.findMergedAnnotation(
                    handlerMethod.getBeanType(), RequireRole.class);
        }
        if (annotation == null) {
            return;
        }
        boolean allowed = Arrays.stream(annotation.value()).anyMatch(required -> required == currentRole);
        if (!allowed) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN,
                    "当前角色 " + currentRole + " 无权调用该接口");
        }
    }
}
