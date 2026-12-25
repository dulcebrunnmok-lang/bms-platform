package com.bms.platform.graphic.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 上传文件（平面图、图片）：元数据存关系库，文件本体落磁盘（T71 前替换为 MinIO）。
 */
@TableName("sys_file")
public class StoredFileEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String fileName;

    public String contentType;

    public Long sizeBytes;

    public String storagePath;

    public OffsetDateTime createdAt;

    public Long createdBy;
}
