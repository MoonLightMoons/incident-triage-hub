package com.g01.incident.config;

import com.g01.incident.security.AuthStateProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 账号状态校验的兜底装配。
 *
 * <p>必须独立于 WebMvcConfig 声明，否则会形成
 * WebMvcConfig → AuthInterceptor → AuthStateProvider → WebMvcConfig 的构造器循环依赖。
 *
 * <p>阶段一返回 null（拦截器退化为信任 JWT 快照）；阶段二提供 SysUserAuthStateProvider 实现后，
 * 本 Bean 因 @ConditionalOnMissingBean 自动失效。
 */
@Configuration
public class AuthStateProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(AuthStateProviderConfig.class);

    @Bean
    @ConditionalOnMissingBean(AuthStateProvider.class)
    public AuthStateProvider fallbackAuthStateProvider() {
        log.warn("未发现 AuthStateProvider 实现，认证退化为信任 JWT 快照；请在阶段二接入 sys_user 实时校验");
        return userId -> null;
    }
}
