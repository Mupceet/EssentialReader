package io.legado.app.eink.feature.reader

import android.app.Application
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderFontSelection.File
import io.legado.app.eink.contract.ReaderFontSelection.FollowBody
import io.legado.app.eink.feature.reader.ReaderTypographyItem.FOOTER_RIGHT_CONTENT
import io.legado.app.eink.feature.reader.ReaderTypographyItem.HEADER_LEFT_CONTENT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 排版设置分页弹框的 ViewModel 写入口（设计 §4.3、§6）：按区域独立的字体
 * 跟随语义、契约已就绪新参数的写入与钳制。
 */
class ReaderViewModelTypographyTest {

    private val engine = RecordingEngine(catalog = fullReaderStyleCatalog())
    private val settings = FakeGlobalSettings()

    @Before
    fun setUp() {
        injectReaderEngines(engine, settings)
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        injectReaderEngines(null, null)
    }

    @Test
    fun `改正文字体保留自定义的标题与页眉字体，跟随态保持跟随`() {
        val vm = ReaderViewModel(Application())

        vm.setBodyFont(File("content://fonts/a.ttf"))
        assertEquals(FollowBody, engine.currentStyle().titleFont)
        assertEquals(FollowBody, engine.currentStyle().headerFont)

        vm.setTitleFont(File("content://fonts/title.ttf"))
        vm.setHeaderFont(File("content://fonts/header.ttf"))
        vm.setBodyFont(File("content://fonts/b.ttf"))

        assertEquals(File("content://fonts/b.ttf"), engine.currentStyle().bodyFont)
        assertEquals(File("content://fonts/title.ttf"), engine.currentStyle().titleFont)
        assertEquals(File("content://fonts/header.ttf"), engine.currentStyle().headerFont)
    }

    @Test
    fun `新增参数写入口写入快照并按目录钳制`() {
        val vm = ReaderViewModel(Application())

        vm.setBodyItalic(true)
        vm.setBodyUnderline(true)
        vm.setTitleTopSpacing(500)
        vm.setTitleSegmentScale(15)
        vm.setHeaderDivider(true)
        vm.setFooterDivider(false)

        val applied = engine.currentStyle()
        assertEquals(true, applied.bodyItalic)
        assertEquals(true, applied.bodyUnderline)
        assertEquals(200, applied.titleTopSpacing)
        assertEquals(1.5f, applied.titleSegmentScale!!, 1e-6f)
        assertEquals(true, applied.headerDivider)
        assertEquals(false, applied.footerDivider)
    }

    @Test
    fun `页眉字号只写页眉`() {
        val vm = ReaderViewModel(Application())

        vm.setHeaderSize(18)

        assertEquals(18, engine.currentStyle().headerSize)
        assertNull(engine.currentStyle().footerSize)
    }

    @Test
    fun `第二期参数写入口写入快照并按目录钳制`() {
        val vm = ReaderViewModel(Application())

        vm.setBodyFullJustify(false)
        vm.setBodyBottomJustify(false)
        vm.setBodyUnderline(true)
        vm.setBodyUnderlineDashed(true)
        vm.setBodyUnderlineDashOn(9)
        vm.setBodyUnderlineDashOff(4)
        vm.setTitleSegmentDelimiter("第")
        vm.setFooterFollowHeader(false)
        vm.setFooterFont(File("content://fonts/footer.ttf"))
        vm.setFooterSize(500)
        vm.setTipContent(HEADER_LEFT_CONTENT, 5)
        vm.setTipContent(FOOTER_RIGHT_CONTENT, 6)

        val applied = engine.currentStyle()
        assertEquals(false, applied.bodyFullJustify)
        assertEquals(false, applied.bodyBottomJustify)
        assertEquals(true, applied.bodyUnderline)
        assertEquals(true, applied.bodyUnderlineDashed)
        assertEquals(9f, applied.bodyUnderlineDashOn!!, 1e-6f)
        assertEquals(4f, applied.bodyUnderlineDashOff!!, 1e-6f)
        assertEquals("第", applied.titleSegmentDelimiter)
        assertEquals(false, applied.footerFollowHeader)
        assertEquals(File("content://fonts/footer.ttf"), applied.footerFont)
        assertEquals(200, applied.footerSize)
        assertEquals(5, applied.headerLeftContent)
        assertEquals(6, applied.footerRightContent)
        // 槽位内容只写目标槽
        assertNull(applied.headerRightContent)
    }

    @Test
    fun `槽位选自定义时内容类型与模板一次写回`() {
        val vm = ReaderViewModel(Application())

        vm.setTipTemplate(FOOTER_RIGHT_CONTENT, "{BookName} {Time}")

        // 同一次 applyStyle 带上两个字段，不落「已是自定义、模板还是旧的」的中间态
        val last = engine.appliedStyles.last()
        assertEquals(TIP_CONTENT_CUSTOM, last.footerRightContent)
        assertEquals("{BookName} {Time}", last.footerRightTemplate)
        val applied = engine.currentStyle()
        assertEquals(TIP_CONTENT_CUSTOM, applied.footerRightContent)
        assertEquals("{BookName} {Time}", applied.footerRightTemplate)
        // 其它槽的类型与模板不动
        assertNull(applied.footerLeftContent)
        assertNull(applied.footerLeftTemplate)
        assertNull(applied.headerLeftTemplate)
    }
}
