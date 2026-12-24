package com.bms.platform.shared.web;

import com.bms.platform.shared.error.BizException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 分页查询参数（api-design.md 1.1）：{@code page} 从 1 开始、{@code size} 默认 20 最大 200、
 * {@code sort=field,asc|desc}。
 *
 * @param page       页码，从 1 开始
 * @param size       每页条数，1~200
 * @param sortField  排序字段（仅允许标识符字符，避免拼接注入）；未指定时为 null
 * @param descending 是否倒序
 */
public record PageParams(int page, int size, String sortField, boolean descending) {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 200;

    private static final Pattern SORT_PATTERN =
            Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)(?:\\s*,\\s*(asc|desc))?", Pattern.CASE_INSENSITIVE);

    /** 归一化外部传入的分页参数；非法排序参数抛 400。 */
    public static PageParams of(Integer page, Integer size, String sort) {
        int normalizedPage = page == null || page < 1 ? DEFAULT_PAGE : page;
        int normalizedSize = size == null ? DEFAULT_SIZE : Math.min(Math.max(size, 1), MAX_SIZE);
        if (sort == null || sort.isBlank()) {
            return new PageParams(normalizedPage, normalizedSize, null, false);
        }
        Matcher matcher = SORT_PATTERN.matcher(sort.trim());
        if (!matcher.matches()) {
            throw BizException.invalidArgument("sort 参数格式应为 field,asc|desc");
        }
        boolean descending = "desc".equalsIgnoreCase(matcher.group(2));
        return new PageParams(normalizedPage, normalizedSize, matcher.group(1), descending);
    }

    /** 数据库偏移量。 */
    public long offset() {
        return (long) (page - 1) * size;
    }

    /** 排序方向字符串。 */
    public String direction() {
        return descending ? "desc" : "asc";
    }

    @Override
    public String toString() {
        return "PageParams[page=" + page + ", size=" + size + ", sortField="
                + (sortField == null ? "null" : sortField.toLowerCase(Locale.ROOT))
                + ", direction=" + direction() + "]";
    }
}
