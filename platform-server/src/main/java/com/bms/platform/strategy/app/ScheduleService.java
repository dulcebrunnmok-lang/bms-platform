package com.bms.platform.strategy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.domain.ScheduleCalculator;
import com.bms.platform.strategy.domain.SchedulePlan;
import com.bms.platform.strategy.infra.entity.ScheduleEntity;
import com.bms.platform.strategy.infra.mapper.ScheduleMapper;
import com.bms.platform.strategy.web.dto.StrategyDtos.ActionInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExceptionInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.OccurrenceResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.ScheduleRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.ScheduleResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.SlotInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日程（M09）：周计划 + 例外日 + 节假日日历。
 */
@Service
public class ScheduleService {

    private static final int PREVIEW_DAYS = 7;

    private final ScheduleMapper scheduleMapper;

    private final CalendarService calendarService;

    private final ProjectLookup projectLookup;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    private final ObjectMapper objectMapper;

    public ScheduleService(ScheduleMapper scheduleMapper, CalendarService calendarService,
            ProjectLookup projectLookup, SnowflakeIdGenerator idGenerator, AuditTrail auditTrail,
            ObjectMapper objectMapper) {
        this.scheduleMapper = scheduleMapper;
        this.calendarService = calendarService;
        this.projectLookup = projectLookup;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
        this.objectMapper = objectMapper;
    }

    public PageResult<ScheduleResponse> list(long projectId, int page, int size) {
        Page<ScheduleEntity> result = scheduleMapper.selectPage(new Page<>(page, size),
                new QueryWrapper<ScheduleEntity>()
                        .eq("project_id", projectId)
                        .eq("deleted", false)
                        .orderByAsc("id"));
        List<ScheduleResponse> items = new ArrayList<>(result.getRecords().size());
        for (ScheduleEntity entity : result.getRecords()) {
            items.add(toResponse(entity));
        }
        return new PageResult<>(items, result.getTotal(), page, size);
    }

    public ScheduleEntity require(long projectId, long id) {
        ScheduleEntity entity = scheduleMapper.selectOne(new QueryWrapper<ScheduleEntity>()
                .eq("id", id)
                .eq("project_id", projectId)
                .eq("deleted", false));
        if (entity == null) {
            throw new BizException(StrategyErrorCode.SCHEDULE_NOT_FOUND, "日程不存在");
        }
        return entity;
    }

    public ScheduleResponse get(long projectId, long id) {
        return toResponse(require(projectId, id));
    }

    @Transactional
    public ScheduleResponse create(long projectId, long userId, ScheduleRequest request) {
        validateCalendar(projectId, request.calendarId());
        ScheduleEntity entity = new ScheduleEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        apply(entity, request);
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.createdAt = OffsetDateTime.now();
        entity.updatedAt = entity.createdAt;
        entity.version = 0;
        entity.deleted = false;
        scheduleMapper.insert(entity);
        auditTrail.record("strategy:schedule:create", "schedule/" + entity.id,
                Map.of("name", entity.name));
        return toResponse(entity);
    }

    @Transactional
    public ScheduleResponse update(long projectId, long userId, long id, ScheduleRequest request) {
        ScheduleEntity entity = require(projectId, id);
        if (request.version() != null && !request.version().equals(entity.version)) {
            throw new BizException(StrategyErrorCode.SCHEDULE_INVALID, "日程已被他人修改，请刷新后重试");
        }
        validateCalendar(projectId, request.calendarId());
        apply(entity, request);
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        scheduleMapper.updateById(entity);
        auditTrail.record("strategy:schedule:update", "schedule/" + id, Map.of("name", entity.name));
        return toResponse(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        ScheduleEntity entity = require(projectId, id);
        entity.deleted = true;
        entity.enabled = false;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        scheduleMapper.updateById(entity);
        auditTrail.record("strategy:schedule:delete", "schedule/" + id, Map.of());
    }

    /** 预览未来 7 天（含 from）：例外日优先于节假日，节假日时段标记 skipped。 */
    public List<OccurrenceResponse> preview(long projectId, long id, LocalDate from) {
        ScheduleEntity entity = require(projectId, id);
        SchedulePlan plan = plan(entity);
        ZoneId zone = projectLookup.timezone(projectId);
        LocalDate start = from == null ? LocalDate.now(zone) : from;
        List<OccurrenceResponse> result = new ArrayList<>();
        for (SchedulePlan.Occurrence occurrence : ScheduleCalculator.occurrences(plan, start,
                PREVIEW_DAYS, zone, holidays(projectId, plan))) {
            result.add(new OccurrenceResponse(occurrence.scheduleId(), occurrence.at(),
                    toActionInputs(occurrence.actions()), occurrence.skipped()));
        }
        return result;
    }

    /** 日程实体 → 可计算的执行计划。 */
    public SchedulePlan plan(ScheduleEntity entity) {
        List<SchedulePlan.Slot> slots = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(entity.slots)) {
            Object daysRaw = row.get("daysOfWeek");
            List<Integer> days = new ArrayList<>();
            if (daysRaw instanceof List<?> list) {
                for (Object day : list) {
                    if (day instanceof Number number) {
                        days.add(number.intValue());
                    }
                }
            }
            Object time = row.get("time");
            if (time == null) {
                continue;
            }
            slots.add(new SchedulePlan.Slot(days, LocalTime.parse(time.toString()),
                    actions(row.get("actions"))));
        }
        List<SchedulePlan.ExceptionDay> exceptions = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(entity.exceptions)) {
            Object date = row.get("date");
            if (date == null) {
                continue;
            }
            exceptions.add(new SchedulePlan.ExceptionDay(LocalDate.parse(date.toString()),
                    Boolean.TRUE.equals(row.get("skip")), actions(row.get("actions"))));
        }
        return new SchedulePlan(entity.id, Boolean.TRUE.equals(entity.enabled), entity.calendarId,
                slots, exceptions);
    }

    /** 日程引用的节假日集合；未引用日历时为空。 */
    public Set<LocalDate> holidays(long projectId, SchedulePlan plan) {
        if (plan.calendarId() == null) {
            return Set.of();
        }
        return new HashSet<>(calendarService.holidayDates(
                calendarService.require(projectId, plan.calendarId())));
    }

    public List<ScheduleEntity> enabledSchedules(long projectId) {
        return scheduleMapper.selectList(new QueryWrapper<ScheduleEntity>()
                .eq("project_id", projectId)
                .eq("enabled", true)
                .eq("deleted", false));
    }

    @Transactional
    public void disable(ScheduleEntity schedule, long actorId, String message) {
        schedule.enabled = false;
        schedule.updatedBy = actorId;
        schedule.updatedAt = OffsetDateTime.now();
        schedule.version = schedule.version + 1;
        scheduleMapper.updateById(schedule);
        auditTrail.record("strategy:schedule:disable", "schedule/" + schedule.id,
                Map.of("reason", "creator-inactive"));
    }

    private void apply(ScheduleEntity entity, ScheduleRequest request) {
        entity.name = request.name().trim();
        entity.calendarId = request.calendarId();
        entity.enabled = request.enabled() == null || request.enabled();
        entity.slots = StrategyJson.json(StrategyNormalizer.slots(request.slots()), objectMapper);
        entity.exceptions = StrategyJson.json(StrategyNormalizer.exceptions(request.exceptions()),
                objectMapper);
    }

    private void validateCalendar(long projectId, Long calendarId) {
        if (calendarId != null) {
            calendarService.require(projectId, calendarId);
        }
    }

    private static List<SchedulePlan.Action> actions(Object raw) {
        List<SchedulePlan.Action> result = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(raw)) {
            Object pointId = row.get("pointId");
            if (pointId instanceof Number number) {
                result.add(new SchedulePlan.Action(number.longValue(), row.get("value")));
            }
        }
        return result;
    }

    private static List<ActionInput> toActionInputs(List<SchedulePlan.Action> actions) {
        List<ActionInput> result = new ArrayList<>(actions.size());
        for (SchedulePlan.Action action : actions) {
            result.add(new ActionInput(action.pointId(), action.value()));
        }
        return result;
    }

    private ScheduleResponse toResponse(ScheduleEntity entity) {
        SchedulePlan plan = plan(entity);
        List<SlotInput> slots = new ArrayList<>();
        for (SchedulePlan.Slot slot : plan.slots()) {
            slots.add(new SlotInput(slot.daysOfWeek(),
                    slot.time().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                    toActionInputs(slot.actions())));
        }
        List<ExceptionInput> exceptions = new ArrayList<>();
        for (SchedulePlan.ExceptionDay exception : plan.exceptions()) {
            exceptions.add(new ExceptionInput(exception.date(), exception.skip(),
                    toActionInputs(exception.actions())));
        }
        return new ScheduleResponse(entity.id, entity.name, entity.calendarId,
                Boolean.TRUE.equals(entity.enabled), slots, exceptions, entity.createdBy,
                entity.version);
    }
}
