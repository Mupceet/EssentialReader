package io.legado.app.eink.feature.reader

import android.app.Application
import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderFontSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * applyStyleChange 写回 base 回归（2026-10 缺陷）：独立字体设置页
 * （FontSettingsScreen）经外部写径直改引擎样式、不经 VM，UiState 缓存不
 * 回流——若 applyStyleChange 以缓存快照为 base，其后任意排版参数调节
 * （切页眉字号等）会把陈旧正文字体整套写回宿主，静默回滚外部修改。
 * 实测路径：当前字体 A → 字体设置页选 B → 切页眉页脚字号 → 正文回退 A、
 * 字体弹框高亮失配（recentFontPaths=B 与宿主 textFont=A 不等）。
 *
 * 端口注入经反射替换注册表 _readerEngine/_globalSettings 两个字段
 * （install 需 8 个必填端口，本测试只读写这两个）；替身见
 * [ReaderEngineFakes.kt]；Application 用 mockable stub（build.gradle
 * testOptions returnDefaultValues）。Main dispatcher 替换为
 * StandardTestDispatcher：viewModelScope 创建需要 Main，排队的防抖重排
 * 不推进即不触碰更多引擎面。
 */
class ReaderViewModelStyleBaseTest {

    private val engine = RecordingEngine()
    private val settings = FakeGlobalSettings()

    @Before
    fun setUp() {
        injectReaderEngines(engine, settings)
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        // 注册表是进程级单例：恢复未注册态，不泄漏给其他测试类
        injectReaderEngines(null, null)
    }

    @Test
    fun `外部写径换字体后调排版参数不回滚字体`() {
        val vm = ReaderViewModel(Application())
        // 先经 VM 写径选字体 A（字体弹框路径，同步 UiState 缓存）
        vm.setBodyFont(ReaderFontSelection.File("content://fonts/a.ttf"))
        // 独立字体设置页外部写径选字体 B：直改引擎、不经 VM（同 FontSettingsScreen）
        engine.applyStyle(
            ReaderFontArea.BODY.withSelection(
                engine.currentStyle(),
                ReaderFontSelection.File("content://fonts/b.ttf"),
            ),
        )
        // 外部改字体后切页眉字号（实测复现操作）
        vm.setHeaderSize(20)

        val applied = engine.appliedStyles.last()
        assertEquals(
            "content://fonts/b.ttf",
            (applied.bodyFont as ReaderFontSelection.File).path,
        )
        // 引擎侧字体保持 B（写回后反读不回退，宿主 textFont 不被污染）
        assertEquals(
            "content://fonts/b.ttf",
            (engine.currentStyle().bodyFont as ReaderFontSelection.File).path,
        )
    }

    @Test
    fun `VM 写径选字体与非字体参数调节保持既有行为`() {
        val vm = ReaderViewModel(Application())
        vm.setBodyFont(ReaderFontSelection.File("content://fonts/a.ttf"))
        assertEquals(
            "content://fonts/a.ttf",
            (engine.currentStyle().bodyFont as ReaderFontSelection.File).path,
        )
        // fallback 目录未声明 HEADER_SIZE，clampInt 原值直通
        vm.setHeaderSize(18)
        assertEquals(18, engine.currentStyle().headerSize)
    }
}
