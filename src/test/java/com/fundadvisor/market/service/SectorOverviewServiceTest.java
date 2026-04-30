package com.fundadvisor.market.service;

import com.fundadvisor.market.dto.DailyValuePoint;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SectorOverviewServiceTest {

    @Test
    void testAllRising() {
        List<DailyValuePoint> series = Arrays.asList(
                point("2026-04-22", 100.0),
                point("2026-04-23", 101.0),
                point("2026-04-24", 102.0),
                point("2026-04-25", 103.0)
        );
        assertEquals(3, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    @Test
    void testDipInMiddle() {
        List<DailyValuePoint> series = Arrays.asList(
                point("2026-04-22", 100.0),
                point("2026-04-23", 101.0),
                point("2026-04-24", 99.0),   // dip
                point("2026-04-25", 100.0),
                point("2026-04-28", 101.0)
        );
        assertEquals(2, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    @Test
    void testSinglePoint() {
        List<DailyValuePoint> series = Arrays.asList(point("2026-04-25", 100.0));
        assertEquals(0, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    @Test
    void testEmpty() {
        assertEquals(0, SectorOverviewService.computeConsecutiveRiseDays(new ArrayList<>()));
    }

    @Test
    void testNull() {
        assertEquals(0, SectorOverviewService.computeConsecutiveRiseDays(null));
    }

    @Test
    void testFlat() {
        List<DailyValuePoint> series = Arrays.asList(
                point("2026-04-22", 100.0),
                point("2026-04-23", 100.0),
                point("2026-04-24", 100.0)
        );
        assertEquals(0, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    @Test
    void testLastDayNotRise() {
        List<DailyValuePoint> series = Arrays.asList(
                point("2026-04-22", 100.0),
                point("2026-04-23", 101.0),
                point("2026-04-24", 102.0),
                point("2026-04-25", 101.0)  // last day dropped
        );
        assertEquals(0, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    @Test
    void testUnsortedInput() {
        List<DailyValuePoint> series = Arrays.asList(
                point("2026-04-25", 103.0),
                point("2026-04-22", 100.0),
                point("2026-04-24", 102.0),
                point("2026-04-23", 101.0)
        );
        assertEquals(3, SectorOverviewService.computeConsecutiveRiseDays(series));
    }

    private static DailyValuePoint point(String date, double value) {
        return new DailyValuePoint(LocalDate.parse(date), value);
    }
}
