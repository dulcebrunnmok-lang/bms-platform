package com.bms.platform.asset.web;

import com.bms.platform.asset.app.view.EquipTemplateView;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.app.view.RelationView;
import com.bms.platform.asset.app.view.SpaceView;
import com.bms.platform.asset.app.view.TagDefView;
import com.bms.platform.asset.app.view.UnitDefView;
import com.bms.platform.asset.web.dto.EquipTemplateResponse;
import com.bms.platform.asset.web.dto.EquipmentResponse;
import com.bms.platform.asset.web.dto.PointResponse;
import com.bms.platform.asset.web.dto.RelationResponse;
import com.bms.platform.asset.web.dto.SpaceNodeResponse;
import com.bms.platform.asset.web.dto.SpaceResponse;
import com.bms.platform.asset.web.dto.TagDefResponse;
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
}
