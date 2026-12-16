package com.g01.incident.service.rule;

import java.util.List;
import java.util.Locale;

/**
 * 本地规则评估引擎（成员 B 实现，对应 ASM-04 的 {@code RULE_FALLBACK} 分支）。
 *
 * <p>设计约束：
 * <ul>
 *   <li><b>纯函数</b>：不碰数据库、不读时钟、不发网络请求，因此可以被穷举单测；</li>
 *   <li><b>阈值不硬编码</b>：本类只输出 0–100 的影响分，等级由调用方用
 *       {@code biz_severity_rule} 的区间映射得出，管理员改阈值后历史快照不受影响；</li>
 *   <li><b>可解释</b>：返回命中的关键词，便于评估师理解建议来源，也便于测试断言。</li>
 * </ul>
 *
 * <p>评分口径：先按关键词归入四档基线分，再按资产重要度线性微调
 * {@code (criticality - 3) × 4}，最后截断到 0–100。以重要度 3 为中性基准，
 * 保证四档基线分 92 / 78 / 52 / 28 分别落在 P0 / P1 / P2 / P3 区间内。
 */
public final class LocalRuleEngine {

    /** 线索不足时统一使用的文案，与 API 契约 §5 的约定一致。 */
    public static final String PENDING = "待确认";

    private static final int NEUTRAL_CRITICALITY = 3;
    private static final int CRITICALITY_WEIGHT = 4;
    private static final int FALLBACK_BASE_SCORE = 35;

    private LocalRuleEngine() {
    }

    /** 一次规则评估的产出（等级由调用方映射，不在本类中决定）。 */
    public record Outcome(int impactScore,
                          String matchedKeyword,
                          String affectedScope,
                          String rootCauseGuess,
                          String mitigationSteps) {
    }

    private record Rule(String baselineKeyword, List<String> keywords,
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
            return baselineKeyword;
        }
    }

    /**
     * 规则表按严重程度从高到低排列，命中即停：P0 优先于 P1，依此类推。
     * 关键词刻意选用运维场景里区分度高的说法，避免"失败"这类泛词吞掉更严重的信号。
     */
    private static final List<Rule> RULES = List.of(
            new Rule("全部系统不可用", List.of("全部系统", "全面瘫痪", "核心业务中断", "数据库损坏", "数据丢失",
                    "勒索", "机房断电", "生产库", "全校无法", "整栋"),
                    "全校或全局核心业务大面积不可用",
                    "疑似核心组件或基础设施故障（数据库 / 机房 / 核心链路）",
                    "立即启动应急响应：通知值班负责人与业务方，切换备用链路，保留现场日志与监控快照"),
            new Rule("无法登录", List.of("无法登录", "登录失败", "不可用", "宕机", "中断", "502", "503",
                    "大面积", "全部失败", "无法访问", "服务异常"),
                    "核心功能大面积不可用，存在大量用户受影响",
                    "疑似接入层或应用服务异常（进程退出、连接池耗尽、网关错误）",
                    "检查服务进程与依赖组件状态，必要时重启节点，观察连接数与错误率变化"),
            new Rule("响应超时", List.of("超时", "报错", "异常", "白屏", "卡顿", "加载缓慢", "无法打开", "失败", "缓慢"),
                    "局部功能异常，存在可用绕过方案",
                    "疑似局部服务或数据异常（慢查询、单节点故障、配置错误）",
                    "查看应用与数据库日志定位异常接口，扩容或回滚最近一次变更"),
            new Rule("偶发", List.of("偶发", "个别", "部分用户", "部分", "延迟", "提示", "轻微", "稍慢"),
                    "轻微异常或性能轻微下降，影响面有限",
                    PENDING,
                    "持续观察并记录复现条件，纳入排期处理")
    );

    /** 四档基线分，与 {@link #RULES} 一一对应。 */
    private static final int[] BASE_SCORES = {92, 78, 52, 28};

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
        int adjusted = clampCriticality(criticality);

        for (int i = 0; i < RULES.size(); i++) {
            Rule rule = RULES.get(i);
            if (rule.matches(text)) {
                return new Outcome(scoreOf(BASE_SCORES[i], adjusted), rule.firstMatch(text),
                        rule.affectedScope(), rule.rootCauseGuess(), rule.mitigationSteps());
            }
        }
        // 四档关键词都没命中：给一个偏低的中性分，并如实标注线索不足
        return new Outcome(scoreOf(FALLBACK_BASE_SCORE, adjusted), null, PENDING, PENDING, PENDING);
    }

    private static int scoreOf(int base, int criticality) {
        int adjusted = base + (criticality - NEUTRAL_CRITICALITY) * CRITICALITY_WEIGHT;
        return Math.max(0, Math.min(100, adjusted));
    }

    private static int clampCriticality(int criticality) {
        return Math.max(1, Math.min(5, criticality));
    }
}
