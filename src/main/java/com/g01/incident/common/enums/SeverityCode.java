package com.g01.incident.common.enums;

/**
 * 故障等级字典编码。分数区间始终动态读取 biz_severity_rule，禁止在代码中硬编码阈值。
 */
public enum SeverityCode {
    P0, P1, P2, P3
}
