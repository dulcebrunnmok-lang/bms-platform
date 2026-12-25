package com.bms.platform.graphic.app.view;

import java.nio.file.Path;

/**
 * 上传文件视图。
 *
 * @param storagePath 磁盘位置，只在应用层内部使用
 */
public record FileView(long id, long projectId, String fileName, String contentType,
        long sizeBytes, String url, Path storagePath) {
}
