package com.bms.platform.realtime.app;

/**
 * CSV 导出文件存储。
 *
 * <p>一期落在本地磁盘（{@code bms.realtime.export-dir}），部署时挂载共享卷；
 * T71 部署交付前替换为 MinIO 实现，接口保持不变。
 */
public interface CsvExportStorage {

    /** 写入一份导出文件并返回文件信息。 */
    ExportedFile write(long projectId, String content);

    /**
     * 导出文件信息。
     *
     * @param fileName 文件名（不含目录）
     * @param sizeBytes 文件字节数
     */
    record ExportedFile(String fileName, long sizeBytes) {
    }
}
