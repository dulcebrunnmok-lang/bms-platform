package com.bms.platform.realtime.infra;

import com.bms.platform.realtime.app.CsvExportStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * CSV 导出文件的本地磁盘实现。
 *
 * <p>文件名 {@code ts-export-{uuid}.csv}，按项目分目录；一期部署需要共享卷，
 * 多实例场景由 T71 改为 MinIO。
 */
public class LocalCsvExportStorage implements CsvExportStorage {

    private final Path root;

    public LocalCsvExportStorage(String exportDir) {
        this.root = Path.of(exportDir);
    }

    @Override
    public ExportedFile write(long projectId, String content) {
        String fileName = "ts-export-" + UUID.randomUUID() + ".csv";
        Path directory = root.resolve(Long.toString(projectId));
        try {
            Files.createDirectories(directory);
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            Files.write(directory.resolve(fileName), bytes);
            return new ExportedFile(fileName, bytes.length);
        } catch (IOException ex) {
            throw new UncheckedIOException("写入导出文件失败：" + directory.resolve(fileName), ex);
        }
    }
}
