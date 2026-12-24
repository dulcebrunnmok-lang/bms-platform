package com.bms.platform.control.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.control.domain.CommandStatus;
import com.bms.platform.control.infra.entity.ControlCommandEntity;
import com.bms.platform.control.infra.mapper.ControlCommandMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 指令超时处理（control-safety.md 第 5 节）：
 * 超过 {@code expireAt + 回读超时时间} 仍无最终回执的指令进入 TIMEOUT，并释放点位锁。
 *
 * <p>TIMEOUT 表示执行结果未知，前端必须提示用户检查现场状态。
 */
@Service
public class CommandTimeoutService {

    private static final Logger log = LoggerFactory.getLogger(CommandTimeoutService.class);

    private final ControlCommandMapper commandMapper;

    private final CommandLock commandLock;

    private final CommandStatusNotifier statusNotifier;

    public CommandTimeoutService(ControlCommandMapper commandMapper, CommandLock commandLock,
            CommandStatusNotifier statusNotifier) {
        this.commandMapper = commandMapper;
        this.commandLock = commandLock;
        this.statusNotifier = statusNotifier;
    }

    /** 定时扫描；跨项目查询，使用 {@link TenantIgnore} 并显式按状态过滤。 */
    @Scheduled(fixedDelayString = "${bms.control.timeout-scan-interval-ms:5000}")
    public void scan() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<ControlCommandEntity> timedOut = TenantIgnore.call(() -> commandMapper.selectTimedOut(now));
        for (ControlCommandEntity command : timedOut) {
            TenantIgnore.run(() -> markTimeout(command, now));
        }
    }

    private void markTimeout(ControlCommandEntity command, OffsetDateTime now) {
        int updated = commandMapper.update(null, Wrappers.lambdaUpdate(ControlCommandEntity.class)
                .eq(ControlCommandEntity::getId, command.getId())
                .in(ControlCommandEntity::getStatus, CommandStatus.PENDING, CommandStatus.SENT)
                .set(ControlCommandEntity::getStatus, CommandStatus.TIMEOUT)
                .set(ControlCommandEntity::getUpdatedAt, now));
        if (updated == 0) {
            return;
        }
        try {
            commandLock.unlock(command.getProjectId(), command.getPointId(), command.getId());
        } catch (RuntimeException ex) {
            // 锁本身有 60 秒过期时间兜底；Redis 故障不应阻塞超时状态落库
            log.warn("释放超时指令的点位锁失败 cmdId={}", command.getId(), ex);
        }
        ControlCommandEntity latest = commandMapper.selectById(command.getId());
        if (latest != null) {
            statusNotifier.notify(latest.getRequestedBy(), CommandViewMapper.toView(latest));
        }
    }
}
