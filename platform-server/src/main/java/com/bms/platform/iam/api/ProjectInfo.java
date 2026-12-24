package com.bms.platform.iam.api;

/**
 * 项目基本信息（/me 返回“可访问的项目”）。
 *
 * <p>项目元数据属于 M02；M02 落地前由 IAM 以项目 ID 兜底展示。
 */
public record ProjectInfo(long id, String code, String name) {
}
