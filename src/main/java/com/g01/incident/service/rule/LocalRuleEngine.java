package com.g01.incident.service.rule;

import java.util.List;
import java.util.Locale;

/**
 * 本地规则评估引擎（成员 B 实现，对应 ASM-04 的 {@code RULE_FALLBACK} 分支）。
 *
 * <p>评分口径严格遵循 [后端设计](../../../../../docs/backend.md) 的"本地评分条件"表：
 * <pre>
 *   资产重要度 1–5                        → 0、10、20、30、40
 *   偶发超时、响应慢                      → +15
 *   核心接口超时、部分不可用、登录失败      → +35
 *   全面不可用、全校断网、数据损坏、宕机    → +60
 *   无信号词                              → +0
 * </pre>
 * <b>仅取最高命中档加分</b>，总分限制 0–100，等级由 {@code biz_severity_rule} 映射
 * （本类不硬编码阈值）。线索不足时相应文本标记为"待确认"。
 *
 * <p>设计约束：纯函数，不碰数据库、不读时钟、不发网络请求，因此可被穷举单测。
 */
public final class LocalRuleEngine {

    /** 线索不足时统一使用的文案，与 API 契约 §5 的约定一致。 */
    public static final String PENDING = "待确认";

    /** 资产重要度对应的基础分，下标 0 不使用。 */
    private static final int[] ASSET_BASE_SCORE = {0, 0, 10, 20, 30, 40};

    private LocalRuleEngine() {
    }

    /** 一次规则评估的产出（等级由调用方映射，不在本类中决定）。 */
    public record Outcome(int impactScore,
                          String matchedKeyword,
                          String affectedScope,
                          String rootCauseGuess,
                          String mitigationSteps) {
    }

    /**
     * 关键词档位：按加分从高到低排列，命中即停（"仅取最高命中档"）。
     * 关键词取自后端设计中"本地评分条件"一栏的原文。
     */
    private record Tier(int bonus, List<String> keywords,
                        String affectedScope, String rootCauseGuess, String mitigationSteps) {
        boolean matches(String text) {
            for (String keyword : keywords) {
                if (text.contains(keyword)) {
                    return true;
                }
            }
            return false;
        }

        String firstMatch(String text) {
            for (String keyword : keywords) {
                if (text.contains(keyword)) {
                    return keyword;
                }
            }
            return keywords.get(0);
        }
    }

    private static final List<Tier> TIERS = List.of(
            new Tier(60, List.of("全面不可用", "全校断网", "数据损坏", "宕机"),
                    "全局或核心业务大面积不可用",
                    "疑似核心组件或基础设施故障（数据库 / 网络 / 机房）",
                    "立即启动应急响应：通知值班负责人与业务方，切换备用链路，保留现场日志与监控快照"),
            new Tier(35, List.of("核心接口超时", "部分不可用", "登录失败"),
                    "核心功能大面积不可用，存在大量用户受影响",
                    "疑似接入层或应用服务异常（进程退出、连接池耗尽、网关错误）",
                    "检查服务进程与依赖组件状态，必要时重启节点，观察连接数与错误率变化"),
            new Tier(15, List.of("偶发超时", "响应慢"),
                    "局部功能异常或性能下降，存在可用绕过方案",
                    "疑似局部服务或数据异常（慢查询、单节点故障、配置错误）",
                    "查看应用与数据库日志定位异常接口，扩容或回滚最近一次变更")
    );

    /**
     * 执行一次规则评估。
     *
     * @param title       故障标题（非空，调用方已 strip）
     * @param description 故障描述（可为空）
     * @param criticality 资产重要度 1–5；越界值按 1–5 截断
     */
    public static Outcome evaluate(String title, String description, int criticality) {
        String text = ((title == null ? "" : title) + " " + (description == null ? "" : description))
                .toLowerCase(Locale.ROOT);
        int base = ASSET_BASE_SCORE[clampCriticality(criticality)];

        for (Tier tier : TIERS) {
            if (tier.matches(text)) {
                return new Outcome(clampScore(base + tier.bonus()), tier.firstMatch(text),
                        tier.affectedScope(), tier.rootCauseGuess(), tier.mitigationSteps());
            }
        }
        // 无信号词：只取资产基础分，线索不足如实标注
        return new Outcome(clampScore(base), null, PENDING, PENDING, PENDING);
    }

    /** 资产基础分，供测试与调用方核对口径。 */
    public static int assetBaseScore(int criticality) {
        return ASSET_BASE_SCORE[clampCriticality(criticality)];
    }

    private static int clampScore(int score) {
        return Math.max(0, Math.min(100, score));
    }

    private static int clampCriticality(int criticality) {
        return Math.max(1, Math.min(5, criticality));
    }
}
