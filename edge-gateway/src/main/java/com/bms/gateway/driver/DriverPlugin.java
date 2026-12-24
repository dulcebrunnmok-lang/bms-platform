package com.bms.gateway.driver;

import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import java.util.List;

/**
 * 驱动插件接口（dev-conventions 3.4：驱动必须实现该接口，平台核心不依赖具体协议）。
 *
 * <p>一个驱动实例对应平台配置中的一条通道；{@link #poll()} 返回本轮采集到的全部点位采样，
 * 通讯失败时返回 {@code quality=COMM_FAIL} 且 {@code value=null} 的采样。
 */
public interface DriverPlugin extends AutoCloseable {

    /** 按通道配置建立连接并加载点位（配置切换时先创建新实例，再替换旧实例）。 */
    void open(GatewayConfig.ChannelConfig channel, List<GatewayConfig.FieldDeviceConfig> devices,
            List<GatewayConfig.PointConfig> points);

    /** 执行一轮采集。 */
    List<PointSample> poll();

    /** 写入点位（T31 网关端控制执行使用）。 */
    void write(GatewayConfig.PointConfig point, Object value, Integer priority);

    /** 单点读取（T31 回读确认使用），不经过采集节流。 */
    Object read(GatewayConfig.PointConfig point);

    /** 释放控制（BACnet 在相同优先级写入 NULL；Modbus 抛 {@link UnsupportedOperationException}）。 */
    void release(GatewayConfig.PointConfig point, Integer priority);

    /** 通道健康状态（心跳上报使用）。 */
    ChannelHealth health();

    @Override
    void close();
}
