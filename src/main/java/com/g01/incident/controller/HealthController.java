package com.g01.incident.controller;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.Result;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查（契约 #01，免登录）。
 *
 * <p>数据库连通返回 200 / UP；不可达返回 503 / 50301 / DOWN。
 * 响应体严禁暴露数据库地址、账号凭据或底层异常堆栈。
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);
    private static final int QUERY_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/health")
    public ResponseEntity<Result<Map<String, Object>>> health() {
        boolean databaseUp = probeDatabase();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", databaseUp ? "UP" : "DOWN");

        if (databaseUp) {
            return ResponseEntity.ok(Result.ok(payload));
        }
        return ResponseEntity.status(ErrorCode.DB_UNAVAILABLE.httpStatus())
                .body(Result.fail(ErrorCode.DB_UNAVAILABLE, ErrorCode.DB_UNAVAILABLE.defaultMessage(), payload));
    }

    private boolean probeDatabase() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            try (ResultSet resultSet = statement.executeQuery("SELECT 1")) {
                return resultSet.next();
            }
        } catch (SQLException ex) {
            // 只记录异常类型，不输出连接串或凭据
            log.warn("health probe failed: type={}", ex.getClass().getSimpleName());
            return false;
        }
    }
}
