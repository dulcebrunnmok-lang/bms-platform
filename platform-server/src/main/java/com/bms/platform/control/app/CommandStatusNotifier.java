package com.bms.platform.control.app;

import com.bms.platform.control.app.view.CommandView;

/**
 * 控制指令状态推送（api-design.md 5.3：{@code /user/queue/cmd}）。
 *
 * <p>只推送给发起人；前端收到后覆盖本地指令状态。推送失败不影响指令本身的状态流转。
 */
public interface CommandStatusNotifier {

    void notify(long userId, CommandView command);
}
