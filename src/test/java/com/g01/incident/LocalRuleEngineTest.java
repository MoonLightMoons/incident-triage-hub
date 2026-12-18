package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.exception.BusinessException;
import com.g01.incident.service.rule.LocalRuleEngine;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 本地规则引擎口径校验。
 *
 * <p>评分公式取自 [后端设计](docs/backend.md)：资产重要度基础分 0/10/20/30/40，
 * 关键词加分仅取最高命中档（+15 / +35 / +60），总分截断 0–100。
 * 因此"重要度 5 + 全校断网"必须得到 100 分，"重要度 5 + 登录失败"必须得到 75 分。
 */
class LocalRuleEngineTest {

    @Test
    @DisplayName("资产基础分：重要度 1–5 → 0/10/20/30/40")
    void assetBaseScore() {
        assertEquals(0, LocalRuleEngine.assetBaseScore(1));
        assertEquals(10, LocalRuleEngine.assetBaseScore(2));
        assertEquals(20, LocalRuleEngine.assetBaseScore(3));
        assertEquals(30, LocalRuleEngine.assetBaseScore(4));
        assertEquals(40, LocalRuleEngine.assetBaseScore(5));
        // 越界值按 1–5 截断
        assertEquals(0, LocalRuleEngine.assetBaseScore(-3));
        assertEquals(40, LocalRuleEngine.assetBaseScore(99));
    }

    @Test
    @DisplayName("最高档关键词 +60：重要度 5 的「全校断网」得 100 分")
    void topTierKeyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("全校断网，所有业务系统无法访问", "", 5);
        assertEquals(100, outcome.impactScore());
        assertEquals("全校断网", outcome.matchedKeyword());
        assertTrue(outcome.mitigationSteps().contains("应急响应"));
    }

    @Test
    @DisplayName("中档关键词 +35：重要度 5 的「登录失败」得 75 分")
    void middleTierKeyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("统一认证登录失败", "", 5);
        assertEquals(75, outcome.impactScore());
        assertEquals("登录失败", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("低档关键词 +15：重要度 5 的「响应慢」得 55 分")
    void lowTierKeyword() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("选课页面响应慢", "", 5);
        assertEquals(55, outcome.impactScore());
        assertEquals("响应慢", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("仅取最高命中档，不叠加")
    void onlyHighestTierCounts() {
        // 同时含"宕机"(+60)与"登录失败"(+35)，只能取 +60
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("认证服务宕机导致登录失败", "", 3);
        assertEquals(80, outcome.impactScore()); // 20 + 60
        assertEquals("宕机", outcome.matchedKeyword());
    }

    @Test
    @DisplayName("总分截断到 0–100")
    void scoreIsClamped() {
        // 40 + 60 = 100，不会溢出
        assertEquals(100, LocalRuleEngine.evaluate("数据损坏", "", 5).impactScore());
        // 0 + 15 = 15
        assertEquals(15, LocalRuleEngine.evaluate("偶发超时", "", 1).impactScore());
    }

    @Test
    @DisplayName("无信号词时只取资产基础分，并标注线索不足")
    void noKeywordFallsBackToAssetScore() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("打印机卡纸", "", 4);
        assertEquals(30, outcome.impactScore());
        assertNull(outcome.matchedKeyword());
        assertEquals(LocalRuleEngine.PENDING, outcome.rootCauseGuess());
        assertEquals(LocalRuleEngine.PENDING, outcome.affectedScope());
    }

    @Test
    @DisplayName("标题与描述都会参与匹配")
    void descriptionIsAlsoScanned() {
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("系统异常", "网关返回，核心接口超时严重", 3);
        assertEquals("核心接口超时", outcome.matchedKeyword());
        assertEquals(55, outcome.impactScore()); // 20 + 35
    }

    @Test
    @DisplayName("自定义配置生效：按配置资产基础分与信号词加分（最高命中档）计算")
    void customConfigEvaluation() {
        LocalRuleEngine.Config custom = LocalRuleEngine.validateAndNormalize(new LocalRuleEngine.Config(
                List.of(
                        new LocalRuleEngine.AssetScore(5, 50),
                        new LocalRuleEngine.AssetScore(4, 35),
                        new LocalRuleEngine.AssetScore(3, 25),
                        new LocalRuleEngine.AssetScore(2, 15),
                        new LocalRuleEngine.AssetScore(1, 5)
                ),
                List.of(
                        new LocalRuleEngine.SignalTier(20, List.of("偶发抖动"), "局部抖动", "网络抖动", "观察监控"),
                        new LocalRuleEngine.SignalTier(45, List.of("Redis崩溃", "主库只读"), "核心缓存不可用", "中间件故障", "切换主备")
                )
        ));
        // 规范化后资产按 1→5 升序，信号词按 bonus 降序
        assertEquals(1, custom.assetScores().get(0).criticality());
        assertEquals(45, custom.signalTiers().get(0).bonus());

        // 同时命中 45 与 20，仅取最高档 45，忽略大小写匹配 redis崩溃
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate("redis崩溃 伴随 偶发抖动", "", 4, custom);
        assertEquals(80, outcome.impactScore()); // 35 + 45
        assertEquals("Redis崩溃", outcome.matchedKeyword());
        assertEquals("核心缓存不可用", outcome.affectedScope());
    }

    @Test
    @DisplayName("配置校验：拒绝缺失/重复资产重要度与跨档重复信号词")
    void configValidationRejectsInvalidInputs() {
        List<LocalRuleEngine.AssetScore> validAssets = LocalRuleEngine.defaultConfig().assetScores();
        // 缺少重要度 5
        assertThrows(BusinessException.class, () -> LocalRuleEngine.validateAndNormalize(
                new LocalRuleEngine.Config(validAssets.subList(0, 4), List.of())));
        // 跨档重复关键词（忽略大小写）
        LocalRuleEngine.Config dupKeywords = new LocalRuleEngine.Config(validAssets, List.of(
                new LocalRuleEngine.SignalTier(50, List.of("CPU飙升"), "范围A", "根因A", "措施A"),
                new LocalRuleEngine.SignalTier(20, List.of("cpu飙升"), "范围B", "根因B", "措施B")
        ));
        assertThrows(BusinessException.class, () -> LocalRuleEngine.validateAndNormalize(dupKeywords));
    }
}
