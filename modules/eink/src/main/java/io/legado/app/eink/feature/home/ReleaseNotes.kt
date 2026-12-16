package io.legado.app.eink.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 发布说明 Markdown（发布流程从 updateLog.md 组装，格式受控）的解析与
 * 渲染，对齐 JBusDriver 的更新日志展示：标题分级、列表悬挂缩进、
 * 分隔线、行内粗体与可点击链接。
 *
 * 支持的语法与 [parseReleaseNotes] 的行级规则、[parseNoteInline] 的
 * 行内规则一致；不引入完整 Markdown 渲染器，标题/列表之外的写法按
 * 普通文本呈现（不聚合多行段落）。
 */

/** 行内片段：`url` 非空时为链接，`bold` 为粗体，两者都缺省为普通文本。 */
internal data class ReleaseNoteSegment(
    val text: String,
    val bold: Boolean = false,
    val url: String? = null,
)

internal sealed interface ReleaseNoteBlock {
    /** `#`~`######` 标题，[level] 为 `#` 个数。 */
    data class Heading(val level: Int, val segments: List<ReleaseNoteSegment>) : ReleaseNoteBlock

    /** `* `/`- `/`+ ` 列表行。 */
    data class Bullet(val segments: List<ReleaseNoteSegment>) : ReleaseNoteBlock

    /** `----` 水平分隔线。 */
    data object Divider : ReleaseNoteBlock

    /** 普通段落行（空行被丢弃，块间距由渲染层统一控制）。 */
    data class Paragraph(val segments: List<ReleaseNoteSegment>) : ReleaseNoteBlock
}

private val noteHeadingLine = Regex("^(#{1,6})\\s+(.*)$")
private val noteBulletLine = Regex("^[*_+\\-]\\s+(.*)$")
private val noteDividerLine = Regex("^[-*_]{3,}$")
private val noteInline = Regex("\\*\\*(.+?)\\*\\*|\\[([^]]+)]\\(([^)]*)\\)")

/** 逐行解析更新日志 Markdown；空行丢弃，分隔块间距由渲染层统一控制。 */
internal fun parseReleaseNotes(markdown: String): List<ReleaseNoteBlock> =
    markdown.lines().mapNotNull { raw ->
        val line = raw.trim()
        when {
            line.isEmpty() -> null
            noteDividerLine.matches(line) -> ReleaseNoteBlock.Divider
            else -> noteHeadingLine.find(line)?.let { match ->
                ReleaseNoteBlock.Heading(
                    level = match.groupValues[1].length,
                    segments = parseNoteInline(match.groupValues[2]),
                )
            } ?: noteBulletLine.find(line)?.let { match ->
                ReleaseNoteBlock.Bullet(parseNoteInline(match.groupValues[1]))
            } ?: ReleaseNoteBlock.Paragraph(parseNoteInline(line))
        }
    }

/**
 * 行内解析：`**粗体**` 与 `[文字](地址)`，不嵌套；空地址的链接按普通文本处理。
 */
internal fun parseNoteInline(text: String): List<ReleaseNoteSegment> {
    if (text.isEmpty()) return emptyList()
    val segments = mutableListOf<ReleaseNoteSegment>()
    var cursor = 0
    for (match in noteInline.findAll(text)) {
        if (match.range.first > cursor) {
            segments.add(ReleaseNoteSegment(text.substring(cursor, match.range.first)))
        }
        val boldText = match.groupValues[1]
        if (boldText.isNotEmpty()) {
            segments.add(ReleaseNoteSegment(boldText, bold = true))
        } else {
            segments.add(
                ReleaseNoteSegment(
                    text = match.groupValues[2],
                    url = match.groupValues[3].takeIf { it.isNotBlank() },
                )
            )
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) segments.add(ReleaseNoteSegment(text.substring(cursor)))
    return segments
}

/**
 * 更新弹层内容：标题分级、列表悬挂缩进、分隔线，链接可点击（系统浏览器
 * 打开）。字号映射沿用 E-Ink 排版阶梯（titleMedium / titleSmall /
 * labelLarge），沿用 JBusDriver 的层级关系并保持在 14sp 下限之上。
 */
@Composable
internal fun ReleaseNotesContent(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val linkColor = EInkTheme.colorScheme.primary
    val blocks = remember(markdown) { parseReleaseNotes(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(EInkSpacing.xs)) {
        blocks.forEach { block ->
            when (block) {
                ReleaseNoteBlock.Divider -> EInkHorizontalDivider()

                is ReleaseNoteBlock.Heading -> EInkText(
                    text = noteAnnotatedString(block.segments, linkColor),
                    style = when (block.level) {
                        1 -> EInkTheme.typography.titleMedium
                        2 -> EInkTheme.typography.titleSmall
                        else -> EInkTheme.typography.labelLarge
                    },
                )

                is ReleaseNoteBlock.Bullet -> Row {
                    EInkText(
                        text = "•",
                        style = EInkTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(EInkSpacing.s))
                    EInkText(
                        text = noteAnnotatedString(block.segments, linkColor),
                        style = EInkTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }

                is ReleaseNoteBlock.Paragraph -> EInkText(
                    text = noteAnnotatedString(block.segments, linkColor),
                    style = EInkTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private const val ReleaseNotesDialogTitle = "更新日志"

/** 更新日志内容区最大高度：长日志限高滚动，与宿主更新日志弹层同档。 */
internal val ReleaseNotesMaxHeight = 560.dp

/**
 * 更新日志弹框：关闭钮面板形态，内容区限高滚动，顶部与分行
 * 内边距同更新弹层。预览页与更新后首次启动共用同一实例，后续确认
 * 的样式/标题只需改这一处。
 */
@Composable
internal fun ReleaseNotesDialog(
    markdown: String,
    onDismiss: () -> Unit,
) {
    EInkDialog(
        onDismiss = onDismiss,
        title = ReleaseNotesDialogTitle,
        onClose = onDismiss,
        showActions = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = ReleaseNotesMaxHeight)
                .padding(top = EInkSpacing.m)
                .verticalScroll(rememberScrollState())
        ) {
            ReleaseNotesContent(
                markdown = markdown,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun noteAnnotatedString(
    segments: List<ReleaseNoteSegment>,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    segments.forEach { segment ->
        val url = segment.url
        when {
            url != null -> withLink(
                LinkAnnotation.Url(
                    url,
                    TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        )
                    ),
                )
            ) { append(segment.text) }

            segment.bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(segment.text)
            }

            else -> append(segment.text)
        }
    }
}
