package com.bms.ingest.domain;

/** 上行主题类型（mqtt-protocol.md 第 2 节）：M04 只消费 data 与 status。 */
public enum MessageKind {
    DATA,
    STATUS
}
