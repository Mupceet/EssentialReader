package io.legado.app.eink.feature.bookshelf

import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.BookshelfStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 方向间列数同步（面板提交的双键落库）：显示恒为当前方向的字面档位
 * （加减步进直接作用于当前方向键，无档位空洞）；[syncedColumnsFor] 以
 * 当前形态格宽为锚逆解另一方向档位、钳制进消费域
 * [BookshelfStyle.GRID_COLUMNS_RANGE]。参考口径（m=16）：
 * 格宽 = (视口宽 − 16 × (列数+1)) / 列数；
 * 逆解 n = (另一方向视口宽 − 16) / (锚点格宽 + 16)。
 */
class BookshelfGridColumnsSyncTest {

    @Test
    fun `竖屏档位同步横屏列数`() {
        // 竖屏 360dp：3 列格宽 98.67dp → 横屏 640dp 逆解 5.44 → 5；
        // 4 列格宽 70dp → 624/86 = 7.26 → 7；5 列格宽 52.8dp → 9.07 → 钳 8
        assertEquals(5, syncedColumnsFor(360.dp, 3, 640.dp))
        assertEquals(7, syncedColumnsFor(360.dp, 4, 640.dp))
        assertEquals(8, syncedColumnsFor(360.dp, 5, 640.dp))
    }

    @Test
    fun `横屏档位同步竖屏列数`() {
        // 横屏 640dp：5 列格宽 108.8dp → 竖屏 360dp 逆解 2.76 → 钳 3；
        // 7 列格宽 73.14dp → 344/89.14 = 3.86 → 4；8 列格宽 62dp → 4.41 → 4
        assertEquals(3, syncedColumnsFor(640.dp, 5, 360.dp))
        assertEquals(4, syncedColumnsFor(640.dp, 7, 360.dp))
        assertEquals(4, syncedColumnsFor(640.dp, 8, 360.dp))
    }

    @Test
    fun `域钳制`() {
        // 超宽视口 → 上限；极窄视口 → 下限
        assertEquals(8, syncedColumnsFor(360.dp, 3, 2000.dp))
        assertEquals(3, syncedColumnsFor(360.dp, 3, 100.dp))
    }

    @Test
    fun `视口宽非法回退当前档位`() {
        // Configuration 未就绪（<= 0）时不产垃圾值，另一方向键保持当前档位
        assertEquals(3, syncedColumnsFor(0.dp, 3, 640.dp))
        assertEquals(3, syncedColumnsFor(360.dp, 3, 0.dp))
    }

    @Test
    fun `同步后另一方向格宽最接近锚点`() {
        val anchor = bookshelfGridCellWidth(360.dp, 3)
        val columns = syncedColumnsFor(360.dp, 3, 640.dp)
        val width = bookshelfGridCellWidth(640.dp, columns)
        val adjacent = bookshelfGridCellWidth(640.dp, columns + 1)
        val betterGap = kotlin.math.abs((width - anchor).value)
        val worseGap = kotlin.math.abs((adjacent - anchor).value)
        assertTrue(betterGap <= worseGap)
    }
}
