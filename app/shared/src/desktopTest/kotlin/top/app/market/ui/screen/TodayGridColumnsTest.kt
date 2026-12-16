package top.app.market.ui.screen

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TodayGridColumnsTest {
    @Test
    fun phonePortraitStaysSingleColumn() {
        assertEquals(GridCells.Fixed(1), todayGridColumns(308.dp))
        assertEquals(GridCells.Fixed(1), todayGridColumns(364.dp))
    }

    @Test
    fun foldableInnerScreenUsesTwoColumns() {
        assertEquals(GridCells.Fixed(2), todayGridColumns(400.dp))
        assertEquals(GridCells.Fixed(2), todayGridColumns(516.dp))
        assertEquals(GridCells.Fixed(2), todayGridColumns(680.dp))
    }

    @Test
    fun wideScreenKeepsAdaptiveColumnCount() {
        assertTrue(todayGridColumns(960.dp) is GridCells.Adaptive)
        assertTrue(todayGridColumns(1050.dp) is GridCells.Adaptive)
        assertTrue(todayGridColumns(1400.dp) is GridCells.Adaptive)
    }
}
