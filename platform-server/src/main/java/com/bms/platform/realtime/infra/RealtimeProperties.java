package com.bms.platform.realtime.infra;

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

    /** MGET 批量大小（domain-model 第 11 节：每批不超过 2000 个键）。 */
    private int snapshotBatchSize = 2000;

    /** CSV 导出目录（一期本地磁盘，T71 前替换为 MinIO）。 */
    private String exportDir = "./data/exports";

    public Timeseries getTimeseries() {
        return timeseries;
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
