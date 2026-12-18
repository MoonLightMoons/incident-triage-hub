package com.g01.incident.service.rule;

import java.util.List;
import java.util.regex.Pattern;

/** 无法可靠清理的工单文本和分级提示只允许本地评估。 */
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

    private static final Pattern PRIVATE_TEXT = Pattern.compile(
            "(?i)authorization|cookie\\s*:|[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}|sk-[a-z0-9_-]{10,}"
            + "|(?:账号|帐号|用户名|口令|密码|密钥|token|password|api[-_]?key)[\\s是为:：=\\\"]+\\S+");

    private static final List<Pattern> PATTERNS =
            List.of(MOBILE, ID_CARD, SECRET_ASSIGNMENT, ACCOUNT_ASSIGNMENT, BEARER, PRIVATE_TEXT);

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
