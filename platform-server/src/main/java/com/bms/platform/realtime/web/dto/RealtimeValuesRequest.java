package com.bms.platform.realtime.web.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 批量读取实时值（realtime.yaml 的 RealtimeValuesRequest）：最多 2000 个点位。
 */
public record RealtimeValuesRequest(
        @NotEmpty @Size(max = 2000) List<String> pointIds) {
}
