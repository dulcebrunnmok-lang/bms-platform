package com.bms.platform.control.app.view;

import com.bms.platform.control.domain.ControlLevel;
import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.domain.ControlValidation;
import com.bms.platform.control.domain.WritePolicy;
import com.bms.platform.asset.api.ControlPointRef;

/**
 * 校验结果与后续下发需要的上下文。
 *
 * @param validation   校验流水线结果
 * @param point        点位信息；点位不存在时为空
 * @param settings     项目控制设置
 * @param policy       写策略
 * @param lockHeld     本次请求是否已持有点位锁（执行模式下加锁成功）
 */
public record ValidationOutcome(
        ControlValidation validation,
        ControlPointRef point,
        ControlSettings settings,
        WritePolicy policy,
        boolean lockHeld) {

    public ControlLevel level() {
        return validation.level();
    }
}
