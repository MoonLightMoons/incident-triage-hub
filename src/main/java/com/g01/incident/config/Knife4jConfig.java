package com.g01.incident.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j / OpenAPI 文档配置。dev 环境启用（/doc.html），prod 环境由 application-prod.yml 关闭。
 *
 * <p>注册全局 Bearer JWT 鉴权方案，便于在 Knife4j 页面一键粘贴登录令牌调试全部受保护接口。
 */
@Configuration
public class Knife4jConfig {

    private static final String SECURITY_SCHEME_NAME = "BearerAuth";

    @Bean
    public OpenAPI incidentTriageOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("T12 事件分级与影响评估助手 API")
                        .description("统一响应用 Result<T> 封装；受保护接口需携带 Authorization: Bearer <token>")
                        .version("v1.0.0")
                        .license(new License().name("Course Project")))
                .components(new Components().addSecuritySchemes(
                        SECURITY_SCHEME_NAME,
                        new SecurityScheme()
                                .name("Authorization")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("调用 /api/auth/login 获取 accessToken 后在此粘贴（无需手动加 Bearer 前缀）")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
