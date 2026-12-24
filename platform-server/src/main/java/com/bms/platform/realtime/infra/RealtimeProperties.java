package com.bms.platform.realtime.infra;

import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 实时与历史查询配置（M05）。
 *
 * <p>只读访问 TDengine 与 Redis；敏感信息通过环境变量注入（dev-conventions 第 7 节）。
 */
@ConfigurationProperties(prefix = "bms.realtime")
public class RealtimeProperties {

    /** 时序库（TDengine taosAdapter REST 协议，只读）。 */
    private final Timeseries timeseries = new Timeseries();

    /** 实时推送（WebSocket + Redis Stream，api-design.md 5 与修订 C1）。 */
    private final Push push = new Push();

    /** MGET 批量大小（domain-model 第 11 节：每批不超过 2000 个键）。 */
    private int snapshotBatchSize = 2000;

    /** CSV 导出目录（一期本地磁盘，T71 前替换为 MinIO）。 */
    private String exportDir = "./data/exports";

    public Timeseries getTimeseries() {
        return timeseries;
    }

    public Push getPush() {
        return push;
    }

    public int getSnapshotBatchSize() {
        return snapshotBatchSize;
    }

    public void setSnapshotBatchSize(int snapshotBatchSize) {
        this.snapshotBatchSize = snapshotBatchSize;
    }

    public String getExportDir() {
        return exportDir;
    }

    public void setExportDir(String exportDir) {
        this.exportDir = exportDir;
    }

    /** 实时推送（WebSocket + Redis Stream，api-design.md 5 与修订 C1）。 */
    public static class Push {

        /**
         * 节点标识：消费者组名为 {@code push-{nodeId}}。默认随机，保证多实例各自独立消费；
         * 部署时可显式配置（如 {@code push-node-1}），便于运维识别。
         */
        private String nodeId = "node-" + UUID.randomUUID().toString().substring(0, 8);

        /** 是否消费变化事件；关闭后只推送订阅时的快照（单机调试使用）。 */
        private boolean consumerEnabled = true;

        /** 无订阅且空闲超过该时长的消费者组会被删除（修订 C1：默认 10 分钟）。 */
        private Duration groupIdleTimeout = Duration.ofMinutes(10);

        /** 本节点的消费者组名。 */
        public String groupName() {
            return "push-" + nodeId;
        }

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId == null || nodeId.isBlank()
                    ? "node-" + UUID.randomUUID().toString().substring(0, 8)
                    : nodeId;
        }

        public boolean isConsumerEnabled() {
            return consumerEnabled;
        }

        public void setConsumerEnabled(boolean consumerEnabled) {
            this.consumerEnabled = consumerEnabled;
        }

        public Duration getGroupIdleTimeout() {
            return groupIdleTimeout;
        }

        public void setGroupIdleTimeout(Duration groupIdleTimeout) {
            this.groupIdleTimeout = groupIdleTimeout;
        }
    }

    /** 时序库连接。 */
    public static class Timeseries {

        private String jdbcUrl = "jdbc:TAOS-RS://localhost:6041/bms_raw";
        private String username = "root";
        private String password = "taosdata";

        public String getJdbcUrl() {
            return jdbcUrl;
        }

        public void setJdbcUrl(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }
}
