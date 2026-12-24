package com.bms.platform.shared.web;

import java.util.List;

/**
 * 游标分页结果（api-design.md 1.1）：{@code {"items": [], "nextCursor": "..."}}，
 * 用于告警历史、审计日志等大表。
 *
 * @param items      当前页数据
 * @param nextCursor 下一页游标；null 表示已到末尾
 */
public record CursorSlice<T>(List<T> items, String nextCursor) {

    public CursorSlice {
        items = List.copyOf(items);
    }

    public boolean hasMore() {
        return nextCursor != null;
    }
}
