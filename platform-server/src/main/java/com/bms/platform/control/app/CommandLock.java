package com.bms.platform.control.app;

import java.time.Duration;

/**
 * 同一点位指令互斥锁（Redis {@code lock:cmd:{pointId}}，control-safety.md 第 4、5 节）。
 */
public interface CommandLock {

    /** 是否已有正在执行的指令。 */
    boolean isLocked(long projectId, long pointId);

    /** 尝试加锁；锁值是指令 ID，便于安全释放。 */
    boolean tryLock(long projectId, long pointId, long commandId, Duration ttl);

    /** 释放锁；只有锁值仍为本次指令 ID 时才删除，避免误删后续指令的锁。 */
    void unlock(long projectId, long pointId, long commandId);
}
