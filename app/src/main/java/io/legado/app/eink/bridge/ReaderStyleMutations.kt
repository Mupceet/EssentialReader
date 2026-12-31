package io.legado.app.eink.bridge

import io.legado.app.domain.gateway.ReadStyleBooleanKey
import io.legado.app.domain.gateway.ReadStyleFloatKey
import io.legado.app.domain.gateway.ReadStyleIntKey
import io.legado.app.domain.gateway.ReadStyleMutation
import io.legado.app.domain.gateway.ReadStyleStringKey
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderTextStyle

/** 段首缩进展开字符（宿主引擎常量，与完整模式一致）。 */
internal const val INDENT_CHAR = "　"

/**
 * ReaderTextStyle → 宿主配置 mutation 列表（纯函数，applyStyle 消费）。
 *
 * 部分写入：可空扩展字段为 null 时跳过对应键（不触碰宿主值）。
 * 字体跟随（0.8.7 起）：[ReaderFontSelection.FollowBody] 对标题 / 页眉 /
 * 页脚字体键写**空串**——宿主语义为「空 = 回落正文字体」，由引擎在排版
 * 时动态解析；此前写成正文当前路径的副本，正文换字体后跟随者不再跟随。
 * 系统预设（正文非法携带 FollowBody 同此处理）同样写空串（宿主 = 系统
 * 默认字体）。
 *
 * 不经本函数的样式字段：两端对齐、底部对齐存于全局阅读设置而非样式键，
 * 由 ReaderEngineImpl.applyStyle 经 ReadSettingsRepository 单独写入。
 */
internal fun buildStyleMutations(style: ReaderTextStyle): List<ReadStyleMutation> = buildList {
    fun int(key: ReadStyleIntKey, value: Int) = add(ReadStyleMutation.IntValue(key, value))
    fun str(key: ReadStyleStringKey, value: String) = add(ReadStyleMutation.StringValue(key, value))
    fun bool(key: ReadStyleBooleanKey, value: Boolean) =
        add(ReadStyleMutation.BooleanValue(key, value))

    int(ReadStyleIntKey.TextSize, style.textSize)
    add(ReadStyleMutation.FloatValue(ReadStyleFloatKey.LetterSpacing, style.letterSpacing))
    str(
        ReadStyleStringKey.ParagraphIndent,
        if (style.indentChars <= 0) "" else INDENT_CHAR.repeat(style.indentChars),
    )
    int(ReadStyleIntKey.LineSpacing, style.lineSpacing)
    int(ReadStyleIntKey.ParagraphSpacing, style.paragraphSpacing)
    int(ReadStyleIntKey.PaddingTop, style.paddingTop)
    int(ReadStyleIntKey.PaddingBottom, style.paddingBottom)
    int(ReadStyleIntKey.PaddingLeft, style.paddingLeft)
    int(ReadStyleIntKey.PaddingRight, style.paddingRight)
    int(ReadStyleIntKey.HeaderPaddingTop, style.headerPaddingTop)
    int(ReadStyleIntKey.HeaderPaddingBottom, style.headerPaddingBottom)
    int(ReadStyleIntKey.HeaderPaddingLeft, style.headerPaddingLeft)
    int(ReadStyleIntKey.HeaderPaddingRight, style.headerPaddingRight)
    int(ReadStyleIntKey.FooterPaddingTop, style.footerPaddingTop)
    int(ReadStyleIntKey.FooterPaddingBottom, style.footerPaddingBottom)
    int(ReadStyleIntKey.FooterPaddingLeft, style.footerPaddingLeft)
    int(ReadStyleIntKey.FooterPaddingRight, style.footerPaddingRight)

    style.titleSize?.let {
        int(ReadStyleIntKey.TitleSize, it)
        // 墨水屏侧标题字号是绝对 sp；写回时固定为绝对模式，避免宿主当前处于
        // 「相对正文」时把绝对值当成偏移量（实际字号 = 正文字号 + 标题字号）。
        bool(ReadStyleBooleanKey.TitleSizeRelative, false)
    }
    style.titleMode?.let { int(ReadStyleIntKey.TitleMode, it.coerceIn(0, 2)) }
    style.titleTopSpacing?.let { int(ReadStyleIntKey.TitleTopSpacing, it) }
    style.titleBottomSpacing?.let { int(ReadStyleIntKey.TitleBottomSpacing, it) }
    style.titleLineSpacing?.let { int(ReadStyleIntKey.TitleLineSpacingExtra, it) }
    style.bodyWeight?.let { int(ReadStyleIntKey.TextBold, weightForHost(it)) }
    style.titleWeight?.let { int(ReadStyleIntKey.TitleBold, weightForHost(it)) }

    // 整页文字下划线族 + 标题分段（0.8.1 参数总账补全，见契约总账 KDoc）
    style.bodyUnderline?.let { bool(ReadStyleBooleanKey.Underline, it) }
    style.bodyUnderlineWidth?.let { int(ReadStyleIntKey.UnderlineHeight, it) }
    style.bodyUnderlineOffset?.let { int(ReadStyleIntKey.UnderlinePadding, it) }
    style.bodyUnderlineExtend?.let { bool(ReadStyleBooleanKey.UnderlineExtend, it) }
    style.bodyUnderlineDashed?.let { bool(ReadStyleBooleanKey.DottedLine, it) }
    style.bodyUnderlineDashOn?.let { add(ReadStyleMutation.FloatValue(ReadStyleFloatKey.DottedBase, it)) }
    style.bodyUnderlineDashOff?.let { add(ReadStyleMutation.FloatValue(ReadStyleFloatKey.DottedRatio, it)) }
    style.titleSegmentMode?.let { int(ReadStyleIntKey.TitleSegType, it.coerceIn(0, 3)) }
    style.titleSegmentDistance?.let { int(ReadStyleIntKey.TitleSegDistance, it) }
    style.titleSegmentDelimiter?.let { str(ReadStyleStringKey.TitleSegFlag, it) }
    style.titleSegmentScale?.let {
        add(ReadStyleMutation.FloatValue(ReadStyleFloatKey.TitleSegScaling, it))
    }
    // 副标题间距（0.8.3 勘误入账）：钳到宿主 UI 同源值域（-30..30）
    style.titleSegmentSpacing?.let { int(ReadStyleIntKey.TitleLineSpacingSub, it.coerceIn(-30, 30)) }

    style.bodyFont?.let { str(ReadStyleStringKey.TextFont, fontPathForHost(it)) }
    style.titleFont?.let { str(ReadStyleStringKey.TitleFont, fontPathForHost(it)) }
    style.headerFont?.let { str(ReadStyleStringKey.HeaderFont, fontPathForHost(it)) }

    style.headerSize?.let { int(ReadStyleIntKey.HeaderFontSize, it) }
    style.footerSize?.let { int(ReadStyleIntKey.FooterFontSize, it) }
    // 分隔线 0.8.2 起恢复跨桥写入（目录已重新声明，snapshotStyle 读真值）
    style.headerDivider?.let { bool(ReadStyleBooleanKey.ShowHeaderLine, it) }
    style.footerDivider?.let { bool(ReadStyleBooleanKey.ShowFooterLine, it) }
    style.headerMode?.let { int(ReadStyleIntKey.HeaderMode, it.coerceIn(0, 2)) }
    style.footerVisible?.let { int(ReadStyleIntKey.FooterMode, if (it) 0 else 1) }

    style.bodyItalic?.let { bool(ReadStyleBooleanKey.TextItalic, it) }
    style.footerFont?.let { str(ReadStyleStringKey.FooterFont, fontPathForHost(it)) }

    // 0.8.7 入账：页脚跟随页眉开关 + 六个槽位内容类型（宿主 ReadTipType 同构直传）
    style.footerFollowHeader?.let { bool(ReadStyleBooleanKey.ApplyHeaderStyle, it) }
    style.headerLeftContent?.let { int(ReadStyleIntKey.TipHeaderLeft, it) }
    style.headerMiddleContent?.let { int(ReadStyleIntKey.TipHeaderMiddle, it) }
    style.headerRightContent?.let { int(ReadStyleIntKey.TipHeaderRight, it) }
    style.footerLeftContent?.let { int(ReadStyleIntKey.TipFooterLeft, it) }
    style.footerMiddleContent?.let { int(ReadStyleIntKey.TipFooterMiddle, it) }
    style.footerRightContent?.let { int(ReadStyleIntKey.TipFooterRight, it) }
    // 槽位自定义模板（0.8.7 之后新增）：宿主同构直传，只在槽位内容为「自定义」时参与渲染
    style.headerLeftTemplate?.let { str(ReadStyleStringKey.CustomTipHeaderLeft, it) }
    style.headerMiddleTemplate?.let { str(ReadStyleStringKey.CustomTipHeaderMiddle, it) }
    style.headerRightTemplate?.let { str(ReadStyleStringKey.CustomTipHeaderRight, it) }
    style.footerLeftTemplate?.let { str(ReadStyleStringKey.CustomTipFooterLeft, it) }
    style.footerMiddleTemplate?.let { str(ReadStyleStringKey.CustomTipFooterMiddle, it) }
    style.footerRightTemplate?.let { str(ReadStyleStringKey.CustomTipFooterRight, it) }
}

/**
 * 字体选择 → 宿主字体键的路径：文件字体写路径；跟随正文与系统预设都写
 * 空串（宿主：空 = 回落正文字体 / 系统默认字体）。
 */
internal fun fontPathForHost(selection: ReaderFontSelection): String = when (selection) {
    is ReaderFontSelection.File -> selection.path
    else -> ""
}

/** 字重域收口：0/1/2 预设直传（宿主下拉语义），其余钳到自定义区间 100..900。 */
internal fun weightForHost(value: Int): Int = when (value) {
    in 0..2 -> value
    else -> value.coerceIn(100, 900)
}
