package com.g01.incident.config;

import com.g01.incident.common.enums.UserRole;
import com.g01.incident.security.AuthState;
import com.g01.incident.security.AuthStateProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
public class AuthStateProviderConfig {
    @Bean
    public AuthStateProvider authStateProvider(JdbcTemplate db) {
        return id -> db.query("SELECT username,role,status,token_version FROM sys_user WHERE id=?",
                (rs, row) -> new AuthState(id, rs.getString(1), UserRole.valueOf(rs.getString(2)),
                        rs.getBoolean(3), rs.getInt(4)), id).stream().findFirst().orElse(null);
    }
}
