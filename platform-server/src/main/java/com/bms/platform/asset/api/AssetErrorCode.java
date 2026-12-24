package com.bms.platform.asset.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 资产模块错误码（api-design.md 1.2：`{模块缩写}-{三位数字}`，资产缩写为 AST）。
 */
public enum AssetErrorCode implements ErrorCode {

    SPACE_NOT_FOUND("AST-001", HttpStatus.NOT_FOUND, "空间不存在"),
    SPACE_CODE_EXISTS("AST-002", HttpStatus.CONFLICT, "空间编码已存在"),
    SPACE_HAS_CHILDREN("AST-003", HttpStatus.UNPROCESSABLE_ENTITY, "空间下仍有子空间，不能删除"),
    SPACE_HAS_EQUIPMENTS("AST-004", HttpStatus.UNPROCESSABLE_ENTITY, "空间下仍有设备，不能删除"),
    SPACE_DEPTH_EXCEEDED("AST-005", HttpStatus.UNPROCESSABLE_ENTITY, "空间层级超过上限"),
    SPACE_MOVE_INTO_SUBTREE("AST-006", HttpStatus.UNPROCESSABLE_ENTITY, "不能把空间移动到自己或自己的子树下"),
    SPACE_TYPE_NOT_ALLOWED("AST-007", HttpStatus.UNPROCESSABLE_ENTITY, "空间类型与层级不匹配"),
    EQUIPMENT_NOT_FOUND("AST-008", HttpStatus.NOT_FOUND, "设备不存在"),
    EQUIPMENT_CODE_EXISTS("AST-009", HttpStatus.CONFLICT, "设备编码已存在"),
    EQUIPMENT_PARENT_CYCLE("AST-010", HttpStatus.UNPROCESSABLE_ENTITY, "设备组成关系不能形成环"),
    EQUIPMENT_HAS_CHILDREN("AST-011", HttpStatus.UNPROCESSABLE_ENTITY, "设备下仍有组成设备，不能删除"),
    RELATION_NOT_FOUND("AST-012", HttpStatus.NOT_FOUND, "语义关系不存在"),
    RELATION_EXISTS("AST-013", HttpStatus.CONFLICT, "语义关系已存在"),
    RELATION_INVALID("AST-014", HttpStatus.UNPROCESSABLE_ENTITY, "语义关系引用的实体不合法"),
    VERSION_CONFLICT("AST-015", HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试"),
    POINT_NOT_FOUND("AST-016", HttpStatus.NOT_FOUND, "点位不存在"),
    POINT_CODE_EXISTS("AST-017", HttpStatus.CONFLICT, "点位编码已存在"),
    VALUE_TYPE_IMMUTABLE("AST-018", HttpStatus.UNPROCESSABLE_ENTITY, "点位值类型创建后不可修改"),
    POINT_FIELD_ADDRESS_REQUIRED("AST-019", HttpStatus.UNPROCESSABLE_ENTITY, "现场采集点位必须配置通信设备与协议地址"),
    POINT_EXPRESSION_REQUIRED("AST-020", HttpStatus.UNPROCESSABLE_ENTITY, "计算点必须配置表达式"),
    EXPRESSION_INVALID("AST-021", HttpStatus.UNPROCESSABLE_ENTITY, "计算点表达式不合法"),
    EXPRESSION_REFERENCE_NOT_FOUND("AST-022", HttpStatus.UNPROCESSABLE_ENTITY, "表达式引用的点位不存在"),
    EXPRESSION_CYCLE("AST-023", HttpStatus.UNPROCESSABLE_ENTITY, "计算点之间不允许循环引用"),
    POINT_NOT_WRITABLE("AST-024", HttpStatus.UNPROCESSABLE_ENTITY, "点位未开启可写，禁止下发控制指令"),
    UNIT_NOT_FOUND("AST-025", HttpStatus.UNPROCESSABLE_ENTITY, "单位不存在"),
    POINT_LOCATION_REQUIRED("AST-027", HttpStatus.UNPROCESSABLE_ENTITY, "点位必须关联空间或设备，才能按数据权限归属"),
    TEMPLATE_NOT_FOUND("AST-028", HttpStatus.NOT_FOUND, "设备模板不存在"),
    TEMPLATE_INVALID("AST-029", HttpStatus.UNPROCESSABLE_ENTITY, "设备模板的点位清单不合法"),
    GATEWAY_NOT_FOUND("AST-026", HttpStatus.NOT_FOUND, "网关不存在"),
    GATEWAY_CODE_EXISTS("AST-030", HttpStatus.CONFLICT, "网关编码已存在"),
    GATEWAY_HAS_CHANNELS("AST-031", HttpStatus.UNPROCESSABLE_ENTITY, "网关下仍有通道，不能删除"),
    CHANNEL_NOT_FOUND("AST-032", HttpStatus.NOT_FOUND, "通道不存在"),
    CHANNEL_HAS_DEVICES("AST-033", HttpStatus.UNPROCESSABLE_ENTITY, "通道下仍有通信设备，不能删除"),
    FIELD_DEVICE_NOT_FOUND("AST-034", HttpStatus.NOT_FOUND, "通信设备不存在"),
    FIELD_DEVICE_HAS_POINTS("AST-035", HttpStatus.UNPROCESSABLE_ENTITY, "通信设备下仍有点位，不能删除"),
    PROTOCOL_ADDRESS_MISMATCH("AST-036", HttpStatus.UNPROCESSABLE_ENTITY, "协议地址与通道协议不匹配"),
    DISCOVERY_RESULT_NOT_FOUND("AST-037", HttpStatus.NOT_FOUND, "发现结果不存在"),
    DISCOVERY_RESULT_ADOPTED("AST-038", HttpStatus.UNPROCESSABLE_ENTITY, "发现结果已被采纳"),
    DISCOVERY_CHANNEL_MISMATCH("AST-039", HttpStatus.UNPROCESSABLE_ENTITY, "发现结果与目标通道不属于同一网关"),
    CERTIFICATE_UNAUTHORIZED("AST-040", HttpStatus.UNAUTHORIZED, "网关客户端证书未注册或已失效"),
    IMPORT_TOKEN_INVALID("AST-041", HttpStatus.UNPROCESSABLE_ENTITY, "导入令牌无效、已过期或已提交"),
    IMPORT_FILE_INVALID("AST-042", HttpStatus.UNPROCESSABLE_ENTITY, "导入文件格式不正确");

    private final String code;
    private final HttpStatus status;
    private final String title;

    AssetErrorCode(String code, HttpStatus status, String title) {
        this.code = code;
        this.status = status;
        this.title = title;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }
}
