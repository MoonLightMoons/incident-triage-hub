package com.g01.incident.config;

import com.g01.incident.security.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 配置：注册认证与角色准入拦截器。
 *
 * <p>拦截范围限定 /api/**，免认证路径由 app.security.white-list 配置（健康检查、公开注册、登录）。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final SecurityProperties securityProperties;

    public WebMvcConfig(AuthInterceptor authInterceptor, SecurityProperties securityProperties) {
        this.authInterceptor = authInterceptor;
        this.securityProperties = securityProperties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(securityProperties.getWhiteList());
    }
}
