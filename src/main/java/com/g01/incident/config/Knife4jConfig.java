package com.g01.incident.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j / OpenAPI 文档配置。dev 环境启用，prod 环境由 application-prod.yml 关闭。
 */
@Configuration
public class Knife4jConfig {

    @Bean
    public OpenAPI incidentTriageOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("T12 事件分级与影响评估助手 API")
                .description("统一响应用 Result<T> 封装；受保护接口需携带 Authorization: Bearer <token>")
                .version("v1.0.0")
                .license(new License().name("Course Project")));
    }
}
