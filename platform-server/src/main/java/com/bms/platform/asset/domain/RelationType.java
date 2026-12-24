package com.bms.platform.asset.domain;

/**
 * 语义关系类型（domain-model 5.2）：只存储树结构以外的关系。
 */
public enum RelationType {

    /** 供给，如冷机供冷给空调箱。 */
    FEEDS,

    /** 服务于空间。 */
    SERVES,

    /** 控制关系。 */
    CONTROLS
}
