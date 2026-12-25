package com.bms.platform.graphic.app;

import com.bms.platform.asset.api.EquipPointLookup;
import com.bms.platform.asset.api.EquipPointRef;
import com.bms.platform.asset.api.EquipmentRef;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.graphic.api.GraphicErrorCode;
import com.bms.platform.graphic.app.view.GraphicRuntimeView;
import com.bms.platform.graphic.domain.GraphicContent;
import com.bms.platform.graphic.infra.entity.GraphicEntity;
import com.bms.platform.shared.error.BizException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 画面运行态（M10 T50）：只读取已发布内容，并把绑定解析成具体点位。
 *
 * <p>模板画面绑定语义键，运行时按 {@code equipId} 解析——同一张空调箱模板画面
 * 分别传入两台设备 ID 时，解析出各自的点位（T50 验收）。
 */
@Service
public class GraphicRuntimeService {

    private final GraphicService graphicService;

    private final EquipPointLookup equipPointLookup;

    private final PointLookup pointLookup;

    public GraphicRuntimeService(GraphicService graphicService, EquipPointLookup equipPointLookup,
            PointLookup pointLookup) {
        this.graphicService = graphicService;
        this.equipPointLookup = equipPointLookup;
        this.pointLookup = pointLookup;
    }

    public GraphicRuntimeView runtime(long projectId, long graphicId, Long equipId) {
        GraphicEntity graphic = graphicService.require(projectId, graphicId);
        if (graphic.publishedContent == null) {
            throw new BizException(GraphicErrorCode.CONTENT_INVALID, "画面尚未发布，运行态不可用");
        }
        List<GraphicContent.Binding> bindings;
        try {
            bindings = GraphicContent.bindings(graphic.publishedContent);
        } catch (IllegalArgumentException ex) {
            throw new BizException(GraphicErrorCode.CONTENT_INVALID, ex.getMessage());
        }
        int publishedVersion = graphic.publishedVersion == null ? 0 : graphic.publishedVersion;
        if (GraphicContent.KIND_EQUIP_TEMPLATE.equals(graphic.kind)) {
            return templateRuntime(projectId, graphic, publishedVersion, bindings, equipId);
        }
        return directRuntime(projectId, graphic, publishedVersion, bindings);
    }

    /** 模板画面：semanticKey → 该设备的具体点位。 */
    private GraphicRuntimeView templateRuntime(long projectId, GraphicEntity graphic,
            int publishedVersion, List<GraphicContent.Binding> bindings, Long equipId) {
        if (equipId == null) {
            throw new BizException(GraphicErrorCode.RUNTIME_UNRESOLVED, "模板画面必须传入 equipId");
        }
        EquipmentRef equipment = equipPointLookup.findEquipment(projectId, equipId)
                .orElseThrow(() -> new BizException(GraphicErrorCode.RUNTIME_UNRESOLVED,
                        "设备不存在或不属于当前项目：" + equipId));
        if (graphic.equipType != null && !graphic.equipType.equals(equipment.equipType())) {
            throw new BizException(GraphicErrorCode.RUNTIME_UNRESOLVED,
                    "画面适用于 " + graphic.equipType + "，设备 " + equipment.code() + " 的类型为 "
                            + equipment.equipType());
        }
        Set<String> semanticKeys = bindings.stream()
                .map(GraphicContent.Binding::semanticKey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<EquipPointRef> points = equipPointLookup.findBySemanticKeys(projectId, equipId,
                semanticKeys);
        Map<String, Long> pointByKey = new LinkedHashMap<>();
        for (EquipPointRef point : points) {
            pointByKey.merge(point.semanticKey(), point.id(), Math::min);
        }
        List<String> missing = semanticKeys.stream().filter(key -> !pointByKey.containsKey(key))
                .toList();
        if (!missing.isEmpty()) {
            throw new BizException(GraphicErrorCode.RUNTIME_UNRESOLVED,
                    "设备 " + equipment.code() + " 上未找到语义键：" + String.join("、", missing));
        }
        List<GraphicRuntimeView.ResolvedBinding> resolved = bindings.stream()
                .map(binding -> new GraphicRuntimeView.ResolvedBinding(binding.elementId(),
                        binding.property(), pointByKey.get(binding.semanticKey()),
                        binding.semanticKey()))
                .toList();
        return new GraphicRuntimeView(graphic.id, publishedVersion, graphic.publishedContent, resolved);
    }

    /** 自定义画面与平面图：直接绑定 pointId，校验点位仍属于当前项目。 */
    private GraphicRuntimeView directRuntime(long projectId, GraphicEntity graphic,
            int publishedVersion, List<GraphicContent.Binding> bindings) {
        Set<Long> pointIds = bindings.stream().map(GraphicContent.Binding::pointId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, PointRef> found = pointLookup.findByIds(projectId, pointIds).stream()
                .collect(Collectors.toMap(PointRef::id, Function.identity(), (left, right) -> left));
        List<String> missing = new ArrayList<>();
        for (GraphicContent.Binding binding : bindings) {
            if (!found.containsKey(binding.pointId())) {
                missing.add(binding.pointId().toString());
            }
        }
        if (!missing.isEmpty()) {
            throw new BizException(GraphicErrorCode.RUNTIME_UNRESOLVED,
                    "画面绑定的点位不存在或不属于当前项目：" + String.join("、", missing));
        }
        List<GraphicRuntimeView.ResolvedBinding> resolved = bindings.stream()
                .map(binding -> new GraphicRuntimeView.ResolvedBinding(binding.elementId(),
                        binding.property(), binding.pointId(), null))
                .toList();
        return new GraphicRuntimeView(graphic.id, publishedVersion, graphic.publishedContent, resolved);
    }
}
