package com.bms.platform.graphic.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.graphic.api.GraphicErrorCode;
import com.bms.platform.graphic.app.view.FileView;
import com.bms.platform.graphic.infra.GraphicProperties;
import com.bms.platform.graphic.infra.entity.StoredFileEntity;
import com.bms.platform.graphic.infra.mapper.StoredFileMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传（M10 T50）：平面图、图片等。
 *
 * <p>一期文件本体落本地磁盘（{@code bms.graphic.file-dir}），元数据存 {@code sys_file}；
 * 部署时挂载共享卷或替换为 MinIO，接口保持不变。
 */
@Service
public class StoredFileService {

    /** 画面只使用图片与平面图，限制类型避免上传任意文件。 */
    private static final String PDF = "application/pdf";

    private static final int MAX_FILE_NAME_LENGTH = 256;

    private final StoredFileMapper fileMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final GraphicProperties properties;

    private final AuditTrail auditTrail;

    public StoredFileService(StoredFileMapper fileMapper, SnowflakeIdGenerator idGenerator,
            GraphicProperties properties, AuditTrail auditTrail) {
        this.fileMapper = fileMapper;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.auditTrail = auditTrail;
    }

    @Transactional
    public FileView upload(long projectId, long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalid("上传文件不能为空");
        }
        long maxBytes = properties.getMaxFileSize().toBytes();
        if (file.getSize() > maxBytes) {
            throw invalid("文件大小不能超过 " + properties.getMaxFileSize().toMegabytes() + " MB");
        }
        String contentType = normalizeContentType(file.getContentType());
        if (!contentType.startsWith("image/") && !PDF.equals(contentType)) {
            throw invalid("只允许上传图片或 PDF，当前类型：" + contentType);
        }
        String fileName = normalizeName(file.getOriginalFilename());
        long id = idGenerator.nextId();
        Path target = Path.of(properties.getFileDir(), Long.toString(projectId), Long.toString(id));
        try {
            Files.createDirectories(target.getParent());
            file.transferTo(target);
        } catch (IOException ex) {
            throw new BizException(CommonErrorCode.INTERNAL_ERROR, "文件写入失败：" + ex.getMessage());
        }
        StoredFileEntity entity = new StoredFileEntity();
        entity.id = id;
        entity.projectId = projectId;
        entity.fileName = fileName;
        entity.contentType = contentType;
        entity.sizeBytes = file.getSize();
        entity.storagePath = target.toAbsolutePath().toString();
        entity.createdAt = OffsetDateTime.now();
        entity.createdBy = userId;
        fileMapper.insert(entity);
        auditTrail.record("gfx:file:upload", "POST /api/v1/files",
                Map.of("fileId", id, "fileName", fileName, "sizeBytes", entity.sizeBytes));
        return toView(entity);
    }

    public FileView get(long projectId, long id) {
        StoredFileEntity entity = fileMapper.selectOne(new QueryWrapper<StoredFileEntity>()
                .eq("id", id).eq("project_id", projectId));
        if (entity == null) {
            throw new BizException(GraphicErrorCode.FILE_NOT_FOUND, "文件不存在");
        }
        FileView view = toView(entity);
        if (!Files.isRegularFile(view.storagePath())) {
            throw new BizException(GraphicErrorCode.FILE_NOT_FOUND, "文件已丢失，请重新上传");
        }
        return view;
    }

    static FileView toView(StoredFileEntity entity) {
        return new FileView(entity.id, entity.projectId, entity.fileName, entity.contentType,
                entity.sizeBytes == null ? 0 : entity.sizeBytes,
                "/api/v1/files/" + entity.id, Path.of(entity.storagePath));
    }

    private static String normalizeContentType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "application/octet-stream";
        }
        return raw.split(";")[0].trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String normalizeName(String raw) {
        String name = raw == null || raw.isBlank() ? "file" : raw.trim();
        name = name.replace('\\', '/');
        int separator = name.lastIndexOf('/');
        if (separator >= 0) {
            name = name.substring(separator + 1);
        }
        return name.length() > MAX_FILE_NAME_LENGTH ? name.substring(0, MAX_FILE_NAME_LENGTH) : name;
    }

    private static BizException invalid(String message) {
        return new BizException(GraphicErrorCode.FILE_INVALID, message);
    }
}
