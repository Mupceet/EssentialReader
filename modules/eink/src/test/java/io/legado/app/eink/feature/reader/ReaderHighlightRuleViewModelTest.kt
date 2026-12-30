package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleEngine
import io.legado.app.eink.contract.ReaderHighlightRuleExport
import io.legado.app.eink.contract.ReaderHighlightRuleImport
import io.legado.app.eink.contract.ReaderHighlightRuleImportItem
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus
import io.legado.app.eink.contract.ReaderHighlightRuleSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 高亮规则管理页 VM（[ReaderHighlightRuleViewModel]）。
 *
 * 端口替身 [FakeRuleEngine] 记录每一次整表提交；ReaderEngine 替身经
 * [RecordingEngine] 携带端口，注册表注入用 [injectReaderEngines]。Main 用
 * UnconfinedTestDispatcher：装载里的字体枚举切到真实 IO，回来即落状态，
 * 用真实时间轮询等待（不依赖测试调度器推进）。
 */
class ReaderHighlightRuleViewModelTest {

    private class FakeRuleEngine : ReaderHighlightRuleEngine {
        var stored = listOf(rule("a"), rule("b"), rule("c"))
        val saves = mutableListOf<List<ReaderHighlightRule>>()
        var pending: List<ReaderHighlightRule>? = null
        var cancelled = 0

        override suspend fun rules(): List<ReaderHighlightRule> = stored
        override suspend fun profiles(): List<String> = listOf("日间", "夜间")

        override suspend fun save(rules: List<ReaderHighlightRule>): List<ReaderHighlightRule> {
            saves += rules
            // 宿主口径：空 id 的新规则由宿主生成 id
            stored = rules.mapIndexed { index, r -> if (r.id.isBlank()) r.copy(id = "new$index") else r }
            return stored
        }

        override suspend fun startImport(source: ReaderHighlightRuleSource): ReaderHighlightRuleImport {
            if (source is ReaderHighlightRuleSource.Text && source.text == "bad") {
                return ReaderHighlightRuleImport.Failed("格式无效")
            }
            val items = listOf(
                item(rule("b"), ReaderHighlightRuleImportStatus.UPDATE, selected = true),
                item(rule("x"), ReaderHighlightRuleImportStatus.NEW, selected = true),
                item(rule("y"), ReaderHighlightRuleImportStatus.EXISTING, selected = false),
            )
            pending = items.map { it.rule }
            return ReaderHighlightRuleImport.Ready(items)
        }

        override suspend fun confirmImport(ids: List<String>): List<ReaderHighlightRule> {
            val imported = pending.orEmpty().filter { it.id in ids }
            pending = null
            stored = stored.map { old -> imported.firstOrNull { it.id == old.id } ?: old } +
                imported.filter { imp -> stored.none { it.id == imp.id } }
            return stored
        }

        override fun cancelImport() {
            cancelled++
            pending = null
        }

        override suspend fun exportJson(): String = "[]"

        override suspend fun exportToFile(uri: String): ReaderHighlightRuleExport =
            if (uri == "boom") ReaderHighlightRuleExport.Failed("文件不可写")
            else ReaderHighlightRuleExport.Saved

        override suspend fun exportAsUrl(): ReaderHighlightRuleExport =
            ReaderHighlightRuleExport.Link("https://example.invalid/r.json")
    }

    private val ruleEngine = FakeRuleEngine()
    private val engine = RecordingEngine(highlightRules = ruleEngine)

    @Before
    fun setUp() {
        injectReaderEngines(engine, FakeGlobalSettings())
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        injectReaderEngines(null, null)
    }

    /** 真实时间轮询等待（装载里的 IO 段落不在测试调度器上）。 */
    private fun await(timeoutMs: Long = 5000, condition: () -> Boolean) {
        var waited = 0L
        while (!condition()) {
            if (waited > timeoutMs) throw AssertionError("等待状态超时")
            runBlocking { withContext(Dispatchers.Default) { delay(10) } }
            waited += 10
        }
    }

    private fun settled(vm: ReaderHighlightRuleViewModel) {
        await { !vm.uiState.value.loading }
        await { !vm.uiState.value.busy }
    }

    private fun ids(vm: ReaderHighlightRuleViewModel) = vm.uiState.value.rules.map { it.id }

    @Test
    fun `进入即装载规则与可绑定的排版名`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        assertTrue(vm.uiState.value.supported)
        assertEquals(listOf("a", "b", "c"), ids(vm))
        assertEquals(listOf("日间", "夜间"), vm.uiState.value.profiles)
        assertEquals(0, ruleEngine.saves.size)
    }

    @Test
    fun `宿主没有规则端口时空态`() {
        injectReaderEngines(RecordingEngine(), FakeGlobalSettings())
        val vm = ReaderHighlightRuleViewModel()

        val state = vm.uiState.value
        assertFalse(state.supported)
        assertFalse(state.loading)
        assertNull(state.editing)
    }

    @Test
    fun `列表开关即时落库并替换快照，连续两次开关都保留`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.ToggleEnabled("a", false))
        vm.onIntent(HighlightRuleIntent.ToggleEnabled("c", false))
        settled(vm)

        // 两次提交各落一次，后一次套在前一次的结果上（不是拿旧表覆盖）
        assertEquals(2, ruleEngine.saves.size)
        assertEquals(listOf(false, true, false), vm.uiState.value.rules.map { it.enabled })
    }

    @Test
    fun `列表开关不进忙态，界面只刷新一次`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        // 收集开关全程的状态发射：真机上每次发射都是一次墨水屏刷新，
        // busy 置灰会让右上角动作按钮明→灰→黑闪两次
        val emissions = mutableListOf<ReaderHighlightRuleViewModel.UiState>()
        val job = CoroutineScope(Dispatchers.Main).launch { vm.uiState.collect { emissions += it } }
        val baseline = emissions.size // 起步先发当前值，截掉只统计开关带来的发射
        vm.onIntent(HighlightRuleIntent.ToggleEnabled("a", false))
        settled(vm)
        job.cancel()

        assertEquals(listOf(false, true, true), vm.uiState.value.rules.map { it.enabled })
        val toggled = emissions.drop(baseline)
        assertEquals("开关应只产生一次状态发射", 1, toggled.size)
        assertFalse("列表开关不应进入忙态", toggled.any { it.busy })
    }

    @Test
    fun `排序箭头换位，已在尽头不动`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.Move("b", up = true))
        settled(vm)
        assertEquals(listOf("b", "a", "c"), ids(vm))

        vm.onIntent(HighlightRuleIntent.Move("b", up = true))
        settled(vm)
        assertEquals(listOf("b", "a", "c"), ids(vm))

        vm.onIntent(HighlightRuleIntent.Move("c", up = false))
        settled(vm)
        assertEquals(listOf("b", "a", "c"), ids(vm))
        assertEquals(1, ruleEngine.saves.size)
    }

    @Test
    fun `新建规则：草稿改动不进列表，保存后追加并回到列表`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.New)
        val draft = vm.uiState.value.editing
        assertNotNull(draft)
        assertTrue(draft!!.isNew)
        assertEquals("", draft.rule.id)

        vm.onIntent(HighlightRuleIntent.UpdateDraft { it.copy(name = "新规则", pattern = "x+") })
        assertEquals(listOf("a", "b", "c"), ids(vm))
        assertEquals(0, ruleEngine.saves.size)

        vm.onIntent(HighlightRuleIntent.Save)
        settled(vm)

        assertNull(vm.uiState.value.editing)
        assertEquals(4, vm.uiState.value.rules.size)
        assertEquals("新规则", vm.uiState.value.rules.last().name)
        // 宿主给新规则生成了 id
        assertTrue(vm.uiState.value.rules.last().id.isNotBlank())
    }

    @Test
    fun `编辑已有规则：返回不保存，保存原位替换，没有下划线就不留线色`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)
        val noUnderline: (ReaderHighlightRule) -> ReaderHighlightRule = {
            it.copy(underlineMode = ReaderHighlightRule.UNDERLINE_NONE, underlineColor = 0xFF000000.toInt())
        }

        vm.onIntent(HighlightRuleIntent.Edit("b"))
        assertFalse(vm.uiState.value.editing!!.isNew)
        vm.onIntent(HighlightRuleIntent.UpdateDraft(noUnderline))
        // 离开编辑页不保存：列表原样
        vm.onIntent(HighlightRuleIntent.CancelEdit)
        assertEquals(0, ruleEngine.saves.size)

        vm.onIntent(HighlightRuleIntent.Edit("b"))
        vm.onIntent(HighlightRuleIntent.UpdateDraft(noUnderline))
        vm.onIntent(HighlightRuleIntent.Save)
        settled(vm)

        assertNull(vm.uiState.value.editing)
        val saved = ruleEngine.saves.single().first { it.id == "b" }
        assertEquals(ReaderHighlightRule.UNDERLINE_NONE, saved.underlineMode)
        assertNull("没有下划线时线色不保留", saved.underlineColor)
        assertEquals(listOf("a", "b", "c"), ids(vm))
    }

    @Test
    fun `删除规则即整表提交`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        // 从编辑页删除：确认后应回到列表（editing 清空）
        vm.onIntent(HighlightRuleIntent.Edit("b"))
        assertNotNull(vm.uiState.value.editing)
        vm.onIntent(HighlightRuleIntent.Delete("b"))
        settled(vm)

        assertEquals(listOf("a", "c"), ids(vm))
        assertNull(vm.uiState.value.editing)
    }

    @Test
    fun `管理多选：切换管理态清空勾选，批量删除一次提交并退出管理`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.ToggleSelecting)
        assertTrue(vm.uiState.value.selecting)
        vm.onIntent(HighlightRuleIntent.ToggleRuleSelection("a"))
        vm.onIntent(HighlightRuleIntent.ToggleRuleSelection("c"))
        assertEquals(setOf("a", "c"), vm.uiState.value.selectedRuleIds)
        // 再点一次取消勾选
        vm.onIntent(HighlightRuleIntent.ToggleRuleSelection("a"))
        assertEquals(setOf("c"), vm.uiState.value.selectedRuleIds)
        // 退出管理态清空勾选，且不改列表
        vm.onIntent(HighlightRuleIntent.ToggleSelecting)
        assertFalse(vm.uiState.value.selecting)
        assertTrue(vm.uiState.value.selectedRuleIds.isEmpty())

        vm.onIntent(HighlightRuleIntent.ToggleSelecting)
        vm.onIntent(HighlightRuleIntent.ToggleRuleSelection("a"))
        vm.onIntent(HighlightRuleIntent.ToggleRuleSelection("c"))
        vm.onIntent(HighlightRuleIntent.DeleteSelected)
        settled(vm)

        assertEquals(listOf("b"), ids(vm))
        assertFalse(vm.uiState.value.selecting)
        assertTrue(vm.uiState.value.selectedRuleIds.isEmpty())
        assertEquals(1, ruleEngine.saves.size)
    }

    @Test
    fun `编辑页的页签状态`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)
        vm.onIntent(HighlightRuleIntent.Edit("a"))

        vm.onIntent(HighlightRuleIntent.SelectPage(HighlightRuleEditPage.STYLE))
        assertEquals(HighlightRuleEditPage.STYLE, vm.uiState.value.editPage)
        vm.onIntent(HighlightRuleIntent.SelectPage(HighlightRuleEditPage.RULE))
        assertEquals(HighlightRuleEditPage.RULE, vm.uiState.value.editPage)
    }

    @Test
    fun `导入：确认清单勾选后只导入所选，取消则丢弃宿主暂存`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Presets))
        settled(vm)
        val review = vm.uiState.value.importReview
        assertNotNull(review)
        assertEquals("预设规则", review!!.title)
        assertEquals(2, vm.uiState.value.importSelectedCount)

        // 取消勾选「更新」那条，只导入新增
        vm.onIntent(HighlightRuleIntent.ToggleImportItem(0))
        assertEquals(1, vm.uiState.value.importSelectedCount)
        vm.onIntent(HighlightRuleIntent.ConfirmImport)
        settled(vm)

        assertNull(vm.uiState.value.importReview)
        assertEquals(listOf("a", "b", "c", "x"), ids(vm))

        vm.onIntent(HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Presets))
        settled(vm)
        vm.onIntent(HighlightRuleIntent.CancelImport)
        assertNull(vm.uiState.value.importReview)
        assertEquals(1, ruleEngine.cancelled)
    }

    @Test
    fun `导入解析失败不出清单，全不选后确认等于取消`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)

        vm.onIntent(HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Text("bad")))
        settled(vm)
        assertNull(vm.uiState.value.importReview)

        vm.onIntent(HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Text("[]")))
        settled(vm)
        assertNotNull(vm.uiState.value.importReview)
        vm.onIntent(HighlightRuleIntent.ToggleImportAll(false))
        assertEquals(0, vm.uiState.value.importSelectedCount)
        vm.onIntent(HighlightRuleIntent.ConfirmImport)
        assertNull(vm.uiState.value.importReview)
        assertEquals(listOf("a", "b", "c"), ids(vm))
    }

    @Test
    fun `导出失败带宿主给的文案并解除忙态，取链接成功进剪贴板`() {
        val vm = ReaderHighlightRuleViewModel()
        settled(vm)
        val messages = mutableListOf<String>()
        val copied = mutableListOf<String>()

        runBlocking {
            val messagesJob = launch(Dispatchers.Unconfined) { vm.messages.collect { messages += it } }
            val clipboardJob = launch(Dispatchers.Unconfined) { vm.clipboard.collect { copied += it } }

            vm.onIntent(HighlightRuleIntent.ExportToFile("boom"))
            await { !vm.uiState.value.busy }
            await { messages.isNotEmpty() }

            vm.onIntent(HighlightRuleIntent.ExportUrl)
            await { !vm.uiState.value.busy }
            await { copied.isNotEmpty() }

            messagesJob.cancel()
            clipboardJob.cancel()
        }

        assertFalse(vm.uiState.value.busy)
        assertEquals(listOf("导出失败：文件不可写"), messages)
        assertEquals(listOf("https://example.invalid/r.json"), copied)
    }

    companion object {
        private fun rule(id: String) = ReaderHighlightRule(id = id, name = "规则$id")

        private fun item(rule: ReaderHighlightRule, status: ReaderHighlightRuleImportStatus, selected: Boolean) =
            ReaderHighlightRuleImportItem(rule = rule, status = status, selected = selected)
    }
}
