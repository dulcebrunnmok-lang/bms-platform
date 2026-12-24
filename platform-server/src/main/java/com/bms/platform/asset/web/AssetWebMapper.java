package com.bms.platform.asset.web;

import com.bms.platform.asset.app.view.AdoptResultView;
import com.bms.platform.asset.app.view.ChannelView;
import com.bms.platform.asset.app.view.ConfigStatusView;
import com.bms.platform.asset.app.view.DiscoveryResultView;
import com.bms.platform.asset.app.view.EquipTemplateView;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.app.view.FieldDeviceView;
import com.bms.platform.asset.app.view.GatewayConfigView;
import com.bms.platform.asset.app.view.GatewayView;
import com.bms.platform.asset.app.view.ImportReportView;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.app.view.RelationView;
import com.bms.platform.asset.app.view.SpaceView;
import com.bms.platform.asset.app.view.TagDefView;
import com.bms.platform.asset.app.view.TagSuggestionView;
import com.bms.platform.asset.app.view.UnitDefView;
import com.bms.platform.asset.web.dto.AdoptResultResponse;
import com.bms.platform.asset.web.dto.ChannelResponse;
import com.bms.platform.asset.web.dto.ConfigStatusResponse;
import com.bms.platform.asset.web.dto.DiscoveryResultResponse;
import com.bms.platform.asset.web.dto.EquipTemplateResponse;
import com.bms.platform.asset.web.dto.EquipmentResponse;
import com.bms.platform.asset.web.dto.FieldDeviceResponse;
import com.bms.platform.asset.web.dto.GatewayConfigResponse;
import com.bms.platform.asset.web.dto.GatewayResponse;
import com.bms.platform.asset.web.dto.ImportReportResponse;
import com.bms.platform.asset.web.dto.PointResponse;
import com.bms.platform.asset.web.dto.RelationResponse;
import com.bms.platform.asset.web.dto.SpaceNodeResponse;
import com.bms.platform.asset.web.dto.SpaceResponse;
import com.bms.platform.asset.web.dto.TagDefResponse;
import com.bms.platform.asset.web.dto.TagSuggestionResponse;
import com.bms.platform.asset.web.dto.UnitDefResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 视图 → 响应 DTO 的转换（dev-conventions 3.1：对象转换使用 MapStruct）。
 *
 * <p>ID 由 long 转换为字符串（api-design.md 1：雪花 ID 超出 JS 数字精度）；
 * 枚举自动按名称转换为字符串。
 */
@Mapper(componentModel = "spring")
public interface AssetWebMapper {

    SpaceResponse toResponse(SpaceView view);

    /** 树节点：children 由 Controller 递归填充。 */
    @Mapping(target = "children", ignore = true)
    SpaceNodeResponse toNode(SpaceView view);

    EquipmentResponse toResponse(EquipmentView view);

    RelationResponse toResponse(RelationView view);

    PointResponse toResponse(PointView view);

    TagDefResponse toResponse(TagDefView view);

    UnitDefResponse toResponse(UnitDefView view);

    EquipTemplateResponse toResponse(EquipTemplateView view);

    GatewayResponse toResponse(GatewayView view);

    ChannelResponse toResponse(ChannelView view);

    FieldDeviceResponse toResponse(FieldDeviceView view);

    ConfigStatusResponse toResponse(ConfigStatusView view);

    DiscoveryResultResponse toResponse(DiscoveryResultView view);

    AdoptResultResponse toResponse(AdoptResultView view);

    GatewayConfigResponse toResponse(GatewayConfigView view);

    GatewayConfigResponse.GatewayInfo toResponse(GatewayConfigView.GatewayInfo info);

    GatewayConfigResponse.ChannelConfig toResponse(GatewayConfigView.ChannelConfig config);

    GatewayConfigResponse.FieldDeviceConfig toResponse(GatewayConfigView.FieldDeviceConfig config);

    GatewayConfigResponse.PointConfig toResponse(GatewayConfigView.PointConfig config);

    ImportReportResponse.ImportErrorResponse toResponse(ImportReportView.ImportErrorView view);

    TagSuggestionResponse toResponse(TagSuggestionView view);
}
