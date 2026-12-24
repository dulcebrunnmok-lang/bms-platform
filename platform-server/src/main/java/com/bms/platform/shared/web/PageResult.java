package com.bms.platform.shared.web;

import java.util.List;

/**
 * 页码分页结果（api-design.md 1.1）：{@code {"items": [], "total": 1234, "page": 1, "size": 20}}。
 *
 * @param items 当前页数据
 * @param total 总条数
 * @param page  当前页码（从 1 开始）
 * @param size  每页条数
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {

    public PageResult {
        items = List.copyOf(items);
    }

    public static <T> PageResult<T> of(List<T> items, long total, PageParams params) {
        return new PageResult<>(items, total, params.page(), params.size());
    }

    public static <T> PageResult<T> empty(PageParams params) {
        return new PageResult<>(List.of(), 0, params.page(), params.size());
    }
}
