package com.g01.incident.service.rule;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 敏感内容检测（对应 ASM-04 与 NFR-01 的外发约束）。
 *
 * <p>需求规定：调用外部模型时不得外发账号、手机号、密钥凭据等内部信息；
 * 若文本中含有<b>无法可靠脱敏</b>的敏感内容，必须直接降级为本地规则评估。
 *
 * <p>当前系统尚未接入外部模型，本检测器仍保留并被评估流程调用：
 * <ul>
 *   <li>它决定了"是否有资格外发"这一判断，未来接入模型时直接复用；</li>
 *   <li>检测结果会写进评估记录的线索字段，便于事后审计"为何降级"。</li>
 * </ul>
 */
public final class SensitiveTextDetector {

    /** 手机号：11 位，避免误伤工单号、时间戳等长数字串。 */
    private static final Pattern MOBILE = Pattern.compile("(?<![0-9])1[3-9][0-9]{9}(?![0-9])");

    /** 18 位身份证号（末位可为 X）。 */
    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9])[0-9]{17}[0-9Xx](?![0-9])");

    /** 形如 "password: xxx" / "密钥=xxx" 的口令类赋值。 */
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|api[-_]?key|密钥|口令|密码)\\s*[:=：]\\s*\\S+");

    /** 形如 "账号: xxx" 的账号赋值。 */
    private static final Pattern ACCOUNT_ASSIGNMENT = Pattern.compile(
            "(?i)(账号|用户名|account|username)\\s*[:=：]\\s*\\S+");

    /** 明文 Bearer 令牌。 */
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._-]{10,}");

    private static final List<Pattern> PATTERNS =
            List.of(MOBILE, ID_CARD, SECRET_ASSIGNMENT, ACCOUNT_ASSIGNMENT, BEARER);

    private SensitiveTextDetector() {
    }

    /**
     * 是否含有需要阻止外发的敏感内容。
     *
     * @param title       标题
     * @param description 描述
     */
    public static boolean containsSensitive(String title, String description) {
        String text = (title == null ? "" : title) + "\n" + (description == null ? "" : description);
        for (Pattern pattern : PATTERNS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }
}
