package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.ImportReportView;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.ChannelProtocol;
import com.bms.platform.asset.domain.PointExpression;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.entity.PointImportBatchEntity;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.entity.UnitDefEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.PointImportBatchMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import com.bms.platform.asset.infra.mapper.UnitDefMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 点位批量导入（T15）：两阶段导入，第一阶段逐行校验并返回报告与一次性令牌，第二阶段提交。
 *
 * <p>校验阶段只做内存预加载（已有编码、通信设备、空间、设备、单位各查一次库），
 * 单行不再访问数据库，因此 5 万行可在 60 秒内完成（验收指标）。
 */
@Service
public class PointImportService {

    /** 单次导入的行数上限，防止内存与令牌膨胀。 */
    private static final int MAX_ROWS = 100_000;

    /** 导入令牌有效期（分钟）。 */
    private static final int TOKEN_TTL_MINUTES = 30;

    private static final String STATUS_VALIDATED = "VALIDATED";

    private static final String STATUS_COMMITTED = "COMMITTED";

    private final PointImportBatchMapper batchMapper;

    private final PointMapper pointMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final ChannelMapper channelMapper;

    private final SpaceMapper spaceMapper;

    private final EquipmentMapper equipmentMapper;

    private final UnitDefMapper unitDefMapper;

    private final PointService pointService;

    private final PointExcelService excelService;

    private final JsonSchemaValidator schemaValidator;

    private final ObjectMapper objectMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AssetAccessGuard accessGuard;

    public PointImportService(PointImportBatchMapper batchMapper, PointMapper pointMapper,
            FieldDeviceMapper fieldDeviceMapper, ChannelMapper channelMapper, SpaceMapper spaceMapper,
            EquipmentMapper equipmentMapper, UnitDefMapper unitDefMapper, PointService pointService,
            PointExcelService excelService, JsonSchemaValidator schemaValidator, ObjectMapper objectMapper,
            SnowflakeIdGenerator idGenerator, AssetAccessGuard accessGuard) {
        this.batchMapper = batchMapper;
        this.pointMapper = pointMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.channelMapper = channelMapper;
        this.spaceMapper = spaceMapper;
        this.equipmentMapper = equipmentMapper;
        this.unitDefMapper = unitDefMapper;
        this.pointService = pointService;
        this.excelService = excelService;
        this.schemaValidator = schemaValidator;
        this.objectMapper = objectMapper;
        this.idGenerator = idGenerator;
        this.accessGuard = accessGuard;
    }

    /** POST /points:batch-import。 */
    @Transactional
    public ImportReportView validate(long projectId, MultipartFile file) {
        List<PointExcelService.RawRow> rows;
        try (InputStream in = file.getInputStream()) {
            rows = excelService.parse(in, file.getOriginalFilename());
        } catch (IOException ex) {
            throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID, "读取上传文件失败");
        }
        if (rows.size() > MAX_ROWS) {
            throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID,
                    "单次最多导入 " + MAX_ROWS + " 行，当前 " + rows.size() + " 行");
        }

        Preload preload = preload(projectId);
        Set<String> seenCodes = new HashSet<>();
        List<Map<String, Object>> errorMaps = new ArrayList<>();
        List<Map<String, Object>> validRows = new ArrayList<>();
        int invalidRows = 0;
        for (PointExcelService.RawRow row : rows) {
            List<ImportReportView.ImportErrorView> rowErrors = new ArrayList<>();
            PointCommand command = toCommand(row, seenCodes, preload, rowErrors);
            if (rowErrors.isEmpty() && command != null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> rowMap = objectMapper.convertValue(command, Map.class);
                validRows.add(rowMap);
            } else {
                invalidRows++;
                for (ImportReportView.ImportErrorView error : rowErrors) {
                    errorMaps.add(Map.of("row", error.row(), "field", error.field(), "message", error.message()));
                }
            }
        }

        PointImportBatchEntity batch = new PointImportBatchEntity();
        batch.setId(idGenerator.nextId());
        batch.setProjectId(projectId);
        batch.setImportToken(UUID.randomUUID().toString());
        batch.setFileName(file.getOriginalFilename());
        batch.setTotal(rows.size());
        batch.setValidCount(validRows.size());
        batch.setInvalidCount(invalidRows);
        batch.setErrors(errorMaps);
        batch.setRows(validRows);
        batch.setStatus(STATUS_VALIDATED);
        batch.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        batch.setCreatedBy(accessGuard.currentUserId());
        batch.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(TOKEN_TTL_MINUTES));
        batchMapper.insert(batch);
        return new ImportReportView(batch.getImportToken(), rows.size(), validRows.size(), invalidRows,
                errorMaps.stream()
                        .map(map -> new ImportReportView.ImportErrorView((Integer) map.get("row"),
                                (String) map.get("field"), (String) map.get("message")))
                        .toList());
    }

    /** POST /points:batch-import-commit：返回任务 ID（当前实现同步执行，任务在响应前已完成）。 */
    @Transactional
    public String commit(long projectId, String importToken) {
        PointImportBatchEntity batch = batchMapper.selectOne(Wrappers.lambdaQuery(PointImportBatchEntity.class)
                .eq(PointImportBatchEntity::getProjectId, projectId)
                .eq(PointImportBatchEntity::getImportToken, importToken));
        if (batch == null || !STATUS_VALIDATED.equals(batch.getStatus())
                || batch.getExpiresAt() == null || batch.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))) {
            throw new BizException(AssetErrorCode.IMPORT_TOKEN_INVALID, "导入令牌无效、已过期或已提交");
        }
        List<PointCommand> commands = new ArrayList<>();
        if (batch.getRows() != null) {
            for (Map<String, Object> row : batch.getRows()) {
                commands.add(objectMapper.convertValue(row, PointCommand.class));
            }
        }
        pointService.createBatch(projectId, commands);
        batchMapper.update(null, Wrappers.lambdaUpdate(PointImportBatchEntity.class)
                .eq(PointImportBatchEntity::getId, batch.getId())
                .eq(PointImportBatchEntity::getProjectId, projectId)
                .set(PointImportBatchEntity::getStatus, STATUS_COMMITTED));
        return Long.toString(batch.getId());
    }

    private record Preload(Set<String> existingCodes, Map<Long, ChannelProtocol> deviceProtocols,
            Set<Long> spaceIds, Set<Long> equipmentIds, Set<String> unitCodes) {
    }

    private Preload preload(long projectId) {
        Set<String> codes = new HashSet<>(pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                        .eq(PointEntity::getProjectId, projectId)
                        .select(PointEntity::getCode))
                .stream()
                .map(PointEntity::getCode)
                .toList());
        Map<Long, ChannelProtocol> channelProtocols = new HashMap<>();
        for (ChannelEntity channel : channelMapper.selectList(Wrappers.lambdaQuery(ChannelEntity.class)
                .eq(ChannelEntity::getProjectId, projectId)
                .select(ChannelEntity::getId, ChannelEntity::getProtocol))) {
            channelProtocols.put(channel.getId(), channel.getProtocol());
        }
        Map<Long, ChannelProtocol> deviceProtocols = new HashMap<>();
        for (FieldDeviceEntity device : fieldDeviceMapper.selectList(Wrappers.lambdaQuery(FieldDeviceEntity.class)
                .eq(FieldDeviceEntity::getProjectId, projectId)
                .select(FieldDeviceEntity::getId, FieldDeviceEntity::getChannelId))) {
            deviceProtocols.put(device.getId(), channelProtocols.get(device.getChannelId()));
        }
        Set<Long> spaceIds = new HashSet<>(spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                        .eq(SpaceEntity::getProjectId, projectId)
                        .select(SpaceEntity::getId))
                .stream()
                .map(SpaceEntity::getId)
                .toList());
        Set<Long> equipmentIds = new HashSet<>(equipmentMapper.selectList(Wrappers.lambdaQuery(EquipmentEntity.class)
                        .eq(EquipmentEntity::getProjectId, projectId)
                        .select(EquipmentEntity::getId))
                .stream()
                .map(EquipmentEntity::getId)
                .toList());
        Set<String> unitCodes = new HashSet<>(unitDefMapper.selectList(null).stream()
                .map(UnitDefEntity::getCode)
                .toList());
        return new Preload(codes, deviceProtocols, spaceIds, equipmentIds, unitCodes);
    }

    private PointCommand toCommand(PointExcelService.RawRow row, Set<String> seenCodes, Preload preload,
            List<ImportReportView.ImportErrorView> errors) {
        Map<String, String> values = row.values();
        int rowNumber = row.rowNumber();

        String code = values.get("code");
        if (code.isEmpty()) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "code", "不能为空"));
        } else if (code.length() > 96) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "code", "长度不能超过 96"));
        } else if (!seenCodes.add(code)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "code", "文件内编码重复"));
        } else if (preload.existingCodes().contains(code)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "code", "编码已存在"));
        }

        String name = values.get("name");
        if (name.isEmpty()) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "name", "不能为空"));
        } else if (name.length() > 128) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "name", "长度不能超过 128"));
        }

        PointSourceType sourceType = enumValue(PointSourceType.class, values.get("sourceType"), rowNumber,
                "sourceType", errors);
        PointValueType valueType = enumValue(PointValueType.class, values.get("valueType"), rowNumber,
                "valueType", errors);
        AcquireMode acquireMode = optionalEnum(AcquireMode.class, values.get("acquireMode"), rowNumber,
                "acquireMode", errors);

        Long fieldDeviceId = parseLong(values.get("fieldDeviceId"), rowNumber, "fieldDeviceId", errors);
        Long spaceId = parseLong(values.get("spaceId"), rowNumber, "spaceId", errors);
        Long equipId = parseLong(values.get("equipId"), rowNumber, "equipId", errors);
        Integer precision = parseInt(values.get("precision"), rowNumber, "precision", errors);
        Double validMin = parseDouble(values.get("validMin"), rowNumber, "validMin", errors);
        Double validMax = parseDouble(values.get("validMax"), rowNumber, "validMax", errors);
        Integer pollS = parseInt(values.get("pollS"), rowNumber, "pollS", errors);
        Double storeDeadband = parseDouble(values.get("storeDeadband"), rowNumber, "storeDeadband", errors);
        Integer heartbeatS = parseInt(values.get("heartbeatS"), rowNumber, "heartbeatS", errors);
        Boolean writable = parseBoolean(values.get("writable"), rowNumber, "writable", errors);
        Boolean enabled = parseBoolean(values.get("enabled"), rowNumber, "enabled", errors);

        if (spaceId != null && !preload.spaceIds().contains(spaceId)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "spaceId", "空间不存在"));
        }
        if (equipId != null && !preload.equipmentIds().contains(equipId)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "equipId", "设备不存在"));
        }
        String unit = values.get("unit");
        if (!unit.isEmpty() && !preload.unitCodes().contains(unit)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "unit", "单位不存在"));
        }
        if (precision != null && (precision < 0 || precision > 10)) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "precision", "必须介于 0 和 10 之间"));
        }
        if (pollS != null && pollS < 1) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "pollS", "必须大于 0"));
        }
        if (validMin != null && validMax != null && validMin > validMax) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "validMin", "不能大于 validMax"));
        }

        Map<String, Object> address = parseJson(values.get("address"), rowNumber, "address", errors);
        Map<String, Object> transform = parseJson(values.get("transform"), rowNumber, "transform", errors);
        Map<String, Object> tagValues = parseJson(values.get("tagValues"), rowNumber, "tagValues", errors);

        String expression = values.get("expression");
        ChannelProtocol protocol = null;
        if (sourceType == PointSourceType.FIELD) {
            if (fieldDeviceId == null) {
                errors.add(new ImportReportView.ImportErrorView(rowNumber, "fieldDeviceId",
                        "FIELD 类型必须填写 fieldDeviceId"));
            } else {
                protocol = preload.deviceProtocols().get(fieldDeviceId);
                if (protocol == null) {
                    errors.add(new ImportReportView.ImportErrorView(rowNumber, "fieldDeviceId", "通信设备不存在"));
                }
            }
            if (address == null || address.isEmpty()) {
                errors.add(new ImportReportView.ImportErrorView(rowNumber, "address",
                        "FIELD 类型必须填写 address"));
            } else if (protocol != null) {
                if (protocol.supportsAddressSchema()) {
                    schemaValidator.collectErrors("point.address", objectMapper.valueToTree(address))
                            .forEach(detail -> errors.add(new ImportReportView.ImportErrorView(rowNumber,
                                    "address", detail.message())));
                }
                String discriminator = protocol.pointAddressField();
                if (discriminator != null && !address.containsKey(discriminator)) {
                    errors.add(new ImportReportView.ImportErrorView(rowNumber, "address",
                            "与通道协议 " + protocol + " 不匹配，缺少 " + discriminator));
                }
            }
        } else if (fieldDeviceId != null) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "fieldDeviceId",
                    "只有 FIELD 类型可以设置 fieldDeviceId"));
        }
        if (sourceType != PointSourceType.FIELD && address != null) {
            schemaValidator.collectErrors("point.address", objectMapper.valueToTree(address))
                    .forEach(detail -> errors.add(new ImportReportView.ImportErrorView(rowNumber,
                            "address", detail.message())));
        }
        if (sourceType == PointSourceType.VIRTUAL) {
            if (expression == null || expression.isBlank()) {
                errors.add(new ImportReportView.ImportErrorView(rowNumber, "expression",
                        "计算点必须填写 expression"));
            } else {
                try {
                    PointExpression.validateSyntax(expression);
                } catch (BizException ex) {
                    errors.add(new ImportReportView.ImportErrorView(rowNumber, "expression", ex.getMessage()));
                }
            }
        } else if (expression != null && !expression.isBlank()) {
            errors.add(new ImportReportView.ImportErrorView(rowNumber, "expression",
                    "只有计算点（VIRTUAL）可以配置 expression"));
        }

        if (!errors.isEmpty()) {
            return null;
        }
        return new PointCommand(code, name, equipId, spaceId, sourceType, valueType, fieldDeviceId, address,
                expression, transform, unit.isEmpty() ? null : unit, precision, validMin, validMax, null,
                acquireMode, pollS, storeDeadband, heartbeatS, Boolean.TRUE.equals(writable), null,
                splitMarkers(values.get("markers")), tagValues, enabled == null || enabled, null);
    }

    private static List<String> splitMarkers(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(marker -> !marker.isEmpty())
                .toList();
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "不能为空"));
            return null;
        }
        return optionalEnum(type, raw, row, field, errors);
    }

    private static <E extends Enum<E>> E optionalEnum(Class<E> type, String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, raw.trim());
        } catch (IllegalArgumentException ex) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "取值不合法：" + raw));
            return null;
        }
    }

    private static Long parseLong(String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "必须是整数"));
            return null;
        }
    }

    private static Integer parseInt(String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "必须是整数"));
            return null;
        }
    }

    private static Double parseDouble(String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "必须是数字"));
            return null;
        }
    }

    private static Boolean parseBoolean(String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if ("true".equalsIgnoreCase(raw.trim())) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw.trim())) {
            return false;
        }
        errors.add(new ImportReportView.ImportErrorView(row, field, "必须是 true 或 false"));
        return null;
    }

    private Map<String, Object> parseJson(String raw, int row, String field,
            List<ImportReportView.ImportErrorView> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<>() {
            });
        } catch (IOException ex) {
            errors.add(new ImportReportView.ImportErrorView(row, field, "不是合法的 JSON 对象"));
            return null;
        }
    }
}
