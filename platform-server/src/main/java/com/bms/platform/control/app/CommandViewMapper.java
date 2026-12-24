package com.bms.platform.control.app;

import com.bms.platform.control.app.view.CommandView;
import com.bms.platform.control.infra.entity.ControlCommandEntity;
import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * 指令实体 → 视图（web 与推送共用）。
 */
public final class CommandViewMapper {

    private CommandViewMapper() {
    }

    public static CommandView toView(ControlCommandEntity entity) {
        return new CommandView(
                entity.getId(),
                entity.getPointId(),
                entity.getEquipId(),
                entity.getTargetValue(),
                entity.getSource() == null ? null : entity.getSource().name(),
                entity.getRequestedBy() == null ? 0L : entity.getRequestedBy(),
                entity.getStatus() == null ? null : entity.getStatus().name(),
                entity.getRejectReason(),
                toInstant(entity.getSentAt()),
                toInstant(entity.getAckedAt()),
                entity.getReadbackValue(),
                toInstant(entity.getExpireAt()),
                entity.getTraceId(),
                entity.getReason());
    }

    private static Instant toInstant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
