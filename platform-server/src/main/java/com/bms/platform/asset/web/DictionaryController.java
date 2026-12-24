package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.DictionaryService;
import com.bms.platform.asset.app.TagSemanticService;
import com.bms.platform.asset.web.dto.TagDefResponse;
import com.bms.platform.asset.web.dto.UnitDefResponse;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 字典（M02）：GET /tag-defs、GET /units。
 */
@RestController
@RequestMapping("/api/v1")
public class DictionaryController {

    private final TagSemanticService tagSemanticService;

    private final DictionaryService dictionaryService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public DictionaryController(TagSemanticService tagSemanticService, DictionaryService dictionaryService,
            AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.tagSemanticService = tagSemanticService;
        this.dictionaryService = dictionaryService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping("/tag-defs")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public List<TagDefResponse> tagDefs(@RequestParam(required = false) String appliesTo) {
        long projectId = accessGuard.requireProject();
        return tagSemanticService.tagDefs(projectId, appliesTo).stream().map(mapper::toResponse).toList();
    }

    @GetMapping("/units")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public List<UnitDefResponse> units() {
        accessGuard.requireProject();
        return dictionaryService.units().stream().map(mapper::toResponse).toList();
    }
}
