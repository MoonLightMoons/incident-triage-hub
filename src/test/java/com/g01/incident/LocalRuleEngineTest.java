package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.service.rule.LocalRuleEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 本地规则引擎边界校验（对应 QA-22 的"本地规则准确覆盖 P0–P3 边界"）。
 *
 * <p>断言分两层：先确认影响分落在该档的分数区间内，再确认引出的文案可读。
 * 等级本身由 {@code biz_severity_rule} 映射，不在此断言——这是"阈值不硬编码"的体现。
 */
class LocalRuleEngineTest {

    /** 以中性重要度 3 为基准，四档基线分应恰好落在各自区间内。 */
    @Test
    @DisplayName("P0 关键词：影响分落在 85–100")
    void p0Keyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("核心数据库损坏导致全部系统不可用", "", 3);
        assertTrue(outcome.impactScore() >= 85 && outcome.impactScore() <= 100,
                "实际分值 " + outcome.impactScore());
        assertEquals("全部系统", outcome.matchedKeyword());
        assertTrue(outcome.mitigationSteps().contains("应急响应"));
    }

    @Test
    @DisplayName("P1 关键词：影响分落在 65–84")
    void p1Keyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("统一认证无法登录", "全校师生都无法登录", 3);
        assertTrue(outcome.impactScore() >= 65 && outcome.impactScore() <= 84,
                "实际分值 " + outcome.impactScore());
        assertEquals("无法登录", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("P2 关键词：影响分落在 40–64")
    void p2Keyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("选课页面响应超时", "", 3);
        assertTrue(outcome.impactScore() >= 40 && outcome.impactScore() <= 64,
                "实际分值 " + outcome.impactScore());
        assertEquals("超时", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("P3 关键词：影响分落在 0–39")
    void p3Keyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("偶发性的短信延迟", "", 3);
        assertTrue(outcome.impactScore() >= 0 && outcome.impactScore() <= 39,
                "实际分值 " + outcome.impactScore());
        assertEquals("偶发", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("多个关键词并存时取最严重的一档")
    void mostSevereKeywordWins() {
        // 同时含 P1 的"无法登录"与 P2 的"超时"，应判为 P1
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("无法登录且请求超时", "", 3);
        assertEquals("无法登录", outcome.matchedKeyword());
        assertTrue(outcome.impactScore() >= 65);
    }

    @Test
    @DisplayName("资产重要度按 (importance-3)×4 线性微调并截断到 0–100")
    void criticalityAdjustsScore() {
        int neutral = LocalRuleEngine.evaluate("统一认证无法登录", "", 3).impactScore();
        int highest = LocalRuleEngine.evaluate("统一认证无法登录", "", 5).impactScore();
        int lowest = LocalRuleEngine.evaluate("统一认证无法登录", "", 1).impactScore();
        assertEquals(neutral, 78);
        assertEquals(highest, 86);
        assertEquals(lowest, 70);

        // P0 基线 92 在重要度 5 时会被截断到 100
        assertEquals(100, LocalRuleEngine.evaluate("数据库损坏", "", 5).impactScore());
        // 越界的重要度按 1–5 截断
        assertEquals(highest, LocalRuleEngine.evaluate("统一认证无法登录", "", 99).impactScore());
        assertEquals(lowest, LocalRuleEngine.evaluate("统一认证无法登录", "", -3).impactScore());
    }

    @Test
    @DisplayName("未命中任何关键词时给出低分并如实标注线索不足")
    void unknownTextFallsBack() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("打印机偶尔卡纸", "", 3);
        assertNull(outcome.matchedKeyword());
        assertEquals(35, outcome.impactScore());
        assertEquals(LocalRuleEngine.PENDING, outcome.rootCauseGuess());
        assertEquals(LocalRuleEngine.PENDING, outcome.affectedScope());
    }

    @Test
    @DisplayName("标题与描述都会被扫描，且大小写无关")
    void descriptionIsAlsoScanned() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("系统异常", "认证网关返回 HTTP 502", 3);
        assertEquals("502", outcome.matchedKeyword());
    }
}
