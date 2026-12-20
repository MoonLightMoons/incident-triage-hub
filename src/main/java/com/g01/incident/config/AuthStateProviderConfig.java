package com.g01.incident.config;

import com.g01.incident.mapper.UserMapper;
import com.g01.incident.security.AuthStateProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AuthStateProviderConfig {
    @Bean
    public AuthStateProvider authStateProvider(UserMapper users) {
        return users::authState;
    }
}
