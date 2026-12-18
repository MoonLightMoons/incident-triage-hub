package com.g01.incident.service.rule;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.exception.BusinessException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 本地规则评估引擎（对应 ASM-04 的 {@code RULE_FALLBACK} 分支）。
 *
 * <p>默认评分口径遵循 [后端设计](../../../../../docs/backend.md)：
 * <pre>
 *   资产重要度 1–5                        → 0、10、20、30、40
 *   偶发超时、响应慢                      → +15
 *   核心接口超时、部分不可用、登录失败      → +35
 *   全面不可用、全校断网、数据损坏、宕机    → +60
 *   无信号词                              → +0
 * </pre>
 * 管理员可在运行期通过配置表调整资产重要度基础分与故障文本信号词档位。
 * <b>仅取最高命中档加分</b>，总分限制 0–100，等级由 {@code biz_severity_rule} 映射
 * （本类不硬编码阈值）。线索不足时相应文本标记为"待确认"。
 *
 * <p>设计约束：纯函数，不碰数据库、不读时钟、不发网络请求，因此可被穷举单测。
 */
public final class LocalRuleEngine {

    /** 线索不足时统一使用的文案，与 API 契约 §5 的约定一致。 */
    public static final String PENDING = "待确认";

    /** 资产重要度 1–5 对应的默认基础分，下标 0 不使用。 */
    private static final int[] DEFAULT_ASSET_BASE_SCORE = {0, 0, 10, 20, 30, 40};

    private static final Config DEFAULT_CONFIG = new Config(
            List.of(
                    new AssetScore(1, 0),
                    new AssetScore(2, 10),
                    new AssetScore(3, 20),
                    new AssetScore(4, 30),
                    new AssetScore(5, 40)
            ),
            List.of(
                    new SignalTier(60, List.of("全面不可用", "全校断网", "数据损坏", "宕机"),
                            "全局或核心业务大面积不可用",
                            "疑似核心组件或基础设施故障（数据库 / 网络 / 机房）",
                            "立即启动应急响应：通知值班负责人与业务方，切换备用链路，保留现场日志与监控快照"),
                    new SignalTier(35, List.of("核心接口超时", "部分不可用", "登录失败"),
                            "核心功能大面积不可用，存在大量用户受影响",
                            "疑似接入层或应用服务异常（进程退出、连接池耗尽、网关错误）",
                            "检查服务进程与依赖组件状态，必要时重启节点，观察连接数与错误率变化"),
                    new SignalTier(15, List.of("偶发超时", "响应慢"),
                            "局部功能异常或性能下降，存在可用绕过方案",
                            "疑似局部服务或数据异常（慢查询、单节点故障、配置错误）",
                            "查看应用与数据库日志定位异常接口，扩容或回滚最近一次变更")
            )
    );

    private LocalRuleEngine() {
    }

    /** 单个资产重要度对应的基础分。 */
    public record AssetScore(int criticality, int score) {
    }

    /** 故障文本信号词加分档位。 */
    public record SignalTier(int bonus,
                             List<String> keywords,
                             String affectedScope,
                             String rootCauseGuess,
                             String mitigationSteps) {
    }

    /** 完整本地规则评分配置（资产重要度 1–5 基础分 + 信号词档位）。 */
    public record Config(List<AssetScore> assetScores, List<SignalTier> signalTiers) {
    }

    /** 一次规则评估的产出（等级由调用方映射，不在本类中决定）。 */
    public record Outcome(int impactScore,
                          String matchedKeyword,
                          String affectedScope,
                          String rootCauseGuess,
                          String mitigationSteps) {
    }

    /** 返回默认本地规则评分配置。 */
    public static Config defaultConfig() {
        return DEFAULT_CONFIG;
    }

    /**
     * 校验并规范化本地规则配置：
     * <ul>
     *   <li>资产重要度 1–5 必须完整出现各一次，分值 0–100，按 1→5 排序；</li>
     *   <li>信号词档位最多 20 档，每档加分 1–100，关键词 1–50 个（1–64 字符）且跨档全局唯一（忽略大小写）；</li>
     *   <li>三项预设文案必填且满足长度限制，最终按加分从高到低稳定排序。</li>
     * </ul>
     */
    public static Config validateAndNormalize(Config raw) {
        if (raw == null || raw.assetScores() == null || raw.signalTiers() == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "本地规则配置不能为空");
        }
        if (raw.assetScores().size() != 5) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "资产重要度基础分必须包含 1 至 5 全部五档");
        }

        Integer[] scoresByCrit = new Integer[6];
        for (AssetScore item : raw.assetScores()) {
            if (item == null || item.criticality() < 1 || item.criticality() > 5) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "资产重要度必须为 1 至 5");
            }
            if (item.score() < 0 || item.score() > 100) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "资产重要度基础分必须在 0 至 100 之间");
            }
            if (scoresByCrit[item.criticality()] != null) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "资产重要度存在重复项：" + item.criticality());
            }
            scoresByCrit[item.criticality()] = item.score();
        }

        List<AssetScore> normalizedAssets = new ArrayList<>(5);
        for (int c = 1; c <= 5; c++) {
            if (scoresByCrit[c] == null) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "缺少资产重要度 " + c + " 的基础分配置");
            }
            normalizedAssets.add(new AssetScore(c, scoresByCrit[c]));
        }

        if (raw.signalTiers().size() > 20) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "信号词档位不能超过 20 个");
        }

        Set<String> seenKeywords = new HashSet<>();
        List<SignalTier> normalizedTiers = new ArrayList<>(raw.signalTiers().size());
        for (SignalTier tier : raw.signalTiers()) {
            if (tier == null) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "信号词档位不能为空");
            }
            if (tier.bonus() < 1 || tier.bonus() > 100) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "信号词档位加分必须在 1 至 100 之间");
            }
            if (tier.keywords() == null || tier.keywords().isEmpty() || tier.keywords().size() > 50) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "每个信号词档位需包含 1 至 50 个关键词");
            }
            List<String> keywords = new ArrayList<>(tier.keywords().size());
            for (String kw : tier.keywords()) {
                String cleaned = kw == null ? "" : kw.strip();
                if (cleaned.isEmpty() || cleaned.length() > 64) {
                    throw BusinessException.of(ErrorCode.PARAM_INVALID, "信号词不能为空且不能超过 64 个字符");
                }
                String key = cleaned.toLowerCase(Locale.ROOT);
                if (!seenKeywords.add(key)) {
                    throw BusinessException.of(ErrorCode.PARAM_INVALID, "存在重复信号词：" + cleaned);
                }
                keywords.add(cleaned);
            }
            String scope = requireText(tier.affectedScope(), 1000, "影响范围");
            String cause = requireText(tier.rootCauseGuess(), 1000, "根因推测");
            String steps = requireText(tier.mitigationSteps(), 2000, "处置建议");
            normalizedTiers.add(new SignalTier(tier.bonus(), List.copyOf(keywords), scope, cause, steps));
        }

        normalizedTiers.sort(Comparator.comparingInt(SignalTier::bonus).reversed());
        return new Config(List.copyOf(normalizedAssets), List.copyOf(normalizedTiers));
    }

    /**
     * 使用默认配置执行一次规则评估。
     *
     * @param title       故障标题（非空，调用方已 strip）
     * @param description 故障描述（可为空）
     * @param criticality 资产重要度 1–5；越界值按 1–5 截断
     */
    public static Outcome evaluate(String title, String description, int criticality) {
        return evaluate(title, description, criticality, DEFAULT_CONFIG);
    }

    /**
     * 使用指定配置执行一次规则评估（按加分从高到低匹配，仅取最高命中档）。
     */
    public static Outcome evaluate(String title, String description, int criticality, Config config) {
        Config effective = config == null ? DEFAULT_CONFIG : config;
        String text = ((title == null ? "" : title) + " " + (description == null ? "" : description))
                .toLowerCase(Locale.ROOT);
        int base = assetBaseScore(criticality, effective);

        List<SignalTier> orderedTiers = effective.signalTiers() == null ? List.of() : effective.signalTiers().stream()
                .sorted(Comparator.comparingInt(SignalTier::bonus).reversed())
                .toList();

        for (SignalTier tier : orderedTiers) {
            if (tier.keywords() == null) continue;
            for (String keyword : tier.keywords()) {
                if (keyword == null || keyword.isBlank()) continue;
                if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                    return new Outcome(clampScore(base + tier.bonus()), keyword,
                            tier.affectedScope(), tier.rootCauseGuess(), tier.mitigationSteps());
                }
            }
        }
        // 无信号词：只取资产基础分，线索不足如实标注
        return new Outcome(clampScore(base), null, PENDING, PENDING, PENDING);
    }

    /** 默认资产基础分，供测试与调用方核对口径。 */
    public static int assetBaseScore(int criticality) {
        return DEFAULT_ASSET_BASE_SCORE[clampCriticality(criticality)];
    }

    /** 指定配置下的资产基础分。 */
    public static int assetBaseScore(int criticality, Config config) {
        int c = clampCriticality(criticality);
        if (config != null && config.assetScores() != null) {
            for (AssetScore item : config.assetScores()) {
                if (item != null && item.criticality() == c) {
                    return clampScore(item.score());
                }
            }
        }
        return DEFAULT_ASSET_BASE_SCORE[c];
    }

    private static String requireText(String value, int maxLen, String label) {
        String cleaned = value == null ? "" : value.strip();
        if (cleaned.isEmpty() || cleaned.length() > maxLen) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, label + "不能为空且不能超过 " + maxLen + " 个字符");
        }
        return cleaned;
    }

    private static int clampScore(int score) {
        return Math.max(0, Math.min(100, score));
    }

    private static int clampCriticality(int criticality) {
        return Math.max(1, Math.min(5, criticality));
    }
}
