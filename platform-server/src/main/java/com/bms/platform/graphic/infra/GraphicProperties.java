package com.bms.platform.graphic.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * 组态模块配置（M10）。
 */
@ConfigurationProperties(prefix = "bms.graphic")
public class GraphicProperties {

    /** 上传文件目录（一期本地磁盘，T71 前替换为 MinIO）。 */
    private String fileDir = "./data/files";

    /** 单个上传文件的大小上限；与 spring.servlet.multipart 的 50 MB 上限配合使用。 */
    private DataSize maxFileSize = DataSize.ofMegabytes(20);

    public String getFileDir() {
        return fileDir;
    }

    public void setFileDir(String fileDir) {
        this.fileDir = fileDir;
    }

    public DataSize getMaxFileSize() {
        return maxFileSize;
    }

    public void setMaxFileSize(DataSize maxFileSize) {
        this.maxFileSize = maxFileSize;
    }
}
