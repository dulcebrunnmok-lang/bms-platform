package com.bms.platform.alarm.app;

import com.bms.platform.alarm.app.view.AlarmEventView;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 告警通知文本：企业微信与钉钉机器人共用同一份 Markdown。
 */
final class NotificationTexts {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private NotificationTexts() {
    }

    static String title(NotificationMessage message) {
        return (message.escalated() ? "【告警升级】" : "【告警】") + name(message);
    }

    static String markdown(NotificationMessage message) {
        AlarmEventView event = message.event();
        StringBuilder text = new StringBuilder();
        text.append("### ").append(title(message)).append('\n');
        text.append("> 规则：").append(name(message)).append('\n');
        text.append("> 级别：").append(level(event.level())).append('\n');
        text.append("> 点位：").append(event.pointName() == null ? "-" : event.pointName())
                .append('\n');
        text.append("> 触发值：").append(event.triggerValue() == null ? "-" : event.triggerValue())
                .append('\n');
        text.append("> 时间：").append(time(event)).append('\n');
        text.append("> 策略：").append(message.policyName()).append('\n');
        text.append("> 事件 ID：").append(event.id());
        return text.toString();
    }

    private static String name(NotificationMessage message) {
        String name = message.event().ruleName();
        return name == null || name.isBlank() ? "规则 #" + message.event().ruleId() : name;
    }

    private static String level(int level) {
        return switch (level) {
            case 1 -> "1 紧急";
            case 2 -> "2 重要";
            case 3 -> "3 一般";
            case 4 -> "4 提示";
            default -> String.valueOf(level);
        };
    }

    private static String time(AlarmEventView event) {
        if (event.triggeredAt() == null) {
            return "-";
        }
        return event.triggeredAt().atZoneSameInstant(ZoneId.systemDefault()).format(TIME_FORMAT);
    }
}
