package com.bms.platform.alarm.web;

import com.bms.platform.alarm.app.RuleUpsertCommand;
import com.bms.platform.alarm.app.ShelfUpsertCommand;
import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.app.view.AlarmRuleView;
import com.bms.platform.alarm.app.view.AlarmShelfView;
import com.bms.platform.alarm.app.view.RulePreviewView;
import com.bms.platform.alarm.domain.AlarmRuleType;
import com.bms.platform.alarm.web.dto.AlarmDtos;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.PageResult;
import java.util.List;

/**
 * 告警模块的 web ↔ app 映射：ID 一律以字符串传输（api-design.md 1）。
 */
final class AlarmWebMapper {

    private AlarmWebMapper() {
    }

    static RuleUpsertCommand toCommand(AlarmDtos.RuleUpsertRequest request) {
        return new RuleUpsertCommand(request.name(), request.scopeKind(),
                AlarmIds.parseNullable(request.pointId(), "pointId"), request.selector(),
                parseRuleType(request.ruleType()), request.params(), request.level(),
                AlarmIds.parseNullable(request.notifyPolicyId(), "notifyPolicyId"),
                request.enabled() == null || request.enabled(), request.version());
    }

    static ShelfUpsertCommand toCommand(AlarmDtos.ShelfUpsertRequest request) {
        return new ShelfUpsertCommand(parseIds(request.pointIds(), "pointIds"),
                parseIds(request.equipIds(), "equipIds"), request.reason(), request.beginsAt(),
                request.endsAt());
    }

    static AlarmDtos.RuleResponse toResponse(AlarmRuleView view) {
        return new AlarmDtos.RuleResponse(text(view.id()), text(view.projectId()), view.name(),
                view.scopeKind(), text(view.pointId()), view.selector(),
                view.ruleType() == null ? null : view.ruleType().name(), view.params(), view.level(),
                text(view.notifyPolicyId()), view.enabled(), view.matchedPointCount(), view.version(),
                view.createdAt(), view.updatedAt());
    }

    static AlarmDtos.RulePage toPage(PageResult<AlarmRuleView> page) {
        List<AlarmDtos.RuleResponse> items = page.items().stream().map(AlarmWebMapper::toResponse).toList();
        return new AlarmDtos.RulePage(items, page.total(), page.page(), page.size());
    }

    static AlarmDtos.RulePreviewResponse toResponse(RulePreviewView view) {
        List<AlarmDtos.MatchedPoint> points = view.points().stream()
                .map(point -> new AlarmDtos.MatchedPoint(text(point.pointId()), point.code(),
                        point.semanticKey(), text(point.equipId())))
                .toList();
        return new AlarmDtos.RulePreviewResponse(text(view.ruleId()), view.matchedCount(), points);
    }

    static AlarmDtos.AlarmEventResponse toResponse(AlarmEventView view) {
        return new AlarmDtos.AlarmEventResponse(text(view.id()), text(view.projectId()),
                text(view.ruleId()), text(view.pointId()), text(view.equipId()), text(view.gatewayId()),
                view.level(), view.status() == null ? null : view.status().name(), view.triggerValue(),
                view.triggeredAt(), view.clearedAt(), view.ackedAt(), text(view.ackedBy()),
                view.closedAt(), text(view.suppressedBy()), view.occurrenceCount(), view.source(),
                view.note(), view.ackNote(), view.ruleName(), view.pointName());
    }

    static AlarmDtos.ShelfResponse toResponse(AlarmShelfView view) {
        return new AlarmDtos.ShelfResponse(text(view.id()), text(view.projectId()),
                view.pointIds().stream().map(AlarmWebMapper::text).toList(),
                view.equipIds().stream().map(AlarmWebMapper::text).toList(), view.reason(),
                view.beginsAt(), view.endsAt(), text(view.createdBy()), view.createdAt());
    }

    private static AlarmRuleType parseRuleType(String raw) {
        try {
            return AlarmRuleType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw BizException.invalidArgument("ruleType 只能是 HIGH/LOW/STATE/COMM/ROC");
        }
    }

    private static List<Long> parseIds(List<String> raw, String field) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream().map(id -> AlarmIds.require(id, field)).toList();
    }

    private static String text(Long value) {
        return value == null ? null : value.toString();
    }

    private static String text(long value) {
        return Long.toString(value);
    }
}
