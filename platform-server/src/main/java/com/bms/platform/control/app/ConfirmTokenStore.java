package com.bms.platform.control.app;

import java.time.Duration;
import java.util.Optional;

/**
 * 二次确认令牌存储（Redis，60 秒有效、一次性使用）。
 */
public interface ConfirmTokenStore {

    /** 生成并保存令牌，返回令牌字符串。 */
    String issue(ConfirmTokenPayload payload, Duration ttl);

    /** 取出并删除（一次性）；不存在、已过期或格式错误时返回空。 */
    Optional<ConfirmTokenPayload> consume(String token);
}
