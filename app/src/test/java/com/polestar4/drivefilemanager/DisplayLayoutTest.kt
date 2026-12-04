package com.polestar4.drivefilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayLayoutTest {
    @Test fun windowMetricsWidthUsesCurrentDensity() {
        assertEquals(1200, DisplayLayout.widthDp(1920, 1.6f, 0))
    }

    @Test fun missingMetricsUseConfigurationWidth() {
        assertEquals(720, DisplayLayout.widthDp(0, 1f, 720))
        assertEquals(720, DisplayLayout.widthDp(1080, 0f, 720))
    }

    @Test fun narrowWindowsDoNotUseWideLayout() {
        assertTrue(DisplayLayout.isWideLayout(true, 700))
        assertFalse(DisplayLayout.isWideLayout(true, 699))
        assertFalse(DisplayLayout.isWideLayout(false, 1200))
    }

    @Test fun automotiveFeatureKeepsVehicleTouchLayout() {
        assertTrue(DisplayLayout.isVehicleLayout(true, false, 400))
        assertFalse(DisplayLayout.isVehicleLayout(false, false, 800))
        assertTrue(DisplayLayout.isVehicleLayout(false, true, 600))
    }

    @Test fun vehicleTypographyGrowsWithFhdWindowWidth() {
        assertEquals(1f, DisplayLayout.vehicleTextScale(1600), 0.001f)
        assertEquals(1.2f, DisplayLayout.vehicleTextScale(1920), 0.001f)
        assertEquals(1f, DisplayLayout.vehicleTextScale(0), 0.001f)
    }

    @Test fun calendarDayAndCountsScaleFromMeasuredCellBounds() {
        val fhd = CalendarCellLayout.typography(136, 92, 1.43f)
        val sixWeeks = CalendarCellLayout.typography(136, 76, 1.43f)
        val fewerCounts = CalendarCellLayout.typography(136, 92, 1.43f)
        assertTrue(fhd.daySp > fhd.summarySp)
        assertTrue(fhd.summarySp > 0f)
        assertTrue(sixWeeks.summarySp < fhd.summarySp)
        assertEquals(fhd.summarySp, fewerCounts.summarySp, 0.001f)
        assertTrue(fitsFiveCalendarLines(fhd, 92))
        assertTrue(fitsFiveCalendarLines(sixWeeks, 76))
    }

    @Test fun emptyCalendarCategoryRowDoesNotDivideByZero() {
        assertTrue(CalendarCellLayout.textSlotWidths(120, emptyList()).isEmpty())
    }

    @Test fun calendarCategoryLabelsGetWidthByLabelLength() {
        val widths = CalendarCellLayout.textSlotWidths(120, listOf(6, 4))
        assertEquals(120, widths.sum())
        assertTrue(widths[0] > widths[1])
    }

    @Test fun categoryLabelsKeepFullCellWidthAndReserveSpaceBelowDate() {
        val typicalDay = CalendarCellLayout.typography(145, 91, 1.43f)
        val sixRowMonth = CalendarCellLayout.typography(145, 76, 1.43f)

        assertTrue(typicalDay.afterDayGapPx > 0)
        assertTrue(typicalDay.summarySp >= 8f)
        assertTrue(sixRowMonth.summarySp >= 6f)
        assertTrue(typicalDay.summarySp <= 18f)
        assertTrue(fitsFiveCalendarLines(typicalDay, 91))
        assertTrue(fitsFiveCalendarLines(sixRowMonth, 76))
    }

    @Test fun calendarKeepsDayAndSummaryRowsAlignedAcrossDifferentCounts() {
        val empty = CalendarCellLayout.typography(145, 90, 1.43f)
        val full = CalendarCellLayout.typography(145, 90, 1.43f)
        assertEquals(full.daySp, empty.daySp, 0.001f)
        assertEquals(full.summarySp, empty.summarySp, 0.001f)
        assertEquals(full.dayRowHeightPx, empty.dayRowHeightPx)
        assertEquals(full.summaryRowHeightPx, empty.summaryRowHeightPx)
    }

    private fun fitsFiveCalendarLines(layout: CalendarCellTypography, heightPx: Int): Boolean =
        layout.topInsetPx + layout.dayRowHeightPx + layout.afterDayGapPx +
            4 * layout.summaryRowHeightPx + 3 * layout.summaryGapPx + layout.bottomInsetPx <= heightPx
}
