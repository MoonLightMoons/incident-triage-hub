package com.g01.incident.security;

import com.g01.incident.common.enums.UserRole;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 角色准入注解：标注在 Controller 类或方法上，由 AuthInterceptor 统一拦截。
 *
 * <p>仅负责"角色是否允许调用该接口"（40301）；数据归属校验（40302）必须由 Service 层独立完成。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {

    UserRole[] value();
}
