package com.bms.platform.report.app;

import com.bms.platform.report.api.ReportErrorCode;
import com.bms.platform.shared.error.BizException;
import java.time.LocalDate;
import java.time.YearMonth;

/** 报表类型：决定数据来源、能耗粒度与默认周期。 */
public enum ReportKind {

    ENERGY_DAILY("能耗日报", "DAY"),
    ENERGY_MONTHLY("能耗月报", "MONTH"),
    ENERGY_YEARLY("能耗年报", "YEAR"),
    ALARM_STAT("告警统计", null),
    RUNTIME_DURATION("运行时长", null);

    private final String label;

    private final String granularity;

    ReportKind(String label, String granularity) {
        this.label = label;
        this.granularity = granularity;
    }

    public String label() {
        return label;
    }

    public String granularity() {
        return granularity;
    }

    public boolean energy() {
        return granularity != null;
    }

    public static ReportKind parse(String raw) {
        try {
            return valueOf(raw);
        } catch (RuntimeException ex) {
            throw new BizException(ReportErrorCode.TEMPLATE_INVALID, "不支持的报表类型：" + raw);
        }
    }

    /** 定时生成使用的上一个完整周期。 */
    public Period previousPeriod(LocalDate today) {
        return switch (this) {
            case ENERGY_DAILY, ALARM_STAT, RUNTIME_DURATION -> new Period(today.minusDays(1), today.minusDays(1));
            case ENERGY_MONTHLY -> {
                YearMonth month = YearMonth.from(today).minusMonths(1);
                yield new Period(month.atDay(1), month.atEndOfMonth());
            }
            case ENERGY_YEARLY -> {
                int year = today.getYear() - 1;
                yield new Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
            }
        };
    }

    public record Period(LocalDate from, LocalDate to) {
    }
}
