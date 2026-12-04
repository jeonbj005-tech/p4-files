package com.polestar4.drivefilemanager

import kotlin.math.min
import kotlin.math.roundToInt

internal object DisplayLayout {
    fun widthDp(windowWidthPx: Int, density: Float, fallbackWidthDp: Int): Int =
        if (windowWidthPx > 0 && density > 0f) (windowWidthPx / density).toInt() else fallbackWidthDp

    fun isVehicleLayout(automotive: Boolean, landscape: Boolean, widthDp: Int) =
        automotive || (landscape && widthDp >= 600)

    fun isWideLayout(landscape: Boolean, widthDp: Int) = landscape && widthDp >= 700

    fun vehicleTextScale(windowWidthPx: Int): Float =
        if (windowWidthPx <= 0) 1f else (windowWidthPx / 1600f).coerceIn(1f, 1.2f)
}

internal data class CalendarCellTypography(
    val daySp: Float,
    val summarySp: Float,
    val dayRowHeightPx: Int,
    val summaryRowHeightPx: Int,
    val topInsetPx: Int,
    val afterDayGapPx: Int,
    val summaryGapPx: Int,
    val bottomInsetPx: Int
)

internal object CalendarCellLayout {
    fun textSlotWidths(widthPx: Int, weights: List<Int>): List<Int> {
        if (widthPx <= 0 || weights.isEmpty()) return emptyList()
        val safeWeights = weights.map { it.coerceAtLeast(1) }
        val totalWeight = safeWeights.sum()
        var allocated = 0
        return safeWeights.mapIndexed { index, weight ->
            val slotWidth = if (index == safeWeights.lastIndex) {
                widthPx - allocated
            } else {
                (widthPx.toLong() * weight / totalWeight).toInt()
            }
            allocated += slotWidth
            slotWidth
        }
    }

    fun typography(widthPx: Int, heightPx: Int, scaledDensity: Float): CalendarCellTypography {
        val fontScale = scaledDensity.takeIf { it > 0f } ?: 1f
        val widthSp = (widthPx / fontScale).coerceAtLeast(1f)
        // Four detail rows follow the date: video, continuous, emergency, surround.
        val detailRows = 4
        val topInsetPx = (heightPx * 0.012f).roundToInt()
        val afterDayGapPx = (heightPx * 0.012f).roundToInt()
        val bottomInsetPx = (heightPx * 0.008f).roundToInt()
        val summaryGapPx = (heightPx * 0.003f).roundToInt()
        val fixedSpacePx = topInsetPx + afterDayGapPx + bottomInsetPx + summaryGapPx * (detailRows - 1)
        val availablePx = (heightPx - fixedSpacePx).coerceAtLeast(detailRows + 1)
        val dayWeight = 1.7f
        val unitPx = availablePx / (detailRows + dayWeight)
        var dayRowHeightPx = (unitPx * dayWeight).roundToInt().coerceAtLeast(1)
        var summaryRowHeightPx = unitPx.roundToInt().coerceAtLeast(1)
        while (dayRowHeightPx + detailRows * summaryRowHeightPx > availablePx && summaryRowHeightPx > 1) {
            summaryRowHeightPx--
        }
        while (dayRowHeightPx + detailRows * summaryRowHeightPx > availablePx && dayRowHeightPx > 1) {
            dayRowHeightPx--
        }
        val daySp = min(widthSp * 0.6f, dayRowHeightPx / fontScale * 0.9f)
        val summarySp = min(18f, min(widthSp * 0.8f, summaryRowHeightPx / fontScale * 0.9f))
        return CalendarCellTypography(
            daySp, summarySp, dayRowHeightPx, summaryRowHeightPx,
            topInsetPx, afterDayGapPx, summaryGapPx, bottomInsetPx
        )
    }
}
