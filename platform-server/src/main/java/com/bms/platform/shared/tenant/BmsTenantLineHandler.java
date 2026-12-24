package com.bms.platform.shared.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;

/**
 * MyBatis-Plus 多租户处理器：给所有业务表自动附加 {@code project_id = 当前项目}（dev-conventions.md 3.2）。
 *
 * <p>豁免场景只有两种：显式使用 {@link TenantIgnore}，或表在忽略清单中（如 Flyway 历史表）。
 */
public final class BmsTenantLineHandler implements TenantLineHandler {

    /** 所有业务表统一使用的租户列（domain-model.md 1.1）。 */
    public static final String TENANT_COLUMN = "project_id";

    private final Set<String> ignoredTables;

    public BmsTenantLineHandler(Set<String> ignoredTables) {
        this.ignoredTables = ignoredTables.stream()
                .map(table -> table.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Expression getTenantId() {
        return new LongValue(TenantContext.requireProjectId());
    }

    @Override
    public String getTenantIdColumn() {
        return TENANT_COLUMN;
    }

    @Override
    public boolean ignoreTable(String tableName) {
        return TenantIgnore.isActive() || ignoredTables.contains(tableName.toLowerCase(Locale.ROOT));
    }
}
