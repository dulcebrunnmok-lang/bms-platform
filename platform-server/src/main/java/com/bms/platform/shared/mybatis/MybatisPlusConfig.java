package com.bms.platform.shared.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.bms.platform.shared.tenant.BmsTenantLineHandler;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 插件装配：多租户过滤 + 分页（dev-conventions.md 3.2、api-design.md 1.1）。
 *
 * <p>忽略多租户的表通过 {@code bms.tenant.ignored-tables} 配置，默认只忽略 Flyway 历史表。
 */
@Configuration(proxyBeanMethods = false)
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(
            @Value("${bms.tenant.ignored-tables:flyway_schema_history}") List<String> ignoredTables) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 多租户插件必须排在分页插件之前（MyBatis-Plus 官方要求）
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new BmsTenantLineHandler(
                ignoredTables.stream().map(String::trim).filter(table -> !table.isEmpty())
                        .collect(java.util.stream.Collectors.toSet()))));

        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.POSTGRE_SQL);
        // api-design.md 1.1：size 默认 20、最大 200
        pagination.setMaxLimit(200L);
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}
