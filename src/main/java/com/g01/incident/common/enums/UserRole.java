package com.g01.incident.common.enums;

/**
 * 业务角色，与 sys_user.role 一一对应。每个账号仅绑定单一角色。
 */
public enum UserRole {
    /** 上报人：提单、补充描述、撤回、复测确认。 */
    REPORTER,
    /** 评估师：认领定级、驳回、处置、提请验证、复评。 */
    ANALYST,
    /** 管理员：用户/资产/分级规则维护、归档、统计报表。 */
    ADMIN
}
