package com.bms.platform.graphic.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.graphic.api.GraphicErrorCode;
import com.bms.platform.graphic.app.view.SymbolView;
import com.bms.platform.graphic.infra.entity.SymbolEntity;
import com.bms.platform.graphic.infra.mapper.SymbolMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 图元库（M10 T50）：内置图元（{@code project_id} 为空，T54 导入）与项目自定义图元。
 */
@Service
public class SymbolService {

    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    /** 单个图元 SVG 的长度上限，避免把大文件塞进画面内容。 */
    private static final int MAX_SVG_LENGTH = 256 * 1024;

    private final SymbolMapper symbolMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public SymbolService(SymbolMapper symbolMapper, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail) {
        this.symbolMapper = symbolMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    /** 内置图元 + 当前项目自定义图元（symbol 是全局字典表，需显式过滤项目）。 */
    public List<SymbolView> list(long projectId) {
        return symbolMapper.selectList(new QueryWrapper<SymbolEntity>()
                        .and(wrapper -> wrapper.eq("project_id", projectId).or().isNull("project_id"))
                        .orderByAsc("code"))
                .stream().map(SymbolService::toView).toList();
    }

    @Transactional
    public SymbolView create(long projectId, long userId, GraphicCommands.SymbolCommand command) {
        if (command.code() == null || !CODE.matcher(command.code().trim()).matches()) {
            throw new BizException(GraphicErrorCode.SYMBOL_INVALID,
                    "图元编码只能包含字母、数字、下划线和连字符，且不超过 64 字");
        }
        if (command.name() == null || command.name().isBlank() || command.name().length() > 128) {
            throw new BizException(GraphicErrorCode.SYMBOL_INVALID, "图元名称不能为空且不超过 128 字");
        }
        if (command.svg() == null || command.svg().isBlank()) {
            throw new BizException(GraphicErrorCode.SYMBOL_INVALID, "图元 SVG 不能为空");
        }
        if (command.svg().length() > MAX_SVG_LENGTH) {
            throw new BizException(GraphicErrorCode.SYMBOL_INVALID, "图元 SVG 不能超过 256 KB");
        }
        if (command.category() != null && command.category().length() > 32) {
            throw new BizException(GraphicErrorCode.SYMBOL_INVALID, "图元分类不能超过 32 字");
        }
        String code = command.code().trim();
        long existing = symbolMapper.selectCount(new QueryWrapper<SymbolEntity>()
                .eq("project_id", projectId).eq("code", code));
        if (existing > 0) {
            throw new BizException(GraphicErrorCode.SYMBOL_CODE_EXISTS, "图元编码已存在：" + code);
        }
        SymbolEntity entity = new SymbolEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.code = code;
        entity.name = command.name().trim();
        entity.category = command.category();
        entity.svg = command.svg();
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.version = 0;
        entity.createdAt = OffsetDateTime.now();
        entity.updatedAt = OffsetDateTime.now();
        symbolMapper.insert(entity);
        auditTrail.record("gfx:symbol:create", "POST /api/v1/symbols",
                Map.of("symbolId", entity.id, "code", entity.code));
        return toView(entity);
    }

    static SymbolView toView(SymbolEntity entity) {
        return new SymbolView(entity.id, entity.projectId, entity.code, entity.name,
                entity.category, entity.svg, entity.version == null ? 0 : entity.version);
    }
}
