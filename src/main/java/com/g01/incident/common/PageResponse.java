package com.g01.incident.common;

import java.util.List;

/**
 * 统一分页响应载荷：{items, page, size, total}。
 *
 * <p>page 从 1 开始，size 取值 1–100。无匹配记录时 items 为空数组，total 仍为过滤后的真实总条数。
 */
public record PageResponse<T>(List<T> items, long page, long size, long total) {

    public static <T> PageResponse<T> of(List<T> items, long page, long size, long total) {
        return new PageResponse<>(items == null ? List.of() : items, page, size, total);
    }

    public static <T> PageResponse<T> empty(long page, long size) {
        return new PageResponse<>(List.of(), page, size, 0L);
    }
}
