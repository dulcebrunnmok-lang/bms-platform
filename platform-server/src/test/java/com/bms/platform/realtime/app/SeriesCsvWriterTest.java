package com.bms.platform.realtime.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.realtime.app.view.PointSeriesView;
import com.bms.platform.realtime.app.view.SeriesPointView;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 导出 CSV 的列与转义（POST /ts/export）。
 */
class SeriesCsvWriterTest {

    @Test
    void write_shouldEmitHeaderAndRowsInSeriesOrder() {
        TimeSeriesResultView result = new TimeSeriesResultView("15m", List.of(
                new PointSeriesView(100001L, "degC",
                        List.of(new SeriesPointView(1735689600000L, 23.4D, 0),
                                new SeriesPointView(1735690500000L, 23.8D, 0))),
                new PointSeriesView(100002L, null, List.of(new SeriesPointView(1735689600000L, 1.0D, 0)))));

        String csv = SeriesCsvWriter.write(result);

        assertThat(csv.lines().toList()).containsExactly(
                "pointId,unit,ts,value,quality",
                "100001,degC,1735689600000,23.4,0",
                "100001,degC,1735690500000,23.8,0",
                "100002,,1735689600000,1.0,0");
    }

    @Test
    void write_shouldQuoteUnitWithSeparators() {
        TimeSeriesResultView result = new TimeSeriesResultView("RAW", List.of(
                new PointSeriesView(1L, "m3/h,\"nominal\"",
                        List.of(new SeriesPointView(1000L, 2.5D, 8)))));

        assertThat(SeriesCsvWriter.write(result)).contains("1,\"m3/h,\"\"nominal\"\"\",1000,2.5,8");
    }
}
