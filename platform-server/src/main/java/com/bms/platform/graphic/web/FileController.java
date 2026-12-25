package com.bms.platform.graphic.web;

import com.bms.platform.graphic.api.GraphicPermissionCodes;
import com.bms.platform.graphic.app.GraphicAccessGuard;
import com.bms.platform.graphic.app.StoredFileService;
import com.bms.platform.graphic.app.view.FileView;
import com.bms.platform.graphic.web.dto.GraphicDtos;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 组态文件上传与下载（M10 T50）：平面图、图片。
 */
@RestController
@RequestMapping("/api/v1/files")
public class FileController {

    private final GraphicAccessGuard accessGuard;

    private final StoredFileService fileService;

    public FileController(GraphicAccessGuard accessGuard, StoredFileService fileService) {
        this.accessGuard = accessGuard;
        this.fileService = fileService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.FILE_UPLOAD + "')")
    public ResponseEntity<GraphicDtos.FileUploadResponse> upload(
            @RequestPart("file") MultipartFile file) {
        long projectId = accessGuard.requireProject();
        FileView view = fileService.upload(projectId, accessGuard.currentUserId(), file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new GraphicDtos.FileUploadResponse(Long.toString(view.id()), view.url()));
    }

    /** 下载/内联展示上传的文件，URL 与上传返回的 url 一致。 */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_READ + "')")
    public ResponseEntity<Resource> download(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        FileView view = fileService.get(projectId, GraphicWebMapper.requireId(id, "id"));
        Path path = view.storagePath();
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(view.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(view.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new FileSystemResource(path));
    }
}
