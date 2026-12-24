package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.AdoptResultView;
import com.bms.platform.asset.app.view.DiscoveryResultView;
import com.bms.platform.asset.app.view.FieldDeviceView;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.DiscoveryKind;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.DiscoveryRequestEntity;
import com.bms.platform.asset.infra.entity.DiscoveryResultEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.DiscoveryRequestMapper;
import com.bms.platform.asset.infra.mapper.DiscoveryResultMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 设备自动发现（mqtt-protocol.md 2：{@code {p}/{gw}/discovery} 与 {@code {p}/{gw}/discovery/result}）。
 *
 * <p>发起发现只落请求记录，由网关订阅 MQTT 后执行；结果进入暂存区，必须人工采纳才会生成
 * 通信设备与点位（contracts/openapi/assets.yaml）。
 */
@Service
public class DiscoveryService {

    private static final String STATUS_REQUESTED = "REQUESTED";

    private final DiscoveryRequestMapper requestMapper;

    private final DiscoveryResultMapper resultMapper;

    private final PointMapper pointMapper;

    private final ChannelService channelService;

    private final FieldDeviceService fieldDeviceService;

    private final PointService pointService;

    private final SnowflakeIdGenerator idGenerator;

    public DiscoveryService(DiscoveryRequestMapper requestMapper, DiscoveryResultMapper resultMapper,
            PointMapper pointMapper, ChannelService channelService, FieldDeviceService fieldDeviceService,
            PointService pointService, SnowflakeIdGenerator idGenerator) {
        this.requestMapper = requestMapper;
        this.resultMapper = resultMapper;
        this.pointMapper = pointMapper;
        this.channelService = channelService;
        this.fieldDeviceService = fieldDeviceService;
        this.pointService = pointService;
        this.idGenerator = idGenerator;
    }

    /** POST /gateways/{id}:discover：返回请求 ID（202）。 */
    @Transactional
    public String discover(long projectId, long gatewayId, long channelId, DiscoveryKind kind,
            Map<String, Object> params) {
        ChannelEntity channel = channelService.requireChannel(projectId, channelId);
        if (!channel.getGatewayId().equals(gatewayId)) {
            throw new BizException(AssetErrorCode.DISCOVERY_CHANNEL_MISMATCH, "通道不属于该网关");
        }
        if (kind == null) {
            throw BizException.invalidArgument("kind 不能为空");
        }
        long id = idGenerator.nextId();
        String reqId = "req-" + id;
        DiscoveryRequestEntity request = new DiscoveryRequestEntity();
        request.setId(id);
        request.setProjectId(projectId);
        request.setGatewayId(gatewayId);
        request.setChannelId(channelId);
        request.setReqId(reqId);
        request.setKind(kind);
        request.setParams(params);
        request.setStatus(STATUS_REQUESTED);
        request.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        requestMapper.insert(request);
        return reqId;
    }

    /** GET /discovery-results：可按网关与请求 ID 过滤。 */
    public List<DiscoveryResultView> listResults(long projectId, Long gatewayId, String reqId) {
        var wrapper = Wrappers.lambdaQuery(DiscoveryResultEntity.class)
                .eq(DiscoveryResultEntity::getProjectId, projectId);
        if (gatewayId != null) {
            wrapper.eq(DiscoveryResultEntity::getGatewayId, gatewayId);
        }
        if (reqId != null && !reqId.isBlank()) {
            wrapper.eq(DiscoveryResultEntity::getReqId, reqId);
        }
        wrapper.orderByDesc(DiscoveryResultEntity::getDiscoveredAt);
        return resultMapper.selectList(wrapper).stream().map(DiscoveryService::toView).toList();
    }

    /** POST /discovery-results:adopt：按结果生成通信设备与点位。 */
    @Transactional
    public AdoptResultView adopt(long projectId, List<Long> resultIds, long channelId) {
        ChannelEntity channel = channelService.requireChannel(projectId, channelId);
        List<Long> fieldDeviceIds = new ArrayList<>();
        List<Long> pointIds = new ArrayList<>();
        for (Long resultId : resultIds) {
            DiscoveryResultEntity result = requireResult(projectId, resultId);
            if (Boolean.TRUE.equals(result.getAdopted())) {
                throw new BizException(AssetErrorCode.DISCOVERY_RESULT_ADOPTED, "发现结果已被采纳：" + resultId);
            }
            if (!result.getGatewayId().equals(channel.getGatewayId())) {
                throw new BizException(AssetErrorCode.DISCOVERY_CHANNEL_MISMATCH,
                        "发现结果与目标通道不属于同一网关：" + resultId);
            }
            FieldDeviceView device = createFieldDevice(projectId, channelId, result);
            fieldDeviceIds.add(device.id());
            pointIds.addAll(createPoints(projectId, device.id(), result));
            resultMapper.update(null, Wrappers.lambdaUpdate(DiscoveryResultEntity.class)
                    .eq(DiscoveryResultEntity::getId, resultId)
                    .eq(DiscoveryResultEntity::getProjectId, projectId)
                    .set(DiscoveryResultEntity::getAdopted, true));
        }
        return new AdoptResultView(fieldDeviceIds, pointIds);
    }

    private DiscoveryResultEntity requireResult(long projectId, long resultId) {
        DiscoveryResultEntity result = resultMapper.selectOne(Wrappers.lambdaQuery(DiscoveryResultEntity.class)
                .eq(DiscoveryResultEntity::getId, resultId)
                .eq(DiscoveryResultEntity::getProjectId, projectId));
        if (result == null) {
            throw new BizException(AssetErrorCode.DISCOVERY_RESULT_NOT_FOUND, "发现结果不存在：" + resultId);
        }
        return result;
    }

    private FieldDeviceView createFieldDevice(long projectId, long channelId, DiscoveryResultEntity result) {
        String name = result.getDeviceName() == null || result.getDeviceName().isBlank()
                ? "BACnet-" + result.getDeviceInstance()
                : result.getDeviceName();
        Map<String, Object> address = new LinkedHashMap<>();
        address.put("deviceInstance", result.getDeviceInstance());
        return fieldDeviceService.create(projectId,
                new FieldDeviceCommand(channelId, name, address, null, null, null, true));
    }

    private List<Long> createPoints(long projectId, long fieldDeviceId, DiscoveryResultEntity result) {
        List<PointCommand> commands = new ArrayList<>();
        if (result.getObjects() != null) {
            for (Object raw : result.getObjects()) {
                if (raw instanceof Map<?, ?> object) {
                    PointCommand command = toPointCommand(projectId, fieldDeviceId, result, object);
                    if (command != null) {
                        commands.add(command);
                    }
                }
            }
        }
        return commands.isEmpty() ? List.of()
                : pointService.createBatch(projectId, commands).stream().map(view -> view.id()).toList();
    }

    private PointCommand toPointCommand(long projectId, long fieldDeviceId, DiscoveryResultEntity result,
            Map<?, ?> object) {
        String objectType = stringValue(object.get("objectType"));
        Integer instance = intValue(object.get("objectInstance"));
        if (objectType == null || instance == null) {
            return null;
        }
        PointValueType valueType = valueTypeOf(stringValue(object.get("valueType")), objectType);
        if (valueType == null) {
            return null;
        }
        String name = stringValue(object.get("name"));
        if (name == null) {
            name = objectType + " " + instance;
        }
        String code = uniqueCode(projectId, result.getDeviceInstance(), objectType, instance);
        Map<String, Object> address = new LinkedHashMap<>();
        address.put("objectType", objectType);
        address.put("objectInstance", instance);
        address.put("property", "PRESENT_VALUE");
        boolean writable = objectType.endsWith("_OUTPUT") || objectType.endsWith("_VALUE");
        return new PointCommand(code, name, null, null, PointSourceType.FIELD, valueType, fieldDeviceId,
                address, null, null, null, null, null, null, null, AcquireMode.POLL, null, null, null,
                writable, null, null, null, true, null);
    }

    private String uniqueCode(long projectId, int deviceInstance, String objectType, int instance) {
        String base = "FD" + deviceInstance + "-" + abbreviation(objectType) + instance;
        String candidate = base;
        int suffix = 2;
        while (pointMapper.selectCount(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId)
                .eq(PointEntity::getCode, candidate)) > 0) {
            candidate = base + "-" + suffix;
            suffix++;
        }
        return candidate;
    }

    private static String abbreviation(String objectType) {
        return switch (objectType) {
            case "ANALOG_INPUT" -> "AI";
            case "ANALOG_OUTPUT" -> "AO";
            case "ANALOG_VALUE" -> "AV";
            case "BINARY_INPUT" -> "BI";
            case "BINARY_OUTPUT" -> "BO";
            case "BINARY_VALUE" -> "BV";
            case "MULTI_STATE_INPUT" -> "MSI";
            case "MULTI_STATE_OUTPUT" -> "MSO";
            case "MULTI_STATE_VALUE" -> "MSV";
            default -> "OBJ";
        };
    }

    private static PointValueType valueTypeOf(String explicit, String objectType) {
        if (explicit != null) {
            try {
                return PointValueType.valueOf(explicit);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        if (objectType.startsWith("ANALOG_")) {
            return PointValueType.ANALOG;
        }
        if (objectType.startsWith("BINARY_")) {
            return PointValueType.DIGITAL;
        }
        if (objectType.startsWith("MULTI_STATE_")) {
            return PointValueType.ENUM;
        }
        return null;
    }

    private static String stringValue(Object value) {
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    private static Integer intValue(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private static DiscoveryResultView toView(DiscoveryResultEntity entity) {
        List<Map<String, Object>> objects = entity.getObjects() == null ? List.of()
                : entity.getObjects().stream()
                        .filter(Map.class::isInstance)
                        .map(object -> {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> typed = (Map<String, Object>) object;
                            return typed;
                        })
                        .toList();
        return new DiscoveryResultView(entity.getId(), entity.getReqId(), entity.getDeviceInstance(),
                entity.getDeviceName(), objects, Boolean.TRUE.equals(entity.getAdopted()),
                entity.getDiscoveredAt());
    }
}
