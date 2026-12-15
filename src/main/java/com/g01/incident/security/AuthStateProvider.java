package com.g01.incident.security;

/** 实时读取账号，账号不存在时返回 null 并拒绝访问。 */
@FunctionalInterface
public interface AuthStateProvider {

    AuthState load(Long userId);
}
