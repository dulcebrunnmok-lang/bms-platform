package com.bms.platform.graphic.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.graphic.api.GraphicErrorCode;
import com.bms.platform.graphic.app.view.GraphicView;
import com.bms.platform.graphic.domain.GraphicContent;
import com.bms.platform.graphic.infra.entity.GraphicEntity;
import com.bms.platform.graphic.infra.mapper.GraphicMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.FieldErrorDetail;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组态画面的草稿维护与发布（M10 T50，domain-model 9.4）。
 *
 * <p>运行态只读取 {@code published_content}；草稿修改不会影响已发布画面。
 */
@Service
public class GraphicService {

    /** 画面内容的 JSON Schema（contracts/schemas/graphic.content.schema.json）。 */
    private static final String CONTENT_SCHEMA = "graphic.content";

    private final GraphicMapper graphicMapper;

    private final JsonSchemaValidator schemaValidator;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    private final ObjectMapper objectMapper;

    private final BuiltinGraphicCatalog builtinCatalog;

    public GraphicService(GraphicMapper graphicMapper, JsonSchemaValidator schemaValidator,
            SnowflakeIdGenerator idGenerator, AuditTrail auditTrail, ObjectMapper objectMapper,
            BuiltinGraphicCatalog builtinCatalog) {
        this.graphicMapper = graphicMapper;
        this.schemaValidator = schemaValidator;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
        this.objectMapper = objectMapper;
        this.builtinCatalog = builtinCatalog;
    }

    public PageResult<GraphicView> list(long projectId, PageParams params, String kind,
            String equipType) {
        QueryWrapper<GraphicEntity> wrapper = new QueryWrapper<GraphicEntity>()
                .eq("project_id", projectId).eq("deleted", false);
        if (kind != null && !kind.isBlank()) {
            wrapper.eq("kind", kind);
        }
        if (equipType != null && !equipType.isBlank()) {
            wrapper.eq("equip_type", equipType);
        }
        wrapper.orderByAsc("name");
        IPage<GraphicEntity> page = graphicMapper.selectPage(
                new Page<>(params.page(), params.size()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(GraphicService::toView).toList(),
                page.getTotal(), params.page(), params.size());
    }

    public GraphicView get(long projectId, long id) {
        return toView(require(projectId, id));
    }

    @Transactional
    public GraphicView create(long projectId, long userId, GraphicCommands.GraphicCommand command) {
        validateBasics(projectId, command, null);
        GraphicEntity entity = new GraphicEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.publishedVersion = 0;
        entity.version = 0;
        entity.deleted = false;
        entity.createdAt = OffsetDateTime.now();
        apply(entity, command);
        graphicMapper.insert(entity);
        auditTrail.record("gfx:graphic:create", "POST /api/v1/graphics",
                Map.of("graphicId", entity.id, "kind", entity.kind));
        return toView(entity);
    }

    @Transactional
    public GraphicView update(long projectId, long userId, long id,
            GraphicCommands.GraphicCommand command) {
        GraphicEntity entity = require(projectId, id);
        if (command.version() != null && command.version() != entity.version) {
            throw new BizException(GraphicErrorCode.GRAPHIC_INVALID, "画面已被他人修改，请刷新后重试");
        }
        validateBasics(projectId, command, entity);
        entity.updatedBy = userId;
        entity.version = entity.version == null ? 1 : entity.version + 1;
        apply(entity, command);
        graphicMapper.updateById(entity);
        auditTrail.record("gfx:graphic:update", "PUT /api/v1/graphics/" + id,
                Map.of("graphicId", id));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        GraphicEntity entity = require(projectId, id);
        if (entity.publishedVersion != null && entity.publishedVersion > 0) {
            throw new BizException(GraphicErrorCode.GRAPHIC_INVALID,
                    "画面已发布，不能删除；请先改为不再使用的画面");
        }
        entity.deleted = true;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        graphicMapper.updateById(entity);
        auditTrail.record("gfx:graphic:delete", "DELETE /api/v1/graphics/" + id,
                Map.of("graphicId", id));
    }

    /** 发布草稿：复制到 published_content 并递增发布版本，运行态随之切换。 */
    @Transactional
    public GraphicView publish(long projectId, long userId, long id) {
        GraphicEntity entity = require(projectId, id);
        if (entity.draftContent == null) {
            throw new BizException(GraphicErrorCode.CONTENT_INVALID, "画面草稿为空，无法发布");
        }
        validateContent(entity.kind, entity.draftContent);
        entity.publishedContent = new LinkedHashMap<>(entity.draftContent);
        entity.publishedVersion = entity.publishedVersion == null ? 1 : entity.publishedVersion + 1;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version == null ? 1 : entity.version + 1;
        graphicMapper.updateById(entity);
        auditTrail.record("gfx:graphic:publish", "POST /api/v1/graphics/" + id + ":publish",
                Map.of("graphicId", id, "publishedVersion", entity.publishedVersion));
        return toView(entity);
    }

    /**
     * 导入内置模板画面（幂等）：空调箱、新风机、冷站总图。
     *
     * <p>同名画面已存在时直接返回，不覆盖项目已修改的内容；新建的画面直接发布，
     * 因此按模板创建的设备可以立即打开对应画面。
     */
    @Transactional
    public List<GraphicView> ensureBuiltinTemplates(long projectId, long userId) {
        List<GraphicView> views = new ArrayList<>();
        for (BuiltinGraphicCatalog.Template template : builtinCatalog.templates()) {
            GraphicEntity existing = graphicMapper.selectOne(new QueryWrapper<GraphicEntity>()
                    .eq("project_id", projectId).eq("name", template.name()).eq("deleted", false));
            if (existing != null) {
                views.add(toView(existing));
                continue;
            }
            Map<String, Object> content = builtinCatalog.content(template);
            validateContent(template.kind(), content);
            GraphicEntity entity = new GraphicEntity();
            entity.id = idGenerator.nextId();
            entity.projectId = projectId;
            entity.name = template.name();
            entity.kind = template.kind();
            entity.equipType = template.equipType();
            entity.draftContent = deepCopy(content);
            entity.publishedContent = deepCopy(content);
            entity.publishedVersion = 1;
            entity.version = 0;
            entity.deleted = false;
            entity.createdBy = userId;
            entity.updatedBy = userId;
            entity.createdAt = OffsetDateTime.now();
            entity.updatedAt = entity.createdAt;
            graphicMapper.insert(entity);
            auditTrail.record("gfx:graphic:builtin", "POST /api/v1/graphics/builtin-templates",
                    Map.of("graphicId", entity.id, "equipType",
                            template.equipType() == null ? "" : template.equipType()));
            views.add(toView(entity));
        }
        return views;
    }

    GraphicEntity require(long projectId, long id) {
        GraphicEntity entity = graphicMapper.selectOne(new QueryWrapper<GraphicEntity>()
                .eq("id", id).eq("project_id", projectId).eq("deleted", false));
        if (entity == null) {
            throw new BizException(GraphicErrorCode.GRAPHIC_NOT_FOUND, "组态画面不存在");
        }
        return entity;
    }

    static GraphicView toView(GraphicEntity entity) {
        return new GraphicView(entity.id, entity.projectId, entity.name, entity.kind,
                entity.equipType, entity.draftContent, entity.publishedContent,
                entity.publishedVersion == null ? 0 : entity.publishedVersion,
                entity.version == null ? 0 : entity.version,
                entity.createdAt, entity.updatedAt);
    }

    private void validateBasics(long projectId, GraphicCommands.GraphicCommand command,
            GraphicEntity current) {
        if (command.name() == null || command.name().isBlank() || command.name().length() > 128) {
            throw invalid("画面名称不能为空且不超过 128 字");
        }
        if (!GraphicContent.KINDS.contains(command.kind())) {
            throw invalid("kind 只能是 EQUIP_TEMPLATE、CUSTOM 或 FLOOR_PLAN");
        }
        if (GraphicContent.KIND_EQUIP_TEMPLATE.equals(command.kind())
                && (command.equipType() == null || command.equipType().isBlank())) {
            throw invalid("模板画面必须指定 equipType");
        }
        long sameName = graphicMapper.selectCount(new QueryWrapper<GraphicEntity>()
                .eq("project_id", projectId).eq("name", command.name().trim()).eq("deleted", false)
                .ne(current != null, "id", current == null ? -1L : current.id));
        if (sameName > 0) {
            throw new BizException(GraphicErrorCode.GRAPHIC_INVALID, "画面名称已存在");
        }
        // 允许先创建空草稿，由编辑器补齐后再发布。
        if (command.draftContent() != null) {
            validateContent(command.kind(), command.draftContent());
        }
    }

    /** 内容校验：JSON Schema + 图元 id/绑定位置唯一 + 绑定方式与画面类型匹配。 */
    private void validateContent(String kind, Map<String, Object> content) {
        List<FieldErrorDetail> errors = schemaValidator.collectErrors(CONTENT_SCHEMA,
                objectMapper.valueToTree(content));
        if (!errors.isEmpty()) {
            throw new BizException(GraphicErrorCode.CONTENT_INVALID, "画面内容不符合 Schema", errors);
        }
        List<GraphicContent.Binding> bindings;
        try {
            bindings = GraphicContent.bindings(content);
        } catch (IllegalArgumentException ex) {
            throw new BizException(GraphicErrorCode.CONTENT_INVALID, ex.getMessage());
        }
        boolean template = GraphicContent.KIND_EQUIP_TEMPLATE.equals(kind);
        for (GraphicContent.Binding binding : bindings) {
            if (template && !binding.bySemanticKey()) {
                throw new BizException(GraphicErrorCode.CONTENT_INVALID,
                        "模板画面只能按 semanticKey 绑定，图元 " + binding.elementId() + " 使用了 pointId");
            }
            if (!template && binding.bySemanticKey()) {
                throw new BizException(GraphicErrorCode.CONTENT_INVALID,
                        "自定义画面只能按 pointId 绑定，图元 " + binding.elementId() + " 使用了 semanticKey");
            }
        }
    }

    private void apply(GraphicEntity entity, GraphicCommands.GraphicCommand command) {
        entity.name = command.name().trim();
        entity.kind = command.kind();
        // 只有模板画面保留适用设备类型，切换为其他类型时清空。
        entity.equipType = GraphicContent.KIND_EQUIP_TEMPLATE.equals(command.kind())
                ? command.equipType() : null;
        if (command.draftContent() != null) {
            entity.draftContent = deepCopy(command.draftContent());
        }
        entity.updatedAt = OffsetDateTime.now();
    }

    private Map<String, Object> deepCopy(Map<String, Object> content) {
        return objectMapper.convertValue(content, new TypeReference<LinkedHashMap<String, Object>>() {
        });
    }

    private static BizException invalid(String message) {
        return new BizException(GraphicErrorCode.GRAPHIC_INVALID, message);
    }
}
