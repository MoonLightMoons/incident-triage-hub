package com.g01.incident.security;

/**
 * 账号状态实时查询扩展点。
 *
 * <p>按《系统设计方案》§3 要求，每个受保护请求都必须实时核对账号启用状态、最新角色与
 * token_version，而非信任 JWT 快照。阶段一仅提供骨架；阶段二实现为查询 sys_user 的
 * SysUserAuthStateProvider 即可无缝替换，无需改动拦截器。
 *
 * <p>约定：返回 null 表示"当前尚未实现库校验"，拦截器退化为信任 JWT 载荷（仅开发期行为）。
 */
@FunctionalInterface
public interface AuthStateProvider {

    AuthState load(Long userId);
}
