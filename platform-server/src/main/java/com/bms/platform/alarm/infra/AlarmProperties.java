package com.bms.platform.alarm.infra;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 告警引擎配置（application.yml 的 {@code bms.alarm.*}）。
 */
@ConfigurationProperties(prefix = "bms.alarm")
public class AlarmProperties {

    /** 引擎总开关（关闭后停止消费事件与扫描，但仍可查询历史）。 */
    private boolean enabled = true;

    /** 规则（语义选择器）缓存刷新周期。 */
    private Duration ruleRefresh = Duration.ofSeconds(30);

    /** 是否消费 {@code ev:pt:{projectId}} 变化事件。 */
    private boolean consumerEnabled = true;

    /** 事件消费者组：同一组内多节点竞争消费，保证一条事件只处理一次。 */
    private String group = "alarm";

    /** 消费者名称，默认取主机名。 */
    private String nodeId = defaultNodeId();

    private static String defaultNodeId() {
        String host = System.getenv("HOSTNAME");
        return host == null || host.isBlank() ? "alarm-1" : host;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Duration getRuleRefresh() {
        return ruleRefresh;
    }

    public void setRuleRefresh(Duration ruleRefresh) {
        this.ruleRefresh = ruleRefresh;
    }

    public boolean isConsumerEnabled() {
        return consumerEnabled;
    }

    public void setConsumerEnabled(boolean consumerEnabled) {
        this.consumerEnabled = consumerEnabled;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public String getNodeId() {
        return nodeId == null || nodeId.isBlank() ? defaultNodeId() : nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }
}
