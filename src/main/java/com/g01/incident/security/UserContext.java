package com.g01.incident.security;

import com.g01.incident.common.enums.UserRole;

/**
 * 当前请求的登录身份。由 AuthInterceptor 在 preHandle 时写入、afterCompletion 时强制清空。
 *
 * <p>业务层严禁从请求参数或请求体读取操作者身份，一律通过 {@link UserContext#require()} 获取。
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public record LoginUser(Long userId, String username, UserRole role, int tokenVersion) {
    }

    public static void set(LoginUser loginUser) {
        HOLDER.set(loginUser);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static LoginUser require() {
        LoginUser loginUser = HOLDER.get();
        if (loginUser == null) {
            throw new IllegalStateException("当前请求缺少登录上下文");
        }
        return loginUser;
    }

    public static Long currentUserId() {
        return require().userId();
    }

    public static UserRole currentRole() {
        return require().role();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
