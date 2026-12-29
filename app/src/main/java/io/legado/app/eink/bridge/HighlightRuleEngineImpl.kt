package io.legado.app.eink.bridge

import android.content.Context
import android.net.Uri
import io.legado.app.R
import io.legado.app.data.entities.HighlightRule
import io.legado.app.data.repository.HighlightRulePresets
import io.legado.app.data.repository.HighlightRuleRepository
import io.legado.app.data.repository.UploadRepository
import io.legado.app.domain.gateway.ReadStyleGateway
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleEngine
import io.legado.app.eink.contract.ReaderHighlightRuleExport
import io.legado.app.eink.contract.ReaderHighlightRuleImport
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.EXISTING
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.NEW
import io.legado.app.eink.contract.ReaderHighlightRuleSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.parseHighlightRuleImport
import io.legado.app.utils.GSON
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import splitties.init.appCtx

/**
 * 高亮规则端口实现（墨水屏「高亮规则」管理界面的数据面）。
 *
 * 数据与完整模式「排版 → 高亮规则」同库同形：读写都走 [HighlightRuleRepository]
 * 的既有口径（按当前排版名 load / save，save 负责清洗、钳制与位次），这里只做
 * 实体与模块投影的互转。导入解析与阅读页弹层共用 parseHighlightRuleImport。
 *
 * 规则是排版输入：每次落库后调 [ReaderEngineImpl.relayout]，分页缓存键含活
 * 规则哈希，重排即按新规则出页——用户回到阅读页看到的就是新效果。
 */
internal object HighlightRuleEngineImpl : ReaderHighlightRuleEngine, KoinComponent {

    private val highlightRuleRepository: HighlightRuleRepository by inject()
    private val uploadRepository: UploadRepository by inject()
    private val readStyleGateway: ReadStyleGateway by inject()

    /** [startImport] 暂存的整条规则实体，[confirmImport] 时整条入库（投影外的字段随导入保留）。 */
    private var pendingImport: List<HighlightRule> = emptyList()

    override suspend fun rules(): List<ReaderHighlightRule> = withContext(Dispatchers.IO) {
        currentEntities().map { it.toRuleProjection() }
    }

    override suspend fun profiles(): List<String> =
        readStyleGateway.currentState.items.map { it.name }.filter { it.isNotBlank() }

    override suspend fun save(rules: List<ReaderHighlightRule>): List<ReaderHighlightRule> =
        withContext(Dispatchers.IO) {
            val existing = currentEntities()
            val existingById = existing.associateBy { it.id }
            val savedIds = rules.map { it.id }.toSet()
            writeAndRelayout(
                rules.map { rule ->
                    existingById[rule.id]?.withProjection(rule)
                        ?: HighlightRule(id = rule.id).withProjection(rule)
                },
                deleteBefore = removedGlobalRules(existing, savedIds),
            )
        }

    override suspend fun startImport(source: ReaderHighlightRuleSource): ReaderHighlightRuleImport =
        withContext(Dispatchers.IO) {
            val context = appCtx
            try {
                // 与阅读页弹层同口径：预设按原样比对（只补缺失的），导入先清洗再比对
                val parsed = when (source) {
                    ReaderHighlightRuleSource.Presets -> HighlightRulePresets.rules
                    is ReaderHighlightRuleSource.Text ->
                        parseHighlightRuleImport(context, source.text.trim())
                            .map(highlightRuleRepository::sanitizeRule)
                    is ReaderHighlightRuleSource.File -> {
                        val text = context.contentResolver.openInputStream(Uri.parse(source.uri))
                            ?.use { it.reader().readText() }
                        if (text.isNullOrBlank()) {
                            throw NoStackTraceException(context.getString(R.string.wrong_format))
                        }
                        parseHighlightRuleImport(context, text.trim())
                            .map(highlightRuleRepository::sanitizeRule)
                    }
                }
                if (parsed.isEmpty()) {
                    throw NoStackTraceException(context.getString(R.string.wrong_format))
                }
                pendingImport = parsed
                // 预设只默认勾缺失的；导入默认勾新增与更新（已有且一致的让用户自己选）
                val presets = source == ReaderHighlightRuleSource.Presets
                ReaderHighlightRuleImport.Ready(
                    highlightRuleImportItems(parsed, currentEntities()) { status ->
                        if (presets) status == NEW else status != EXISTING
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingImport = emptyList()
                ReaderHighlightRuleImport.Failed(
                    e.localizedMessage ?: context.getString(R.string.error),
                )
            }
        }

    override suspend fun confirmImport(ids: List<String>): List<ReaderHighlightRule> =
        withContext(Dispatchers.IO) {
            val imported = pendingImport
                .filter { it.id in ids }
                .map(highlightRuleRepository::sanitizeRule)
            pendingImport = emptyList()
            if (imported.isEmpty()) {
                currentEntities().map { it.toRuleProjection() }
            } else {
                writeAndRelayout(mergeImportedHighlightRules(currentEntities(), imported))
            }
        }

    override fun cancelImport() {
        pendingImport = emptyList()
    }

    override suspend fun exportJson(): String = withContext(Dispatchers.IO) {
        GSON.toJson(currentEntities())
    }

    override suspend fun exportToFile(uri: String): ReaderHighlightRuleExport =
        withContext(Dispatchers.IO) {
            val context = appCtx
            val json = GSON.toJson(currentEntities())
            try {
                context.contentResolver.openOutputStream(Uri.parse(uri))?.use { output ->
                    output.bufferedWriter().use { it.write(json) }
                }
                // 流打不开时 openOutputStream 已抛 FileNotFoundException，不会走到这里的 null
                ReaderHighlightRuleExport.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                exportFailure(context, e)
            }
        }

    override suspend fun exportAsUrl(): ReaderHighlightRuleExport = try {
        withContext(Dispatchers.IO) {
            ReaderHighlightRuleExport.Link(
                uploadRepository.upload(
                    fileName = HighlightRuleRepository.backupFileName,
                    file = GSON.toJson(currentEntities()),
                    contentType = "application/json",
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        exportFailure(appCtx, e)
    }

    private fun exportFailure(context: Context, e: Exception): ReaderHighlightRuleExport.Failed =
        ReaderHighlightRuleExport.Failed(
            e.localizedMessage ?: context.getString(R.string.error)
        )

    /** 当前排版的规则实体（全局 + 绑定到当前排版的），按生效顺序。 */
    private fun currentEntities(): List<HighlightRule> =
        highlightRuleRepository.load(ReadBookConfig.durConfig.name)

    /** 整表落库后重排正文；没有在读的书（阅读会话已结束）时只落库。 */
    private fun writeAndRelayout(
        entities: List<HighlightRule>,
        deleteBefore: List<HighlightRule> = emptyList(),
    ): List<ReaderHighlightRule> {
        // 全局规则缺失时 saveForConfig 不会删（它只处理排版绑定），这里显式删除
        deleteBefore.forEach(highlightRuleRepository::delete)
        highlightRuleRepository.save(ReadBookConfig.durConfig.name, entities)
        if (ReadBook.book != null) ReaderEngineImpl.relayout()
        return currentEntities().map { it.toRuleProjection() }
    }
}
