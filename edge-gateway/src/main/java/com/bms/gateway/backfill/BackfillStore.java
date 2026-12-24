package com.bms.gateway.backfill;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * 断线缓存（mqtt-protocol 4.2）：SQLite WAL，最多保留 72 小时，按时间先后淘汰。
 *
 * <p>缓存的是**已打包的消息**（JSON），恢复连接后重新发布并带上 {@code bf=true} 与
 * {@code BACKFILL} 质量码；只有收到 PUBACK 后才会删除（至少一次投递）。
 */
public final class BackfillStore implements AutoCloseable {

    private final Connection connection;

    public BackfillStore(Path directory) {
        try {
            Files.createDirectories(directory);
            String url = "jdbc:sqlite:" + directory.resolve("gateway-cache.db").toAbsolutePath();
            connection = DriverManager.getConnection(url);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA synchronous=NORMAL");
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS data_batch (
                            id         INTEGER PRIMARY KEY AUTOINCREMENT,
                            payload    TEXT    NOT NULL,
                            points     INTEGER NOT NULL,
                            created_at INTEGER NOT NULL
                        )
                        """);
                statement.execute("CREATE INDEX IF NOT EXISTS ix_data_batch_created ON data_batch (created_at)");
            }
        } catch (SQLException | java.io.IOException ex) {
            throw new IllegalStateException("初始化断线缓存失败", ex);
        }
    }

    public synchronized long append(String payload, int points, long createdAt) {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO data_batch (payload, points, created_at) VALUES (?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, payload);
            statement.setInt(2, points);
            statement.setLong(3, createdAt);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("写入断线缓存失败", ex);
        }
    }

    public synchronized List<StoredBatch> pending(int limit) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, payload, points, created_at FROM data_batch ORDER BY id ASC LIMIT ?")) {
            statement.setInt(1, limit);
            List<StoredBatch> batches = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    batches.add(new StoredBatch(rows.getLong(1), rows.getString(2), rows.getInt(3),
                            rows.getLong(4)));
                }
            }
            return batches;
        } catch (SQLException ex) {
            throw new IllegalStateException("读取断线缓存失败", ex);
        }
    }

    public synchronized void delete(long id) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM data_batch WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("删除断线缓存失败", ex);
        }
    }

    public synchronized long countPoints() {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT COALESCE(SUM(points), 0) FROM data_batch")) {
            return rows.next() ? rows.getLong(1) : 0L;
        } catch (SQLException ex) {
            throw new IllegalStateException("统计断线缓存失败", ex);
        }
    }

    /** 淘汰超过保留时长的批次（默认 72 小时）。 */
    public synchronized int purgeOlderThan(long cutoffMillis) {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM data_batch WHERE created_at < ?")) {
            statement.setLong(1, cutoffMillis);
            return statement.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("清理断线缓存失败", ex);
        }
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ex) {
            throw new IllegalStateException("关闭断线缓存失败", ex);
        }
    }

    public record StoredBatch(long id, String payload, int points, long createdAt) {
    }
}
