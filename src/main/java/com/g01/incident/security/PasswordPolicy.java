package com.g01.incident.security;

import java.nio.charset.StandardCharsets;

/** 密码强度规则：8-64 个 Unicode 码点，且 UTF-8 编码不超过 BCrypt 的 72 字节上限。 */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    public static boolean validPassword(String s) {
        return s != null && s.codePointCount(0, s.length()) >= 8 && s.codePointCount(0, s.length()) <= 64
                && s.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
