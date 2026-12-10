package com.g01.incident.security;

import com.g01.incident.common.enums.UserRole;

/**
 * 服务端权威账号状态快照，用于每次受保护请求的实时复核。
 *
 * <p>JWT 载荷中的角色只是签发时刻的旧快照，实际鉴权一律以本对象为准。
 */
public record AuthState(Long userId, String username, UserRole role, boolean active, int tokenVersion) {
}
