package com.bms.platform.realtime.app;

import com.bms.platform.realtime.app.view.PointSeriesView;
import com.bms.platform.realtime.app.view.SeriesPointView;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;

/**
 * 历史数据 CSV 格式（POST /ts/export）。
 *
 * <p>列：{@code pointId,unit,ts,value,quality}，ts 为 Unix 毫秒；曲线按点位、点位内按时间升序。
 */
public final class SeriesCsvWriter {

    private static final String HEADER = "pointId,unit,ts,value,quality";

    private SeriesCsvWriter() {
    }

    public static String write(TimeSeriesResultView result) {
        StringBuilder out = new StringBuilder(Math.max(256, result.totalPoints() * 32));
        out.append(HEADER).append('\n');
        for (PointSeriesView series : result.series()) {
            for (SeriesPointView point : series.data()) {
                out.append(series.pointId()).append(',')
                        .append(escape(series.unit())).append(',')
                        .append(point.tsMillis()).append(',')
                        .append(point.value()).append(',')
                        .append(point.quality()).append('\n');
            }
        }
        return out.toString();
    }

    /** RFC 4180：含逗号、引号、换行时用双引号包裹，内部引号翻倍。 */
    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0 && value.indexOf('\n') < 0
                && value.indexOf('\r') < 0) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
