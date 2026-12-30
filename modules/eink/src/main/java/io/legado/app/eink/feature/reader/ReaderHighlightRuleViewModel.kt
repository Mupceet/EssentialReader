package io.legado.app.eink.feature.reader

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleEngine
import io.legado.app.eink.contract.ReaderHighlightRuleImport
import io.legado.app.eink.contract.ReaderHighlightRuleExport
import io.legado.app.eink.contract.ReaderHighlightRuleImportItem
import io.legado.app.eink.contract.ReaderHighlightRuleSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 高亮规则管理页 VM：规则列表（启停、排序）、增删改、预设与导入导出。
 *
 * 数据全经 [ReaderHighlightRuleEngine]（与完整模式「排版 → 高亮规则」同一份
 * 数据）；本 VM 只持一份列表快照和一份编辑草稿。列表里的启停、排序、删除是
 * **整表提交**，立即落库并重排正文；编辑页的改动留在草稿里，点保存才提交。
 * 宿主没有该端口（旧宿主）时 [UiState.supported] 为 false，页面只显示空态
 * （正常不会走到：入口格本身就不出现）。
 *
 * 提交串行：整表提交的输入取自最新落库的列表（互斥区内再套用本次改动），
 * 连续快速开关两条规则不会丢动作，也不会让后一次用旧表覆盖前一次。
 */
internal class ReaderHighlightRuleViewModel : ViewModel() {

    private val readerEngine = EInkEngineRegistry.readerEngine
    private val engine: ReaderHighlightRuleEngine? = readerEngine.highlightRules

    /** 编辑中的草稿：[rule] 是可改副本；[isNew] = 库里还没有这条，保存时追加。 */
    @Stable
    internal data class Draft(val rule: ReaderHighlightRule, val isNew: Boolean)

    /** 导入确认清单：[title] 区分预设与导入，[items] 的勾选随用户操作变化。 */
    @Stable
    internal data class ImportReview(
        val title: String,
        val items: List<ReaderHighlightRuleImportItem>,
    )

    @Stable
    internal data class UiState(
        val supported: Boolean = true,
        val loading: Boolean = true,
        val rules: List<ReaderHighlightRule> = emptyList(),
        /** null = 显示列表；非 null = 在编辑页。 */
        val editing: Draft? = null,
        val editPage: HighlightRuleEditPage = HighlightRuleEditPage.RULE,
        /** 导入确认清单；非 null 时盖在列表之上。 */
        val importReview: ImportReview? = null,
        /** 列表管理多选态（右上角「管理」进入）；为 true 时行点击切换勾选。 */
        val selecting: Boolean = false,
        /** 管理多选态下已勾选的规则 id。 */
        val selectedRuleIds: Set<String> = emptySet(),
        val profiles: List<String> = emptyList(),
        /** 字体文件枚举（字体格取值文案用；选择本身跳字体设置页）。 */
        val fontOptions: List<ReaderFontOption> = emptyList(),
        /** 读写进行中（编辑保存、导入、导出）：动作按钮置灰；列表开关/排序不置忙态。 */
        val busy: Boolean = false,
    ) {
        /** 导入清单里被勾选的条数。 */
        val importSelectedCount: Int
            get() = importReview?.items?.count { it.selected } ?: 0
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 一次性提示（toast 文案）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** 需要写进剪贴板的文本（分享链接）；界面层执行复制并提示。 */
    private val _clipboard = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val clipboard: SharedFlow<String> = _clipboard.asSharedFlow()

    /** 整表提交互斥：输入列表取互斥区内的最新值。 */
    private val saveMutex = Mutex()

    /** 进行中的读写数（忙态计数，归零才解除忙态）。 */
    private var inFlight = 0

    init {
        val eng = engine
        if (eng == null) {
            _uiState.update { it.copy(supported = false, loading = false) }
        } else {
            viewModelScope.launch { load(eng) }
        }
    }

    private suspend fun load(eng: ReaderHighlightRuleEngine) {
        try {
            val rules = eng.rules()
            val profiles = eng.profiles()
            // 字体枚举是阻塞 IO，失败不影响规则本身
            val fonts = withContext(Dispatchers.IO) { runCatching { readerEngine.availableFonts() } }
                .getOrDefault(emptyList())
            _uiState.update {
                it.copy(loading = false, rules = rules, profiles = profiles, fontOptions = fonts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { it.copy(loading = false) }
            _messages.tryEmit("读取规则失败：${e.localizedMessage ?: "未知错误"}")
        }
    }

    fun onIntent(intent: HighlightRuleIntent) {
        when (intent) {
            is HighlightRuleIntent.ToggleEnabled -> commit(busy = false) { rules ->
                rules.map { if (it.id == intent.id) it.copy(enabled = intent.enabled) else it }
            }
            is HighlightRuleIntent.Move -> commit(busy = false) { rules -> moved(rules, intent.id, intent.up) }
            HighlightRuleIntent.New -> openDraft(null)
            is HighlightRuleIntent.Edit -> openDraft(intent.id)
            HighlightRuleIntent.CancelEdit -> closeEditor()
            HighlightRuleIntent.Save -> saveDraft()
            is HighlightRuleIntent.Delete -> delete(intent.id)
            HighlightRuleIntent.ToggleSelecting -> _uiState.update { state ->
                state.copy(selecting = !state.selecting, selectedRuleIds = emptySet())
            }
            is HighlightRuleIntent.ToggleRuleSelection -> _uiState.update { state ->
                if (!state.selecting || state.rules.none { it.id == intent.id }) {
                    state
                } else {
                    state.copy(
                        selectedRuleIds = if (intent.id in state.selectedRuleIds) {
                            state.selectedRuleIds - intent.id
                        } else {
                            state.selectedRuleIds + intent.id
                        },
                    )
                }
            }
            HighlightRuleIntent.DeleteSelected -> deleteSelected()
            is HighlightRuleIntent.SelectPage -> _uiState.update {
                it.copy(editPage = intent.page)
            }
            is HighlightRuleIntent.UpdateDraft -> _uiState.update { state ->
                state.copy(editing = state.editing?.let { it.copy(rule = intent.change(it.rule)) })
            }

            is HighlightRuleIntent.StartImport -> startImport(intent.source)
            is HighlightRuleIntent.ToggleImportItem -> _uiState.update { state ->
                state.copy(
                    importReview = state.importReview?.let { review ->
                        review.copy(
                            items = review.items.mapIndexed { index, item ->
                                if (index == intent.index) item.copy(selected = !item.selected) else item
                            },
                        )
                    },
                )
            }
            is HighlightRuleIntent.ToggleImportAll -> _uiState.update { state ->
                state.copy(
                    importReview = state.importReview?.let { review ->
                        review.copy(items = review.items.map { it.copy(selected = intent.selected) })
                    },
                )
            }
            HighlightRuleIntent.ConfirmImport -> confirmImport()
            HighlightRuleIntent.CancelImport -> cancelImport()
            is HighlightRuleIntent.ExportToFile -> exportToFile(intent.uri)
            HighlightRuleIntent.ExportUrl -> exportUrl()
        }
    }

    // ---- 列表：启停、排序、删除 ----

    /** 把 [id] 那条往上（[up]）或往下挪一位；已在尽头不动。 */
    private fun moved(rules: List<ReaderHighlightRule>, id: String, up: Boolean): List<ReaderHighlightRule> {
        val index = rules.indexOfFirst { it.id == id }
        val target = if (up) index - 1 else index + 1
        if (index < 0 || target !in rules.indices) return rules
        return rules.toMutableList().apply { add(target, removeAt(index)) }
    }

    private fun delete(id: String) {
        commit(onDone = {
            // 删除成功即退出编辑页，回到上一级规则列表
            closeEditor()
            _messages.tryEmit("已删除规则")
        }) { rules -> rules.filter { it.id != id } }
    }

    /** 管理多选态批量删除：一次整表提交，成功后退出管理态并清空勾选。 */
    private fun deleteSelected() {
        val ids = _uiState.value.selectedRuleIds
        if (ids.isEmpty()) return
        commit(onDone = {
            _uiState.update { it.copy(selecting = false, selectedRuleIds = emptySet()) }
            _messages.tryEmit("已删除 ${ids.size} 条规则")
        }) { rules -> rules.filter { it.id !in ids } }
    }

    /**
     * 整表提交：[transform] 套用在最新落库的列表上，落库后用宿主返回的规则
     * （清洗、钳制之后的值）替换快照。提交排队执行，不丢动作。[transform]
     * 原样返回入参（同一实例）表示本次没有变化，不落库。
     *
     * [busy] = false 用于开关、排序这类行内即时操作：落库+重排期间不置忙态，
     * 行内容变化本身就是反馈，右上角动作按钮不再灰置闪烁（每次 busy 往返
     * 都是墨水屏上一次可见刷新）。并发安全不依赖 busy，由 [saveMutex] 保证。
     */
    private fun commit(
        onDone: () -> Unit = {},
        busy: Boolean = true,
        transform: (List<ReaderHighlightRule>) -> List<ReaderHighlightRule>,
    ) {
        val eng = engine ?: return
        if (busy) beginWork()
        viewModelScope.launch {
            try {
                saveMutex.withLock {
                    val current = _uiState.value.rules
                    val next = transform(current)
                    // 改动是原样返回（如排序已在尽头）：不落库
                    if (next !== current) {
                        val saved = eng.save(next)
                        _uiState.update { it.copy(rules = saved) }
                    }
                }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("保存失败：${e.localizedMessage ?: "未知错误"}")
            } finally {
                if (busy) endWork()
            }
        }
    }

    private fun beginWork() {
        inFlight++
        _uiState.update { it.copy(busy = true) }
    }

    private fun endWork() {
        inFlight--
        if (inFlight <= 0) {
            inFlight = 0
            _uiState.update { it.copy(busy = false) }
        }
    }

    // ---- 编辑 ----

    private fun openDraft(id: String?) {
        val existing = id?.let { target -> _uiState.value.rules.firstOrNull { it.id == target } }
        // 新规则的 id 留空：落库时由宿主生成
        _uiState.update {
            it.copy(
                editing = Draft(rule = existing ?: ReaderHighlightRule(id = ""), isNew = existing == null),
                editPage = HighlightRuleEditPage.RULE,
            )
        }
    }

    private fun closeEditor() {
        _uiState.update { it.copy(editing = null, editPage = HighlightRuleEditPage.RULE) }
    }

    private fun saveDraft() {
        val draft = _uiState.value.editing ?: return
        val rule = normalized(draft.rule)
        commit(onDone = {
            _uiState.update { it.copy(editing = null) }
            _messages.tryEmit("已保存规则")
        }) { rules ->
            if (draft.isNew) rules + rule else rules.map { if (it.id == rule.id) rule else it }
        }
    }

    /** 保存前的归一：没有下划线就不留线色，空白字体路径视为不替换（与宿主保存口径一致）。 */
    private fun normalized(rule: ReaderHighlightRule): ReaderHighlightRule = rule.copy(
        underlineColor = rule.underlineColor.takeIf { rule.underlineMode != ReaderHighlightRule.UNDERLINE_NONE },
        fontPath = rule.fontPath?.takeIf { it.isNotBlank() },
    )

    // ---- 预设与导入 ----

    private fun startImport(source: ReaderHighlightRuleSource) {
        val eng = engine ?: return
        beginWork()
        viewModelScope.launch {
            try {
                when (val result = eng.startImport(source)) {
                    is ReaderHighlightRuleImport.Ready -> _uiState.update {
                        it.copy(
                            importReview = ImportReview(
                                title = if (source == ReaderHighlightRuleSource.Presets) "预设规则" else "导入规则",
                                items = result.items,
                            ),
                        )
                    }
                    is ReaderHighlightRuleImport.Failed ->
                        _messages.tryEmit("导入失败：${result.message}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("导入失败：${e.localizedMessage ?: "未知错误"}")
            } finally {
                endWork()
            }
        }
    }

    private fun confirmImport() {
        val review = _uiState.value.importReview ?: return
        val ids = review.items.filter { it.selected }.map { it.rule.id }
        if (ids.isEmpty()) {
            cancelImport()
            return
        }
        val eng = engine ?: return
        beginWork()
        viewModelScope.launch {
            try {
                // 与整表提交同一把锁：导入合并与排队中的保存不互相覆盖
                val saved = saveMutex.withLock { eng.confirmImport(ids) }
                _uiState.update { it.copy(rules = saved, importReview = null) }
                _messages.tryEmit("已导入 ${ids.size} 条规则")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(importReview = null) }
                _messages.tryEmit("导入失败：${e.localizedMessage ?: "未知错误"}")
            } finally {
                endWork()
            }
        }
    }

    private fun cancelImport() {
        engine?.cancelImport()
        _uiState.update { it.copy(importReview = null) }
    }

    // ---- 导出 ----

    private fun exportToFile(uri: String) {
        val eng = engine ?: return
        beginWork()
        viewModelScope.launch {
            try {
                when (val result = eng.exportToFile(uri)) {
                    ReaderHighlightRuleExport.Saved -> _messages.tryEmit("已导出到文件")
                    is ReaderHighlightRuleExport.Failed ->
                        _messages.tryEmit("导出失败：${result.message}")
                    // 导出到文件不会产出链接
                    is ReaderHighlightRuleExport.Link -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("导出失败：${e.localizedMessage ?: "未知错误"}")
            } finally {
                endWork()
            }
        }
    }

    private fun exportUrl() {
        val eng = engine ?: return
        beginWork()
        viewModelScope.launch {
            try {
                when (val result = eng.exportAsUrl()) {
                    is ReaderHighlightRuleExport.Link -> _clipboard.tryEmit(result.url)
                    is ReaderHighlightRuleExport.Failed ->
                        _messages.tryEmit("上传失败：${result.message}")
                    // 取链接不会落文件
                    ReaderHighlightRuleExport.Saved -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("上传失败：${e.localizedMessage ?: "未知错误"}")
            } finally {
                endWork()
            }
        }
    }
}

/** 高亮规则管理页的用户动作，统一经 [ReaderHighlightRuleViewModel.onIntent] 分发。 */
internal sealed interface HighlightRuleIntent {
    /** 列表行的开关：立即落库。 */
    data class ToggleEnabled(val id: String, val enabled: Boolean) : HighlightRuleIntent

    /** 排序箭头：整行上移 / 下移一位。 */
    data class Move(val id: String, val up: Boolean) : HighlightRuleIntent

    data object New : HighlightRuleIntent
    data class Edit(val id: String) : HighlightRuleIntent

    /** 离开编辑页，不保存（与完整模式规则弹层一致：返回即放弃）。 */
    data object CancelEdit : HighlightRuleIntent
    data object Save : HighlightRuleIntent
    data class Delete(val id: String) : HighlightRuleIntent

    /** 进入 / 退出列表管理多选态（退出时清空勾选）。 */
    data object ToggleSelecting : HighlightRuleIntent

    /** 管理多选态下切换某条规则的勾选。 */
    data class ToggleRuleSelection(val id: String) : HighlightRuleIntent

    /** 批量删除管理多选态下已勾选的规则。 */
    data object DeleteSelected : HighlightRuleIntent

    data class SelectPage(val page: HighlightRuleEditPage) : HighlightRuleIntent

    /** 改草稿的一个字段；不在编辑页时忽略。 */
    class UpdateDraft(val change: (ReaderHighlightRule) -> ReaderHighlightRule) : HighlightRuleIntent

    data class StartImport(val source: ReaderHighlightRuleSource) : HighlightRuleIntent
    data class ToggleImportItem(val index: Int) : HighlightRuleIntent
    data class ToggleImportAll(val selected: Boolean) : HighlightRuleIntent
    data object ConfirmImport : HighlightRuleIntent
    data object CancelImport : HighlightRuleIntent
    data class ExportToFile(val uri: String) : HighlightRuleIntent
    data object ExportUrl : HighlightRuleIntent
}
