package com.bms.platform.iam.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * T10 验收：IAM 迁移脚本在真实 PostgreSQL 上可执行，且审计日志在数据库层面禁止修改/删除。
 *
 * <p>无 Docker 时自动跳过（本地），CI 中执行。
 */
@Testcontainers(disabledWithoutDocker = true)
class IamMigrationIT {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    @Test
    void migrate_shouldCreateSchemaAndForbidAuditMutation() throws Exception {
        MigrateResult result = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
        // 迁移脚本会随迭代增加，按 classpath 中实际脚本数量断言，避免每次新增迁移都要改测试
        int expectedMigrations = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/*.sql").length;
        assertThat(result.migrationsExecuted).isEqualTo(expectedMigrations);

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO iam_audit_log (id, project_id, actor_id, action, at) "
                            + "VALUES (1, 1, 1, 'iam:user:create', now())")) {
                assertThat(insert.executeUpdate()).isEqualTo(1);
            }

            assertThatThrownBy(() -> execute(connection, "UPDATE iam_audit_log SET action = 'tampered' WHERE id = 1"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("只允许新增");
            assertThatThrownBy(() -> execute(connection, "DELETE FROM iam_audit_log WHERE id = 1"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("只允许新增");
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }
}
