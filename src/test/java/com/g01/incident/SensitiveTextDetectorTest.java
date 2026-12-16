package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.service.rule.SensitiveTextDetector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 敏感内容检测（对应 ASM-04 的外发约束与 QA-22 的"含敏感信息不发起外部请求"）。
 */
class SensitiveTextDetectorTest {

    @Test
    @DisplayName("手机号、身份证号会被识别")
    void phoneAndIdCard() {
        assertTrue(SensitiveTextDetector.containsSensitive("联系 13800138000 处理", null));
        assertTrue(SensitiveTextDetector.containsSensitive("身份证 110101199003071234 校验失败", null));
    }

    @Test
    @DisplayName("口令、密钥、账号赋值会被识别")
    void secretAndAccount() {
        assertTrue(SensitiveTextDetector.containsSensitive("登录失败", "password: abc123"));
        assertTrue(SensitiveTextDetector.containsSensitive("接口 401", "密钥=sk-live-xxx"));
        assertTrue(SensitiveTextDetector.containsSensitive("账号: admin 无法登录", null));
        assertTrue(SensitiveTextDetector.containsSensitive("请求头带了 Bearer eyJhbGciOiJIUzI1NiJ9", null));
    }

    @Test
    @DisplayName("普通故障描述不会误判")
    void normalTextIsNotSensitive() {
        assertFalse(SensitiveTextDetector.containsSensitive(
                "统一认证平台登录全部失败", "全校师生访问时返回 502，工单号 INC20260101-E1A1A。"));
        assertFalse(SensitiveTextDetector.containsSensitive(
                "选课页面响应超时", "12 月 14 日 13:37 起选课提交平均耗时超过 30 秒。"));
        assertFalse(SensitiveTextDetector.containsSensitive(null, null));
    }

    @Test
    @DisplayName("工单号、时间戳等长数字串不会被当成手机号")
    void businessNumbersAreNotMistaken() {
        assertFalse(SensitiveTextDetector.containsSensitive("INC20260101-E1A1A", "20260101130000"));
    }
}
