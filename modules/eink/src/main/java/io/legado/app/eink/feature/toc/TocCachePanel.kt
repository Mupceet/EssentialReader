package io.legado.app.eink.feature.toc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.content.einkVerticalScroll
import io.legado.app.eink.designsystem.control.EInkCloseButton
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 目录页顶栏/底部操作栏高度（与 DS 全局顶/底栏一致；带文本形态栏高不变）。 */
private val BarHeight = 56.dp

/**
 * 顶栏总占位（含底部分隔线 1dp）：缓存面板期顶栏保持可见（阅读页缓存
 * 面板 keepsTopBar 同口径），覆盖层据此避让。
 */
internal val TocTopBarInset = BarHeight + 1.dp

/**
 * 底部操作栏总占位（含顶部分隔线 1dp）：面板据此避让，操作栏在面板期
 * 保持可见可点（阅读页 ReaderBottomBarInset 同口径）。
 */
internal val TocBottomBarInset = BarHeight + 1.dp

/**
 * 目录页缓存面板（目录 Tab 顶栏「缓存」进入）。
 *
 * 呈现与阅读页缓存面板**同位规格**（阅读页 ReaderMenus 的面板容器 +
 * ReaderCachePanel）：底部面板 = 通宽分隔线 + 标题行（标题 + × 关闭）+
 * 通宽分隔线 + 满宽选项行，零动画直接出现/消失；四选项文案、行高 48dp、
 * 行内边距与阅读页一致，**两侧修改须同步**。feature 内自持而非共享组件
 * 是模块既有形态（书架分组/样式面板同构）：阅读页容器带「收起到干净
 * 阅读界面」的阅读页特定语义（背景点击一次收起面板与菜单两层），目录页
 * 背景点击只收本面板。
 *
 * 避让（与阅读页缓存面板同口径）：覆盖层整体避开顶栏与底部操作栏占位
 * （[TocTopBarInset] / [TocBottomBarInset]）——面板卡与背景点击层都落在
 * 两栏之间，面板底部贴操作栏上缘，两栏面板期保持可见可点。
 *
 * 缓存动作语义（发起侧见 [TocViewModel.cacheChapters]）：点选项即收起
 * 面板并从当前阅读章起向后缓存；本地书/章节未就绪时入口已在顶栏置灰，
 * 面板只从可用入口进入。
 *
 * 层级：根 Box 全屏覆盖后按上述避让收拢；系统返回收起由 Route 的
 * BackHandler 承担（蒙层内组合优先于 Route 链，与阅读页蒙层同口径）。
 */
@Composable
internal fun TocCachePanel(
    onClose: () -> Unit,
    onBackdropClick: () -> Unit,
    onCache: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 面板与背景点击层都落在顶栏与底部操作栏之间：两栏保持可见
            // 可点（背景点击层不再盖住栏区，栏上点按直达栏动作）
            .padding(top = TocTopBarInset, bottom = TocBottomBarInset)
    ) {
        // 背景点击层：收起面板（目录页无「干净界面」第二层，与 × 同效）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .einkClickable(
                    role = Role.Button,
                    onClickLabel = "收起缓存面板",
                    onClick = onBackdropClick,
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(EInkTheme.colorScheme.surface)
                // 消费面板内空白处点击，避免透传到关闭层
                .einkClickable(onClick = {}),
        ) {
            EInkHorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EInkText(
                    text = "缓存",
                    style = EInkTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                EInkCloseButton(onClose = onClose)
            }
            EInkHorizontalDivider()
            // 选项行满宽（容器不加横向内边距，行自管内容内边距，与阅读页
            // 缓存面板同口径）；einkVerticalScroll 仅小屏兜底——目录页缓存
            // 面板固定四行，正常高度下不出滚动
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .einkVerticalScroll()
                    .padding(vertical = EInkSpacing.s),
            ) {
                TocCacheOptionRow(label = "缓存后 50 章") { onCache(50) }
                TocCacheOptionRow(label = "缓存后 100 章") { onCache(100) }
                TocCacheOptionRow(label = "缓存后 200 章") { onCache(200) }
                TocCacheOptionRow(label = "缓存全本") { onCache(CACHE_ALL) }
            }
        }
    }
}

/**
 * 选项行（整行点击，按压反色）：与阅读页缓存面板选项行同位——行高固定
 * 48dp，内边距为标签左缘 16dp（m）、内容右缘 24dp（m+s）。委托 DS
 * [EInkListItem]。
 */
@Composable
private fun TocCacheOptionRow(label: String, onClick: () -> Unit) {
    EInkListItem(
        headline = label,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        contentPadding = PaddingValues(start = EInkSpacing.m, end = EInkSpacing.m + EInkSpacing.s),
    )
}
