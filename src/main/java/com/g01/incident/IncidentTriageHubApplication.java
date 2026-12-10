package com.g01.incident;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 应用入口。
 *
 * <p>启动前必须注入 DB_URL / DB_USERNAME / DB_PASSWORD / JWT_SECRET（dev 环境可用占位密钥）。
 */
@SpringBootApplication
@MapperScan("com.g01.incident.mapper")
public class IncidentTriageHubApplication {

    public static void main(String[] args) {
        SpringApplication.run(IncidentTriageHubApplication.class, args);
    }
}
