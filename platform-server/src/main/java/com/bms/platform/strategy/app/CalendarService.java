package com.bms.platform.strategy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.infra.entity.CalendarEntity;
import com.bms.platform.strategy.infra.entity.ScheduleEntity;
import com.bms.platform.strategy.infra.mapper.CalendarMapper;
import com.bms.platform.strategy.infra.mapper.ScheduleMapper;
import com.bms.platform.strategy.web.dto.StrategyDtos.CalendarRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.CalendarResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.HolidayInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 节假日日历（M09）：日程引用日历后，节假日当天的时段按“跳过”处理。
 */
@Service
public class CalendarService {

    private final CalendarMapper calendarMapper;

    private final ScheduleMapper scheduleMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    private final ObjectMapper objectMapper;

    public CalendarService(CalendarMapper calendarMapper, ScheduleMapper scheduleMapper,
            SnowflakeIdGenerator idGenerator, AuditTrail auditTrail, ObjectMapper objectMapper) {
        this.calendarMapper = calendarMapper;
        this.scheduleMapper = scheduleMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
        this.objectMapper = objectMapper;
    }

    public List<CalendarResponse> list(long projectId) {
        List<CalendarEntity> entities = calendarMapper.selectList(new QueryWrapper<CalendarEntity>()
                .eq("project_id", projectId)
                .eq("deleted", false)
                .orderByAsc("id"));
        List<CalendarResponse> result = new ArrayList<>(entities.size());
        for (CalendarEntity entity : entities) {
            result.add(toView(entity));
        }
        return result;
    }

    public CalendarEntity require(long projectId, long id) {
        CalendarEntity entity = calendarMapper.selectOne(new QueryWrapper<CalendarEntity>()
                .eq("id", id)
                .eq("project_id", projectId)
                .eq("deleted", false));
        if (entity == null) {
            throw new BizException(StrategyErrorCode.CALENDAR_NOT_FOUND, "节假日日历不存在");
        }
        return entity;
    }

    @Transactional
    public CalendarResponse create(long projectId, long userId, CalendarRequest request) {
        CalendarEntity entity = new CalendarEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.name = request.name().trim();
        entity.holidays = StrategyJson.json(StrategyNormalizer.holidays(request.holidays()), objectMapper);
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.createdAt = OffsetDateTime.now();
        entity.updatedAt = entity.createdAt;
        entity.version = 0;
        entity.deleted = false;
        calendarMapper.insert(entity);
        auditTrail.record("strategy:calendar:create", "calendar/" + entity.id,
                Map.of("name", entity.name));
        return toView(entity);
    }

    @Transactional
    public CalendarResponse update(long projectId, long userId, long id, CalendarRequest request) {
        CalendarEntity entity = require(projectId, id);
        checkVersion(entity.version, request.version());
        entity.name = request.name().trim();
        entity.holidays = StrategyJson.json(StrategyNormalizer.holidays(request.holidays()), objectMapper);
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        calendarMapper.updateById(entity);
        auditTrail.record("strategy:calendar:update", "calendar/" + id, Map.of("name", entity.name));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        CalendarEntity entity = require(projectId, id);
        Long references = scheduleMapper.selectCount(new QueryWrapper<ScheduleEntity>()
                .eq("project_id", projectId)
                .eq("calendar_id", id)
                .eq("deleted", false));
        if (references != null && references > 0) {
            throw new BizException(StrategyErrorCode.CALENDAR_IN_USE, "节假日日历已被日程引用，不能删除");
        }
        entity.deleted = true;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        calendarMapper.updateById(entity);
        auditTrail.record("strategy:calendar:delete", "calendar/" + id, Map.of());
    }

    /** 日历的节假日集合（用于预览与调度）。 */
    public Set<LocalDate> holidayDates(CalendarEntity entity) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        for (Map<String, Object> row : StrategyJson.maps(entity.holidays)) {
            Object raw = row.get("date");
            if (raw != null) {
                dates.add(LocalDate.parse(raw.toString()));
            }
        }
        return dates;
    }

    private CalendarResponse toView(CalendarEntity entity) {
        List<HolidayInput> holidays = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(entity.holidays)) {
            Object date = row.get("date");
            if (date == null) {
                continue;
            }
            Object name = row.get("name");
            holidays.add(new HolidayInput(LocalDate.parse(date.toString()),
                    name == null ? null : name.toString()));
        }
        return new CalendarResponse(entity.id, entity.name, holidays, entity.createdBy, entity.version);
    }

    private static void checkVersion(Integer current, Integer requested) {
        if (requested != null && !requested.equals(current)) {
            throw new BizException(StrategyErrorCode.CALENDAR_INVALID, "日历已被他人修改，请刷新后重试");
        }
    }
}
