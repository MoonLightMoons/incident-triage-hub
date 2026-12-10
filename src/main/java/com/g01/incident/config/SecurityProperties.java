package com.g01.incident.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 安全相关可配置项。
 */
@Component
@ConfigurationProperties(prefix = "app.security")
public class SecurityProperties {

    /** 免认证路径（健康检查、公开注册、登录）。其余 /api/** 一律要求 Bearer 令牌。 */
    private List<String> whiteList = new ArrayList<>();

    public List<String> getWhiteList() {
        return whiteList;
    }

    public void setWhiteList(List<String> whiteList) {
        this.whiteList = whiteList;
    }
}
