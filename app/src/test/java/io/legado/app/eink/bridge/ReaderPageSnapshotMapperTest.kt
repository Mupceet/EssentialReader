package io.legado.app.eink.bridge

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.eink.contract.ReaderDecorationRun
import io.legado.app.eink.contract.ReaderPaintSpec
import io.legado.app.eink.contract.ReaderUnderlineGeometry
import io.legado.app.feature.reader.core.layout.ReaderMeasuredBlock
import io.legado.app.feature.reader.core.layout.ReaderMeasuredInlineItem
import io.legado.app.feature.reader.core.layout.ReaderPaginator
import io.legado.app.feature.reader.core.layout.ReaderPaginationConfig
import io.legado.app.feature.reader.core.layout.ReaderTextAlignment
import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageId
import io.legado.app.feature.reader.core.model.ReaderRect
import io.legado.app.feature.reader.core.model.ReaderTextStyle
import io.legado.app.feature.reader.core.model.ReaderUnderline
import io.legado.app.feature.reader.platform.ReaderAndroidPaginationStyle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import splitties.init.injectAsAppCtx

// application = Application::class 与其余 Robolectric 测试一致：不指定的话 Robolectric
// 会从 manifest 取真的 io.legado.app.App，App.onCreate() 要拉 Koin/DB/Cronet，单测里必炸。
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ReaderPageSnapshotMapperTest {

    @Before
    fun setUp() {
        // ReaderTextStyle 等模型不读上下文，但映射链路统一按仓库惯例注入
        // 应用上下文，避免个别路径触碰 splitties appCtx。
        RuntimeEnvironment.getApplication().injectAsAppCtx()
    }

    private val contentSpec = ReaderPaintSpec(
        textSizePx = 40f,
        letterSpacing = 0f,
        typeface = null,
        fontVariationSettings = null,
    )
    // ReaderPaintSpec 非 data class（无 copy），标题规格显式构造
    private val titleSpec = ReaderPaintSpec(
        textSizePx = 40f,
        letterSpacing = 0.1f,
        typeface = null,
        fontVariationSettings = null,
    )

    private val bodyStyle = ReaderTextStyle(colorArgb = 0, fontSizePx = 40f)

    private fun readerPage(elements: List<ReaderElement>, title: String = "章节标题") =
        ReaderPage(
            id = ReaderPageId(chapterIndex = 0, pageIndex = 0),
            chapterTitle = title,
            text = "正文",
            widthPx = 1000,
            heightPx = 1400,
            contentTopPx = 0f,
            contentBottomPx = 1400f,
            elements = elements,
            revision = 1L,
        )

    private fun textElement(
        x: Float,
        top: Float,
        value: String,
        emphasized: Boolean = false,
        baselinePx: Float = top + 40f,
        chapterPosition: Int = 0,
        height: Float = 50f,
        underlineMode: Int = 0,
        highlight: Boolean = false,
        markingId: String? = null,
        underlineWidthPx: Float = 1f,
        underlineOffsetPx: Float = 2f,
        link: String? = null,
    ) = ReaderElement.Text(
        bounds = ReaderRect(x, top, x + 20f, top + height),
        baselinePx = baselinePx,
        value = value,
        style = if (underlineMode != 0 || highlight) {
            bodyStyle.copy(
                // 与真实划线/高亮元素同构：backgroundArgb 非空 ⇔ 高亮；
                // underline.mode 透传（颜色/几何按合理默认，不跨桥）
                backgroundArgb = if (highlight) 0x80FFFFFF.toInt() else null,
                underline = if (underlineMode != 0) {
                    ReaderUnderline(
                        mode = underlineMode,
                        colorArgb = 0xFF000000.toInt(),
                        widthPx = underlineWidthPx,
                        offsetPx = underlineOffsetPx,
                    )
                } else {
                    null
                },
            )
        } else {
            bodyStyle
        },
        selected = false,
        emphasized = emphasized,
        markingId = markingId,
        chapterPosition = chapterPosition,
        link = link,
    )

    private fun imageElement(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        src: String = "img.png",
        action: String? = null,
        link: String? = null,
    ) = ReaderElement.Image(
        bounds = ReaderRect(left, top, right, bottom),
        source = src,
        action = action,
        link = link,
    )

    private fun mapElements(
        vararg elements: ReaderElement,
        sdkInt: Int = 30,
        sessionBook: Book? = null,
        contentBaseline: ReaderChunkBaseline = ReaderChunkBaseline(),
    ) = ReaderPageSnapshotMapper.mapWithSpecs(
        page = readerPage(elements.toList()),
        titleSpec = titleSpec,
        contentSpec = contentSpec,
        sdkInt = sdkInt,
        sessionBook = sessionBook,
        readProgress = "12.3%",
        imageLoader = { _, _ -> { _, _ -> null } },
        contentBaseline = contentBaseline,
    )

    /** 直接喂元素样式（高亮规则字体覆盖/自定义颜色的元素构造用）。 */
    private fun styledTextElement(
        x: Float,
        value: String,
        style: ReaderTextStyle,
        top: Float = 0f,
        emphasized: Boolean = false,
        chapterPosition: Int = 0,
    ) = ReaderElement.Text(
        bounds = ReaderRect(x, top, x + 20f, top + 50f),
        baselinePx = top + 40f,
        value = value,
        style = style,
        selected = false,
        emphasized = emphasized,
        markingId = null,
        chapterPosition = chapterPosition,
    )

    /** ReaderDecorationRun 非 data class（引用相等），按字段断言。 */
    private fun assertDecorationRun(
        run: ReaderDecorationRun,
        start: Int,
        end: Int,
        underlineMode: Int,
        highlight: Boolean,
        markingId: String,
    ) {
        assertEquals(start, run.start)
        assertEquals(end, run.end)
        assertEquals(underlineMode, run.underlineMode)
        assertEquals(highlight, run.highlight)
        assertEquals(markingId, run.markingId)
    }

    // ==================== 高亮规则渲染支持（灰度跨桥 + 逐段画笔覆盖） ====================

    @Test
    fun `toEInkGrayArgb 按亮度公式换算并保留alpha`() {
        // BT.709：0xFFFF8C00 → 0.2126*255+0.7152*140+0.0722*0 ≈ 154.3 → 154
        assertEquals(0xFF9A9A9A.toInt(), 0xFFFF8C00.toInt().toEInkGrayArgb())
        assertEquals(0xFF000000.toInt(), 0xFF000000.toInt().toEInkGrayArgb())
        assertEquals(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt().toEInkGrayArgb())
        // alpha 原样保留（半透明高亮带）
        assertEquals(0x80363636.toInt(), 0x80FF0000.toInt().toEInkGrayArgb())
    }

    @Test
    fun `字号覆盖折为逐段画笔覆盖无覆盖行省略`() {
        val snapshot = mapElements(
            styledTextElement(0f, "常", bodyStyle),
            styledTextElement(20f, "大", bodyStyle.copy(fontSizePx = 48f)),
        )
        val line = snapshot.lines.single()
        assertEquals(2, line.chunkOverrides.size)
        assertNull(line.chunkOverrides[0])
        assertEquals(48f, line.chunkOverrides[1]!!.textSizePx)
        assertNull(line.chunkOverrides[1]!!.typeface)

        // 全行无覆盖：chunkOverrides 保持缺省空列表（兼容旧快照形态）
        val plain = mapElements(styledTextElement(0f, "常", bodyStyle))
        assertTrue(plain.lines.single().chunkOverrides.isEmpty())
    }

    @Test
    fun `字重覆盖发射字体与可变字重`() {
        val snapshot = mapElements(
            styledTextElement(0f, "粗", bodyStyle.copy(fontWeight = 700)),
        )
        val override = snapshot.lines.single().chunkOverrides.single()
        assertNotNull(override)
        assertNotNull(override!!.typeface)
        assertEquals("'wght' 700", override.fontVariationSettings)
    }

    @Test
    fun `斜体发射合成倾斜非斜体不发射`() {
        val snapshot = mapElements(
            styledTextElement(0f, "斜", bodyStyle.copy(italic = true)),
            styledTextElement(20f, "正", bodyStyle),
        )
        val overrides = snapshot.lines.single().chunkOverrides
        assertEquals(SYNTHETIC_ITALIC_SKEW_X, overrides[0]!!.skewX)
        assertNull(overrides[1])
    }

    @Test
    fun `可变字重在API28以下不发射`() {
        // 低版本工厂把字重折进 typeface 的 BOLD 档，variation 不跨桥（镜像同口径）
        val snapshot = mapElements(
            sdkInt = 27,
            elements = arrayOf(styledTextElement(0f, "粗", bodyStyle.copy(fontWeight = 700))),
        )
        val override = snapshot.lines.single().chunkOverrides.single()
        assertNotNull(override)
        assertNotNull(override!!.typeface)
        assertNull(override.fontVariationSettings)
    }

    @Test
    fun `基线字重非400同参数段不发射覆盖`() {
        // 字体参数与基线全同：变轴已烘焙进基线 typeface（copyPaintSpec 不跨桥
        // 字符串），再发射 variation 即模块端对烘焙克隆体二次应用（Cube2 崩溃路径）
        val snapshot = mapElements(
            styledTextElement(0f, "常", bodyStyle.copy(fontWeight = 500)),
            contentBaseline = ReaderChunkBaseline(fontWeight = 500),
        )
        assertTrue(snapshot.lines.single().chunkOverrides.isEmpty())
    }

    @Test
    fun `基线字重500时段字重400不继承可变字重`() {
        // 400 段自载 weight-alias typeface、不发射变轴——不再经行规格回落
        // 继承正文 wght（完整模式同观感）
        val snapshot = mapElements(
            styledTextElement(0f, "细", bodyStyle.copy(fontWeight = 400)),
            contentBaseline = ReaderChunkBaseline(fontWeight = 500),
        )
        val override = snapshot.lines.single().chunkOverrides.single()
        assertNotNull(override)
        assertNotNull(override!!.typeface)
        assertNull(override.fontVariationSettings)
    }

    @Test
    fun `字体异基线且字重非400发射可变字重`() {
        // 字体文件异基线的段即使字重与基线同值也自载变轴——新字体未烘焙，
        // 不能依赖（已移除的）基线字符串回落
        val snapshot = mapElements(
            styledTextElement(0f, "换", bodyStyle.copy(fontPath = "/fonts/other.ttf", fontWeight = 500)),
            contentBaseline = ReaderChunkBaseline(fontPath = "", fontWeight = 500),
        )
        val override = snapshot.lines.single().chunkOverrides.single()
        assertNotNull(override)
        assertNotNull(override!!.typeface)
        assertEquals("'wght' 500", override!!.fontVariationSettings)
    }

    @Test
    fun `copyPaintSpec不携带可变字重字符串`() {
        // 工厂写入 `'wght' N` 后变轴已烘焙进 typeface（setFontVariationSettings
        // 框架语义 = 克隆替换 typeface）；覆写 getter 模拟该画笔状态（native
        // 路径在 Robolectric 下不可真实置值）——字符串若再跨桥，模块 applySpec
        // 每次绘制都会对烘焙克隆体二次克隆
        val paint = object : Paint() {
            override fun getFontVariationSettings(): String = "'wght' 500"
        }.apply {
            textSize = 40f
            typeface = Typeface.MONOSPACE
        }
        val spec = paint.copyPaintSpec()
        assertSame(Typeface.MONOSPACE, spec.typeface)
        assertNull(spec.fontVariationSettings)
    }

    @Test
    fun `字色异基线灰度跨桥基线同色不发射`() {
        // 基线色取 bodyStyle 同值 0：同色段不发射覆盖，异色段换算灰度跨桥
        val snapshot = mapElements(
            styledTextElement(0f, "彩", bodyStyle.copy(colorArgb = 0xFFFF8C00.toInt())),
            styledTextElement(20f, "黑", bodyStyle),
            contentBaseline = ReaderChunkBaseline(colorArgb = 0),
        )
        val overrides = snapshot.lines.single().chunkOverrides
        assertEquals(0xFF9A9A9A.toInt(), overrides[0]!!.colorArgb)
        assertNull(overrides[1])
    }

    @Test
    fun `不同灰度高亮不并入同一run`() {
        val snapshot = mapElements(
            styledTextElement(0f, "甲", bodyStyle.copy(backgroundArgb = 0x80FF0000.toInt())),
            styledTextElement(20f, "乙", bodyStyle.copy(backgroundArgb = 0x8000FF00.toInt())),
        )
        val runs = snapshot.lines.single().decorations
        assertEquals(2, runs.size)
        assertEquals(0x80363636.toInt(), runs[0].highlightColorArgb)
        assertEquals(0x80B6B6B6.toInt(), runs[1].highlightColorArgb)
    }

    @Test
    fun `删除线与荧光模式携带灰度下划线色透传`() {
        val snapshot = mapElements(
            styledTextElement(
                0f, "删",
                bodyStyle.copy(
                    underline = ReaderUnderline(
                        mode = 6,
                        colorArgb = 0xFF3366CC.toInt(),
                        widthPx = 1f,
                        offsetPx = 2f,
                    ),
                ),
            ),
            styledTextElement(
                20f, "荧",
                bodyStyle.copy(
                    underline = ReaderUnderline(
                        mode = 7,
                        colorArgb = 0xFFFF8C00.toInt(),
                        widthPx = 1f,
                        offsetPx = 2f,
                    ),
                ),
            ),
        )
        val runs = snapshot.lines.single().decorations
        assertEquals(6, runs[0].underlineMode)
        assertEquals(0xFF636363.toInt(), runs[0].underlineColorArgb)
        assertEquals(7, runs[1].underlineMode)
        assertEquals(0xFF9A9A9A.toInt(), runs[1].underlineColorArgb)
    }

    @Test
    fun `下划线几何按宿主样式逐段透传且不同几何不并入同一run`() {
        val snapshot = mapElements(
            textElement(
                0f, 0f, "选中", underlineMode = 1, markingId = "mark-a",
                underlineWidthPx = 1f, underlineOffsetPx = 2f,
            ),
            textElement(
                20f, 0f, "另一段", underlineMode = 1, markingId = "mark-b",
                underlineWidthPx = 0.5f, underlineOffsetPx = 4f,
            ),
        )
        val runs = snapshot.lines[0].decorations
        // 几何不同 → 不并入同一 run（模块逐段按宿主几何绘制）
        assertEquals(2, runs.size)
        assertDecorationRun(
            runs[0], start = 0, end = 2, underlineMode = 1, highlight = false,
            markingId = "mark-a",
        )
        assertDecorationRun(
            runs[1], start = 2, end = 5, underlineMode = 1, highlight = false,
            markingId = "mark-b",
        )
        // 宿主线宽/偏移原样透传：模块按 y = 行盒下沿 + offsetPx 绘制，与完整模式一致
        val first = runs[0].underline
        val second = runs[1].underline
        assertEquals(1f, first!!.widthPx, 0.001f)
        assertEquals(2f, first.offsetPx, 0.001f)
        assertEquals(0.5f, second!!.widthPx, 0.001f)
        assertEquals(4f, second.offsetPx, 0.001f)
        assertTrue(first != second)
    }

    @Test
    fun `文本元素按行折叠为 chunk 与起点 x`() {
        val snapshot = mapElements(
            textElement(10f, 0f, "你"),
            textElement(30f, 0f, "好"),
        )

        assertEquals(1, snapshot.lines.size)
        val line = snapshot.lines[0]
        assertEquals(40f, line.baseY, 0.001f)
        assertFalse(line.isTitle)
        assertEquals(listOf("你", "好"), line.chunks)
        assertEquals(2, line.x.size)
        assertEquals(10f, line.x[0], 0.001f)
        assertEquals(30f, line.x[1], 0.001f)
    }

    @Test
    fun `不同行顶的元素拆为多行`() {
        val snapshot = mapElements(
            textElement(0f, 0f, "上"),
            textElement(0f, 50f, "下"),
        )

        assertEquals(2, snapshot.lines.size)
        assertEquals(40f, snapshot.lines[0].baseY, 0.001f)
        assertEquals(90f, snapshot.lines[1].baseY, 0.001f)
    }

    @Test
    fun `API35 以上加字距半格补偿`() {
        // contentSpec.letterSpacing=0、textSizePx=40 → 补偿 0
        val s1 = mapElements(textElement(10f, 0f, "a"), sdkInt = 35)
        assertEquals(10f, s1.lines[0].x[0], 0.001f)

        // 标题元素：titleSpec.letterSpacing=0.1、textSizePx=40 → 补偿 2.0
        val s2 = mapElements(textElement(10f, 0f, "a", emphasized = true), sdkInt = 35)
        assertEquals(12f, s2.lines[0].x[0], 0.001f)

        // API35 以下无补偿
        val s3 = mapElements(textElement(10f, 0f, "a", emphasized = true), sdkInt = 34)
        assertEquals(10f, s3.lines[0].x[0], 0.001f)
    }

    @Test
    fun `标题元素携带 isTitle 标记`() {
        val snapshot = mapElements(
            textElement(0f, 0f, "题", emphasized = true),
            textElement(0f, 50f, "文"),
        )

        assertTrue(snapshot.lines[0].isTitle)
        assertFalse(snapshot.lines[1].isTitle)
    }

    @Test
    fun `行携带元素章内位置与行盒`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "第一段第一行", chapterPosition = 0, height = 20f, baselinePx = 28f),
            textElement(0f, 34f, "第一段第二行", chapterPosition = 7, height = 20f, baselinePx = 52f),
            sdkInt = 34,
        )

        val line0 = snapshot.lines[0]
        assertArrayEquals(intArrayOf(0), line0.chapterPositions)
        assertEquals(10f, line0.top, 0.001f)
        assertEquals(30f, line0.bottom, 0.001f)
        val line1 = snapshot.lines[1]
        assertArrayEquals(intArrayOf(7), line1.chapterPositions)
        assertEquals(34f, line1.top, 0.001f)
        assertEquals(54f, line1.bottom, 0.001f)
        // 无样式元素不产生装饰 run
        assertTrue(line0.decorations.isEmpty())
    }

    @Test
    fun `同行相邻同款划线合并为单个装饰 run`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "划线甲", chapterPosition = 0, height = 20f, baselinePx = 28f,
                underlineMode = 1),
            textElement(60f, 10f, "划线乙", chapterPosition = 3, height = 20f, baselinePx = 28f,
                underlineMode = 1),
            textElement(120f, 10f, "无样式", chapterPosition = 6, height = 20f, baselinePx = 28f),
            textElement(180f, 10f, "高亮丙", chapterPosition = 9, height = 20f, baselinePx = 28f,
                highlight = true),
            sdkInt = 34,
        )

        val runs = snapshot.lines.single().decorations
        assertEquals(2, runs.size)
        // 无 markingId（宿主高亮规则等非用户标记来源）归一为空串
        assertDecorationRun(runs[0], start = 0, end = 6, underlineMode = 1, highlight = false,
            markingId = "")
        assertDecorationRun(runs[1], start = 9, end = 12, underlineMode = 0, highlight = true,
            markingId = "")
    }

    @Test
    fun `不同markingId相邻同款划线不合并为同一run`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "标记甲", chapterPosition = 0, height = 20f, baselinePx = 28f,
                underlineMode = 1, markingId = "mark-a"),
            textElement(60f, 10f, "标记乙", chapterPosition = 3, height = 20f, baselinePx = 28f,
                underlineMode = 1, markingId = "mark-b"),
            sdkInt = 34,
        )

        // 样式签名相同但标记身份不同：必须拆为两条 run（点按命中按 markingId 定位）
        val runs = snapshot.lines.single().decorations
        assertEquals(2, runs.size)
        assertDecorationRun(runs[0], start = 0, end = 3, underlineMode = 1, highlight = false,
            markingId = "mark-a")
        assertDecorationRun(runs[1], start = 3, end = 6, underlineMode = 1, highlight = false,
            markingId = "mark-b")
    }

    @Test
    fun `相同markingId相邻同款划线合并为单run并携带该id`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "同标", chapterPosition = 0, height = 20f, baselinePx = 28f,
                underlineMode = 2, markingId = "test-marking"),
            textElement(60f, 10f, "同款", chapterPosition = 2, height = 20f, baselinePx = 28f,
                underlineMode = 2, markingId = "test-marking"),
            sdkInt = 34,
        )

        val runs = snapshot.lines.single().decorations
        assertEquals(1, runs.size)
        assertDecorationRun(runs[0], start = 0, end = 4, underlineMode = 2, highlight = false,
            markingId = "test-marking")
    }

    @Test
    fun `不同markingId相邻高亮不合并`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "亮甲", chapterPosition = 0, height = 20f, baselinePx = 28f,
                highlight = true, markingId = "mark-a"),
            textElement(60f, 10f, "亮乙", chapterPosition = 2, height = 20f, baselinePx = 28f,
                highlight = true, markingId = "mark-b"),
            sdkInt = 34,
        )

        val runs = snapshot.lines.single().decorations
        assertEquals(2, runs.size)
        assertDecorationRun(runs[0], start = 0, end = 2, underlineMode = 0, highlight = true,
            markingId = "mark-a")
        assertDecorationRun(runs[1], start = 2, end = 4, underlineMode = 0, highlight = true,
            markingId = "mark-b")
    }

    @Test
    fun `字体色标记不产生装饰 run`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "仅变色", chapterPosition = 0, height = 20f, baselinePx = 28f),
            sdkInt = 34,
        )

        assertTrue(snapshot.lines.single().decorations.isEmpty())
    }

    @Test
    fun `同行元素行盒底取元素最大值`() {
        val snapshot = mapElements(
            textElement(0f, 10f, "上", height = 20f, baselinePx = 28f),
            textElement(30f, 10f, "下", height = 30f, baselinePx = 28f),
        )

        assertEquals(1, snapshot.lines.size)
        assertEquals(10f, snapshot.lines[0].top, 0.001f)
        assertEquals(40f, snapshot.lines[0].bottom, 0.001f)
    }

    @Test
    fun `图片元素成为槽位并原样透传最终布局矩形`() {
        val loaderCalls = mutableListOf<Pair<Int, Int>>()
        val loader: (Book, String) -> (Int, Int) -> Bitmap? = { _, _ ->
            { w, h ->
                loaderCalls.add(w to h)
                null
            }
        }
        val book = Book()
        val snapshot = ReaderPageSnapshotMapper.mapWithSpecs(
            page = readerPage(listOf(imageElement(5f, 100f, 25f, 150f))),
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            sdkInt = 30,
            sessionBook = book,
            readProgress = "0.0%",
            imageLoader = loader,
        )

        assertEquals(0, snapshot.lines.size)
        assertEquals(1, snapshot.images.size)
        val slot = snapshot.images[0]
        // 新引擎图片元素自带最终布局矩形（缩放/居中已定），槽位整框透传
        assertEquals(5f, slot.x0, 0.001f)
        assertEquals(25f, slot.x1, 0.001f)
        assertEquals(100f, slot.lineTop, 0.001f)
        assertEquals(150f, slot.lineBottom, 0.001f)
        assertEquals(50f, slot.lineHeight, 0.001f)
        assertTrue(slot.fullLine)
        // loader 透传调用方传入的 w/h
        assertNull(slot.loader(20, 50))
        assertEquals(listOf(20 to 50), loaderCalls)
    }

    @Test
    fun `无会话书时图片槽位 loader 恒空`() {
        val snapshot = mapElements(imageElement(0f, 0f, 40f, 40f))

        assertNull(snapshot.images[0].loader(20, 20))
    }

    @Test
    fun `图片来源与动作脚本原样透传到槽位`() {
        // 段评气泡用法：地址尾部携带 ,{...} 选项（click 键为动作脚本），
        // 映射器不解析不裁剪，source/action 原样透传供点击分派
        val src = "https://img.example/bubble.png,{\"style\":\"text\",\"click\":\"java.showBrowser('u')\"}"
        val snapshot = mapElements(
            imageElement(0f, 0f, 20f, 20f, src = src, action = "java.showBrowser('u')"),
        )

        val slot = snapshot.images[0]
        assertEquals(src, slot.source)
        assertEquals("java.showBrowser('u')", slot.action)
        // 无动作脚本的普通插图 action 保持 null（不参与点按命中）
        assertNull(mapElements(imageElement(40f, 0f, 60f, 20f)).images[0].action)
    }

    @Test
    fun `文本与行内嵌图共存时各自保留`() {
        val snapshot = mapElements(
            textElement(0f, 0f, "文"),
            imageElement(20f, 0f, 40f, 40f),
            textElement(40f, 0f, "字"),
        )

        // 图片打断文本行：文本拆为同基线的两段（绝对 x 坐标绘制，视觉不变）
        assertEquals(2, snapshot.lines.size)
        assertEquals(listOf("文"), snapshot.lines[0].chunks)
        assertEquals(listOf("字"), snapshot.lines[1].chunks)
        assertEquals(1, snapshot.images.size)
        assertTrue(snapshot.images[0].fullLine)
    }

    @Test
    fun `评论等非文本元素不进入快照`() {
        val snapshot = mapElements(
            ReaderElement.Review(
                bounds = ReaderRect(0f, 0f, 10f, 10f),
                count = 3,
                paragraphIndex = 0,
            ),
        )

        assertEquals(0, snapshot.lines.size)
        assertEquals(0, snapshot.images.size)
    }

    @Test
    fun `快照携带标题与进度文本`() {
        val snapshot = ReaderPageSnapshotMapper.mapWithSpecs(
            page = readerPage(emptyList(), title = "第一章"),
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            sdkInt = 30,
            sessionBook = null,
            readProgress = "12.3%",
            imageLoader = { _, _ -> { _, _ -> null } },
        )

        assertEquals("第一章", snapshot.title)
        assertEquals("12.3%", snapshot.readProgress)
    }

    // ==== 书签角标布尔透传 ====

    @Test
    fun `快照书签角标默认false且显式传入时透传`() {
        val base = mapElements(textElement(0f, 0f, "文"))
        // 缺省构造：模块页角不画角标
        assertFalse(base.bookmarkBadge)

        val marked = ReaderPageSnapshotMapper.mapWithSpecs(
            page = readerPage(listOf(textElement(0f, 0f, "文"))),
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            sdkInt = 30,
            sessionBook = null,
            readProgress = "0.0%",
            imageLoader = { _, _ -> { _, _ -> null } },
            bookmarkBadge = true,
        )
        // 宿主 page.decoration.bookmarkBadge 原样拷贝
        assertTrue(marked.bookmarkBadge)
    }

    // ==== 进度文本公式（沿用旧 TextPage.readProgress）====

    @Test
    fun `进度公式覆盖零状态与章节折算分支`() {
        // 章节数为 0：恒 0.0%
        assertEquals(
            "0.0%",
            ReaderPageSnapshotMapper.readProgress(
                chapterIndex = 0, localPageIndex = 0, chapterPageCount = 0, chapterSize = 0,
            ),
        )
        // 章节未分页且为首章：命中旧公式守卫，恒 0.0%
        assertEquals(
            "0.0%",
            ReaderPageSnapshotMapper.readProgress(
                chapterIndex = 0, localPageIndex = 0, chapterPageCount = 0, chapterSize = 2,
            ),
        )
        // 章节未分页（非首章）：按章节序号折算（该分支与旧实现一致，不做末页钳制）
        assertEquals(
            "100.0%",
            ReaderPageSnapshotMapper.readProgress(
                chapterIndex = 1, localPageIndex = 0, chapterPageCount = 0, chapterSize = 2,
            ),
        )
        // 正常页：章节进度 + 页内折算
        assertEquals(
            "37.5%",
            ReaderPageSnapshotMapper.readProgress(
                chapterIndex = 1, localPageIndex = 1, chapterPageCount = 4, chapterSize = 4,
            ),
        )
        // 末章末页：保持 100.0%
        assertEquals(
            "100.0%",
            ReaderPageSnapshotMapper.readProgress(
                chapterIndex = 1, localPageIndex = 0, chapterPageCount = 1, chapterSize = 2,
            ),
        )
    }

    // ==== 段落边界同构门禁（契约 v2 书签载荷拼装口径）====

    @Test
    fun `快照行重构与宿主 page text 段落边界同构`() {
        // ReaderPaginatorTest 同款 fixture：内容区宽 40f、每字 10f → 4 字/行
        val style = ReaderTextStyle(colorArgb = 0xff111111.toInt(), fontSizePx = 10f)
        fun paragraph(value: String, emphasized: Boolean = false) =
            ReaderMeasuredBlock.InlineParagraph(
                items = value.mapIndexed { index, ch ->
                    ReaderMeasuredInlineItem.Text(ch.toString(), 10f, style, index)
                },
                indentCharacters = 0,
                alignment = ReaderTextAlignment.START,
                lineHeightPx = 20f,
                baselineOffsetPx = 15f,
                baseTextSizePx = 10f,
                emphasized = emphasized,
            )
        val page = ReaderPaginator.paginateBlocks(
            listOf(
                paragraph("卷题", emphasized = true),        // 标题行
                paragraph("甲乙丙丁戊己"),                    // 同段折行（折成 4+2 两行，行间无 \n）
                paragraph("庚辛"),                            // 相邻段落（无空行，边界 1）
                ReaderMeasuredBlock.BlankLine(9, 20f, 1.5f),  // 空行分隔（边界 2）
                paragraph("子丑"),
            ),
            ReaderPaginationConfig(
                chapterIndex = 0,
                chapterTitle = "章",
                viewportWidthPx = 40,
                viewportHeightPx = 300,
                paddingLeftPx = 0f,
                paddingTopPx = 0f,
                paddingRightPx = 0f,
                paddingBottomPx = 5f,
                lineHeightPx = 20f,
                baselineOffsetPx = 15f,
            ),
        ).single()
        // 宿主真值先行锚定：分页器按「段末/空行各补一个 \n、同段折行不补」拼 page.text
        assertEquals("卷题\n甲乙丙丁戊己\n庚辛\n\n子丑", page.text)

        val snapshot = ReaderPageSnapshotMapper.mapWithSpecs(
            page = page,
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            sdkInt = 34,
            sessionBook = null,
            readProgress = "0.0%",
            imageLoader = { _, _ -> { _, _ -> null } },
        )
        // 模块 internal 扩展 toPageBookmarkContent 对宿主测试不可见，按同口径在测试内
        // 复刻拼装：行内 chunks 连接，行间按上一行 paragraphBreaksAfter 插 "\n".repeat(n)，
        // 末行不计
        val assembled = buildString {
            snapshot.lines.forEachIndexed { index, line ->
                append(line.chunks.joinToString(""))
                if (index < snapshot.lines.lastIndex) append("\n".repeat(line.paragraphBreaksAfter))
            }
        }
        // 先 trim 再逐字比对：宿主 page.text 在页底完成段带尾随 \n、空行落页首带前导 \n，
        // 与「末行不计」差这层（bookmarkDisplayText 落库前的 trim 即该存储语义）
        assertEquals(page.text.trim(), assembled.trim())
    }

    // ==== 画笔规格拷贝（Robolectric：需要 android.graphics 原生行为）====

    @Test
    fun `画笔规格拷贝测量耦合属性`() {
        val paint = android.text.TextPaint().apply {
            textSize = 42f
            letterSpacing = 0.08f
            typeface = android.graphics.Typeface.MONOSPACE
        }
        val spec = paint.copyPaintSpec()

        assertEquals(42f, spec.textSizePx, 0.001f)
        assertEquals(0.08f, spec.letterSpacing, 0.0001f)
        assertEquals(android.graphics.Typeface.MONOSPACE, spec.typeface)
        // fontVariationSettings：Robolectric 4.16 ShadowPaint 未实现 get/set
        // 往返，不做断言（属 shadow 能力限制）；阴影/斜体不在规格内（E-Ink 不渲染）。
    }

    // ==== 内容填充比（自动翻页单页时长缩放口径）====

    private fun paginationStyle(
        bodyTextHeightPx: Float = 50f,
        lineSpacingExtra: Float = 0f,
    ): ReaderAndroidPaginationStyle {
        val paint = android.text.TextPaint().apply { textSize = 40f }
        val style = ReaderTextStyle(colorArgb = 0, fontSizePx = 40f)
        return ReaderAndroidPaginationStyle(
            bodyPaint = paint,
            titlePaint = paint,
            bodyStyle = style,
            titleStyle = style,
            paddingLeftPx = 0,
            paddingTopPx = 0,
            paddingRightPx = 0,
            paddingBottomPx = 0,
            bodyTextHeightPx = bodyTextHeightPx,
            titleTextHeightPx = bodyTextHeightPx,
            bodyBaselineOffsetPx = 40f,
            titleBaselineOffsetPx = 40f,
            lineSpacingExtra = lineSpacingExtra,
            titleLineSpacingExtra = 0f,
            paragraphSpacing = 0,
        )
    }

    @Test
    fun `填充比半页内容按内容区高度折算`() {
        val page = readerPage(
            listOf(
                textElement(0f, 0f, "首行", height = 50f),
                textElement(0f, 650f, "末行", height = 50f),
            ),
        )
        // 既有 fixture：contentTop 0、contentBottom 1400，末行 bottom 700 → 0.5
        assertEquals(
            0.5f,
            ReaderPageSnapshotMapper.contentFillRatio(page, bodyLineAdvancePx = 50f),
            0.001f,
        )
    }

    @Test
    fun `填充比底部剩余不足一行判满页`() {
        // 末行 bottom 1380，底部剩余 20 < 行高 50 → 满页（分页器「放不下即换页」同源判据）
        val page = readerPage(listOf(textElement(0f, 1330f, "近满", height = 50f)))
        assertEquals(
            1f,
            ReaderPageSnapshotMapper.contentFillRatio(page, bodyLineAdvancePx = 50f),
            0.001f,
        )
    }

    @Test
    fun `填充比空页与非渲染元素页均判满页`() {
        assertEquals(
            1f,
            ReaderPageSnapshotMapper.contentFillRatio(
                readerPage(emptyList()),
                bodyLineAdvancePx = 50f,
            ),
        )
        // Review/Action 等元素 eink 不渲染，不计入内容盒
        assertEquals(
            1f,
            ReaderPageSnapshotMapper.contentFillRatio(
                readerPage(
                    listOf(
                        ReaderElement.Review(
                            bounds = ReaderRect(0f, 0f, 10f, 10f),
                            count = 3,
                            paragraphIndex = 0,
                        ),
                    ),
                ),
                bodyLineAdvancePx = 50f,
            ),
        )
    }

    @Test
    fun `填充比图片元素计入内容盒且越界钳回一`() {
        val imagePage = readerPage(listOf(imageElement(0f, 100f, 40f, 700f)))
        assertEquals(
            0.5f,
            ReaderPageSnapshotMapper.contentFillRatio(imagePage, bodyLineAdvancePx = 50f),
            0.001f,
        )
        // 元素 bottom 越过 contentBottom（异常布局）：钳回 1
        val overflow = readerPage(listOf(textElement(0f, 1380f, "越界", height = 100f)))
        assertEquals(
            1f,
            ReaderPageSnapshotMapper.contentFillRatio(overflow, bodyLineAdvancePx = 50f),
            0.001f,
        )
    }

    @Test
    fun `快照缺省与显式填充比透传`() {
        // 既有 mapElements 路径（未传比例）缺省 1f = 满页全时长
        assertEquals(1f, mapElements(textElement(0f, 0f, "文")).contentFillRatio, 0.001f)
        val half = ReaderPageSnapshotMapper.mapWithSpecs(
            page = readerPage(listOf(textElement(0f, 0f, "文"))),
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            sdkInt = 30,
            sessionBook = null,
            readProgress = "0.0%",
            contentFillRatio = 0.5f,
            imageLoader = { _, _ -> { _, _ -> null } },
        )
        assertEquals(0.5f, half.contentFillRatio, 0.001f)
    }

    @Test
    fun `map 入口按正文行高加行距计算填充比`() {
        // 内容区高 1400，末行 bottom 700 = 半页；判满容差 = bodyTextHeightPx 50 + lineSpacingExtra 0
        val half = ReaderPageSnapshotMapper.map(
            page = readerPage(listOf(textElement(0f, 650f, "半页", height = 50f))),
            paginationStyle = paginationStyle(bodyTextHeightPx = 50f, lineSpacingExtra = 0f),
            sessionBook = null,
            readProgress = "0.0%",
        )
        assertEquals(0.5f, half.contentFillRatio, 0.001f)

        // 容差口径 = bodyTextHeightPx + lineSpacingExtra：末行 bottom 1380，
        // 剩余 20 < 50 + 8 → 判满页
        val full = ReaderPageSnapshotMapper.map(
            page = readerPage(listOf(textElement(0f, 1330f, "近满", height = 50f))),
            paginationStyle = paginationStyle(bodyTextHeightPx = 50f, lineSpacingExtra = 8f),
            sessionBook = null,
            readProgress = "0.0%",
        )
        assertEquals(1f, full.contentFillRatio, 0.001f)
    }

    @Test
    fun `整页下划线与分隔线透传为页级横线并灰度换算`() {
        // 分页器两类 Rule：整页文字下划线（overlayStyledUnderline，零高矩形）
        // 与章节分隔线（窄带矩形，可能虚线）
        val underline = ReaderElement.Rule(
            bounds = ReaderRect(10f, 100f, 990f, 100f),
            colorArgb = 0xFF3366CC.toInt(),
            widthPx = 2f,
            dashed = false,
            overlayStyledUnderline = true,
        )
        val separator = ReaderElement.Rule(
            bounds = ReaderRect(0f, 200f, 1000f, 202f),
            colorArgb = 0xFF808080.toInt(),
            widthPx = 2f,
            dashed = true,
            dashOnPx = 6f,
            dashOffPx = 8f,
        )
        val snapshot = mapElements(
            textElement(0f, 50f, "行"),
            underline,
            textElement(0f, 150f, "续"),
            separator,
        )

        // 元素顺序即透传顺序；行结构不受 Rule 影响
        assertEquals(2, snapshot.ruleLines.size)
        assertEquals(2, snapshot.lines.size)
        val mappedUnderline = snapshot.ruleLines[0]
        assertEquals(10f, mappedUnderline.left, 0.001f)
        assertEquals(990f, mappedUnderline.right, 0.001f)
        assertEquals(100f, mappedUnderline.top, 0.001f)
        assertEquals(100f, mappedUnderline.bottom, 0.001f)
        // 0xFF3366CC → BT.709 亮度 99（0x63），保留 alpha（口径同行内装饰）
        assertEquals(0xFF636363.toInt(), mappedUnderline.colorArgb)
        assertEquals(2f, mappedUnderline.widthPx, 0.001f)
        assertFalse(mappedUnderline.dashed)
        val mappedSeparator = snapshot.ruleLines[1]
        assertTrue(mappedSeparator.dashed)
        assertEquals(6f, mappedSeparator.dashOnPx, 0.001f)
        assertEquals(8f, mappedSeparator.dashOffPx, 0.001f)
        // 灰色输入换算后不变
        assertEquals(0xFF808080.toInt(), mappedSeparator.colorArgb)
    }

    @Test
    fun `无 Rule 元素的页不产生页级横线`() {
        assertEquals(0, mapElements(textElement(0f, 0f, "文")).ruleLines.size)
    }

    // ==== 段落标记透传（列表序号/圆点/引用条，0.8.6）====

    @Test
    fun `段落标记透传为页级标记并灰度换算`() {
        val numbered = ReaderElement.ParagraphMarker(
            bounds = ReaderRect(10f, 100f, 60f, 140f),
            colorArgb = 0xFF3366CC.toInt(),
            strokeWidthPx = 4f,
            circular = true,
            label = "1.",
            textSizePx = 40f,
        )
        val bullet = ReaderElement.ParagraphMarker(
            bounds = ReaderRect(10f, 200f, 20f, 210f),
            colorArgb = 0xFF000000.toInt(),
            strokeWidthPx = 8f,
            circular = true,
        )
        val quote = ReaderElement.ParagraphMarker(
            bounds = ReaderRect(12f, 300f, 14f, 340f),
            colorArgb = 0xFF808080.toInt(),
            strokeWidthPx = 2f,
            circular = false,
        )
        val snapshot = mapElements(
            numbered,
            // 序号的字号/颜色随同行条目首个文本字形（规则见下方专测）：这里让文本与
            // 序号同色同大，几何透传与灰度换算的断言才成立
            styledTextElement(
                70f, "列表项",
                ReaderTextStyle(colorArgb = 0xFF3366CC.toInt(), fontSizePx = 40f),
                top = 100f,
                chapterPosition = 0,
            ),
            bullet,
            textElement(30f, 200f, "无序项", chapterPosition = 3),
            quote,
            textElement(30f, 300f, "引用文", chapterPosition = 6),
            sdkInt = 34,
        )

        // 元素顺序即透传顺序；标记不产生行（三行文本对应三行）
        assertEquals(3, snapshot.markers.size)
        assertEquals(3, snapshot.lines.size)
        // ReaderPageMarker 非 data class，逐字段断言
        val m0 = snapshot.markers[0]
        assertEquals(10f, m0.left, 0.001f)
        assertEquals(140f, m0.bottom, 0.001f)
        // 0xFF3366CC → BT.709 亮度 99（0x63），口径同 Rule
        assertEquals(0xFF636363.toInt(), m0.colorArgb)
        assertEquals("1.", m0.label)
        assertEquals(40f, m0.textSizePx, 0.001f)
        assertTrue(m0.circular)
        val m1 = snapshot.markers[1]
        assertTrue(m1.circular)
        assertNull(m1.label)
        assertEquals(8f, m1.strokeWidthPx, 0.001f)
        val m2 = snapshot.markers[2]
        assertFalse(m2.circular)
        assertNull(m2.label)
        assertEquals(2f, m2.strokeWidthPx, 0.001f)
        // 灰色输入换算后不变
        assertEquals(0xFF808080.toInt(), m2.colorArgb)
    }

    @Test
    fun `段落标记不产生行也不影响段末边界`() {
        // 标记先于其段落首行文本发射（块首装饰）：行结构与段落边界推导只认
        // 文本/空行/独立块，标记不参与——有无标记的同构页逐字段一致
        fun marker() = ReaderElement.ParagraphMarker(
            bounds = ReaderRect(10f, 100f, 60f, 140f),
            colorArgb = 0xFF000000.toInt(),
            strokeWidthPx = 4f,
            circular = true,
            label = "1.",
            textSizePx = 40f,
        )
        val text = textElement(70f, 100f, "列表项", chapterPosition = 0, height = 20f, baselinePx = 128f)
        val withMarker = mapElements(marker(), text, sdkInt = 34)
        val without = mapElements(text, sdkInt = 34)
        assertEquals(1, withMarker.lines.size)
        assertEquals(
            without.lines.single().paragraphBreaksAfter,
            withMarker.lines.single().paragraphBreaksAfter,
        )
        assertEquals(1, withMarker.markers.size)
        assertEquals(0, without.markers.size)
    }

    @Test
    fun `有序表序号的字号与颜色随条目首个文本字形——跳过段首注入缩进的零宽空白项`() {
        // 生产链路每段都带注入的段首缩进；列表项是结构块，分页器把这两个缩进字形
        // 保留为零宽隐藏项（正文基线样式）排在条目文字之前，序号因此拿到的是正文
        // 大小与正文色（引擎元素：40f / 0xFF111111）。完整模式维持不动，墨水屏在
        // 桥接层改为随条目真正的首个文本字形（2026-12-18 真机反馈，只改墨水屏）
        val baseStyle = ReaderTextStyle(colorArgb = 0xFF111111.toInt(), fontSizePx = 40f)
        val noteStyle = ReaderTextStyle(colorArgb = 0xFF0080C0.toInt(), fontSizePx = 35f)
        fun hiddenIndent(position: Int) = ReaderElement.Text(
            bounds = ReaderRect(100f, 100f, 100f, 150f),
            baselinePx = 140f,
            value = "　",
            style = baseStyle,
            selected = false,
            emphasized = false,
            markingId = null,
            chapterPosition = position,
        )
        val snapshot = mapElements(
            ReaderElement.ParagraphMarker(
                bounds = ReaderRect(10f, 100f, 60f, 140f),
                colorArgb = 0xFF111111.toInt(),
                strokeWidthPx = 8f,
                circular = true,
                label = "1.",
                textSizePx = 40f,
            ),
            hiddenIndent(0),
            hiddenIndent(1),
            styledTextElement(100f, "从", noteStyle, top = 100f, chapterPosition = 2),
            styledTextElement(120f, "年", noteStyle, top = 100f, chapterPosition = 3),
            sdkInt = 34,
        )

        val marker = snapshot.markers.single()
        assertEquals("1.", marker.label)
        assertEquals(35f, marker.textSizePx, 0.001f)
        // 0xFF0080C0 → BT.709 亮度 105（0x69）
        assertEquals(0xFF696969.toInt(), marker.colorArgb)
        // 几何仍是引擎元素原样
        assertEquals(10f, marker.left, 0.001f)
        assertEquals(140f, marker.bottom, 0.001f)
        assertEquals(8f, marker.strokeWidthPx, 0.001f)
    }

    @Test
    fun `无序圆点与引用条不随条目文字改色——引擎颜色原样灰度换算`() {
        // 墨水屏只调整有序表序号；圆点/引用条的颜色引擎可能取自装饰自身（跨度
        // 路径），桥接层无从区分，维持原样透传
        val noteStyle = ReaderTextStyle(colorArgb = 0xFF0080C0.toInt(), fontSizePx = 35f)
        val snapshot = mapElements(
            ReaderElement.ParagraphMarker(
                bounds = ReaderRect(10f, 100f, 20f, 110f),
                colorArgb = 0xFF3366CC.toInt(),
                strokeWidthPx = 8f,
                circular = true,
            ),
            styledTextElement(40f, "项", noteStyle, top = 100f),
            ReaderElement.ParagraphMarker(
                bounds = ReaderRect(12f, 200f, 14f, 240f),
                colorArgb = 0xFF3366CC.toInt(),
                strokeWidthPx = 2f,
                circular = false,
            ),
            styledTextElement(40f, "引", noteStyle, top = 200f, chapterPosition = 1),
            sdkInt = 34,
        )

        assertEquals(listOf(0xFF636363.toInt(), 0xFF636363.toInt()), snapshot.markers.map { it.colorArgb })
        assertEquals(0f, snapshot.markers[0].textSizePx, 0.001f)
    }

    @Test
    fun `序号所在行没有文本字形时沿用引擎给的字号与颜色`() {
        val snapshot = mapElements(
            ReaderElement.ParagraphMarker(
                bounds = ReaderRect(10f, 100f, 60f, 140f),
                colorArgb = 0xFF3366CC.toInt(),
                strokeWidthPx = 8f,
                circular = true,
                label = "1.",
                textSizePx = 40f,
            ),
            // 条目首行只有行内图，文字从下一行（行顶 260）才开始
            imageElement(70f, 100f, 190f, 240f),
            styledTextElement(70f, "图", ReaderTextStyle(colorArgb = 0xFF0080C0.toInt(), fontSizePx = 35f), top = 260f),
            sdkInt = 34,
        )

        val marker = snapshot.markers.single()
        assertEquals(40f, marker.textSizePx, 0.001f)
        assertEquals(0xFF636363.toInt(), marker.colorArgb)
    }

    // ==== 页内注释链接折 run（ReaderLinkRun 非 data class，断言逐字段比较）====

    // 页内注释只对本地书成立：映射器只看会话书的 isLocal——isLocal 要求 type 带
    // BookType.local 位（真实本地书由 importSingleFile 写入 local or text），裸
    // Book() 只带 text 位不算本地书，故本地书用例须用 localBook()
    private fun localBook() = Book(type = BookType.local or BookType.text)

    private fun networkBook() = Book(origin = "https://example.com")

    @Test
    fun `相邻同链接文本段合并为一个链接 run`() {
        val snapshot = mapElements(
            textElement(0f, 100f, "注", link = "#fn1"),
            textElement(20f, 100f, "释", link = "#fn1"),
            textElement(40f, 100f, "文", link = null),
            sessionBook = localBook(),
        )
        val line = snapshot.lines.single()
        assertEquals(1, line.links.size)
        assertEquals(0, line.links[0].start)
        assertEquals(2, line.links[0].end)
        assertEquals("#fn1", line.links[0].link)
    }

    @Test
    fun `不同链接分段成 run 且无链接段不成 run`() {
        val snapshot = mapElements(
            textElement(0f, 100f, "甲", link = "#a"),
            textElement(20f, 100f, "乙", link = "#b"),
            textElement(40f, 100f, "丙"),
            sessionBook = localBook(),
        )
        val line = snapshot.lines.single()
        assertEquals(2, line.links.size)
        assertEquals(0, line.links[0].start)
        assertEquals(1, line.links[0].end)
        assertEquals("#a", line.links[0].link)
        assertEquals(1, line.links[1].start)
        assertEquals(2, line.links[1].end)
        assertEquals("#b", line.links[1].link)
    }

    @Test
    fun `图片槽位透传链接`() {
        val snapshot = mapElements(imageElement(0f, 100f, 100f, 140f, link = "#fn1"), sessionBook = localBook())
        assertEquals("#fn1", snapshot.images.single().link)
    }

    @Test
    fun `非本地书与无会话书的链接不下发`() {
        val elements = arrayOf(
            textElement(0f, 100f, "注", link = "#fn1"),
            imageElement(0f, 200f, 100f, 300f, link = "#fn1"),
        )
        for (book in listOf(null, networkBook())) {
            val snapshot = mapElements(*elements, sessionBook = book)
            assertTrue(snapshot.lines.single().links.isEmpty())
            assertNull(snapshot.images.single().link)
        }
    }

    @Test
    fun `外链与不支持的协议不下发`() {
        // 外链点了是死路（loader 按 classifyLink 判 external → NotFound，点按无响应）：
        // 与完整模式/加载器同尺——只下发书内链接，外链与不支持的协议不带下划线
        val snapshot = mapElements(
            textElement(0f, 100f, "甲", link = "https://example.com"),
            textElement(20f, 100f, "乙", link = "javascript:void(0)"),
            imageElement(0f, 200f, 100f, 300f, link = "https://example.com/a.png"),
            sessionBook = localBook(),
        )
        assertTrue(snapshot.lines.single().links.isEmpty())
        assertNull(snapshot.images.single().link)
    }

    @Test
    fun `书内链接的各种形态都下发`() {
        // EPUB 片段锚点 / 相对资源引用 / MOBI filepos：分类为书内链接的各形态
        // 都原样下发（解析与定位在 loader，映射器不裁剪链接字符串）
        val snapshot = mapElements(
            textElement(0f, 100f, "甲", link = "#fn1"),
            textElement(20f, 100f, "乙", link = "notes.xhtml#n1"),
            textElement(40f, 100f, "丙", link = "filepos:1234"),
            sessionBook = localBook(),
        )
        val runs = snapshot.lines.single().links
        assertEquals(3, runs.size)
        assertEquals(0, runs[0].start)
        assertEquals(1, runs[0].end)
        assertEquals("#fn1", runs[0].link)
        assertEquals(1, runs[1].start)
        assertEquals(2, runs[1].end)
        assertEquals("notes.xhtml#n1", runs[1].link)
        assertEquals(2, runs[2].start)
        assertEquals(3, runs[2].end)
        assertEquals("filepos:1234", runs[2].link)
    }

    @Test
    fun `同链接段被无链接段隔断不并 run`() {
        // 无链接段截断 fold：同 link 的两段拆为两条 run（区间不跨过无链接段）
        val snapshot = mapElements(
            textElement(0f, 100f, "甲", link = "#a"),
            textElement(20f, 100f, "乙", link = null),
            textElement(40f, 100f, "丙", link = "#a"),
            sessionBook = localBook(),
        )
        val runs = snapshot.lines.single().links
        assertEquals(2, runs.size)
        assertEquals(0, runs[0].start)
        assertEquals(1, runs[0].end)
        assertEquals("#a", runs[0].link)
        assertEquals(2, runs[1].start)
        assertEquals(3, runs[1].end)
        assertEquals("#a", runs[1].link)
    }
}
