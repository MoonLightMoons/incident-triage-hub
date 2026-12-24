package com.g01.incident.common.util;

import java.util.Locale;

/** 入参文本规范化工具：去首尾空白、登录名转小写。 */
public final class Texts {
    private Texts() {}

    public static String trim(String s) {
        return s == null ? null : s.strip();
    }

    public static String normalize(String s) {
        return s == null ? null : trim(s).toLowerCase(Locale.ROOT);
    }
}
