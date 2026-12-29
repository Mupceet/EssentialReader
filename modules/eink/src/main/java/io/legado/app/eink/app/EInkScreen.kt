package io.legado.app.eink.app

import io.legado.app.eink.contract.ReaderFontArea

/**
 * E-Ink 屏幕路由定义。
 *
 * 遵循 E-Ink Design System 规范 §13: 页面切换采用 immediate replacement，
 * 使用 sealed interface + when 分支实现离散状态导航（无动画过渡）。
 */
sealed interface EInkScreen {

    /** 首页（书架/我的 双 Tab，顶部搜索框 + 底部通用操作栏） */
    data object Home : EInkScreen

    data object Search : EInkScreen

    /**
     * 书籍详情。
     *
     * @param fromReader 是否自阅读页进入：点"阅读"仅弹出详情（复用下方既有
     * 阅读页，详情不留在返回栈）；否则点"阅读"新进阅读页（详情保留在栈中，
     * 返回阅读页时可回到详情）
     */
    data class BookDetail(
        val name: String,
        val author: String,
        val bookUrl: String,
        val fromReader: Boolean = false,
    ) : EInkScreen

    /**
     * 目录。
     *
     * @param fromReader 是否自阅读页进入：选章后复用下方既有阅读页（仅弹出目录）；
     * 否则选章后替换栈顶进入阅读页（返回回到目录的上一级，如详情页）
     */
    data class Toc(val bookUrl: String, val fromReader: Boolean = false) : EInkScreen

    /** 阅读器（复用 View 版 ReadBook/ChapterProvider 渲染引擎） */
    data class Reader(val bookUrl: String) : EInkScreen

    /** 换源（跨书源搜索并切换当前书籍来源） */
    data class ChangeSource(val bookUrl: String) : EInkScreen

    /** 排版样式调试（逐级展示 EInkTheme.typography） */
    data object ThemeDebug : EInkScreen

    /** 组件预览（Design System Gallery，规范 §72：不依赖产品界面的组件验证面） */
    data object ComponentGallery : EInkScreen

    /**
     * 字体设置（并入原「字体大小」设置：顶部示例文字双预览字号与字体 +
     * 字号拖动条，底部字体文件分页列表；入口在「我的」页与阅读器字体
     * 配置弹层）。
     *
     * 两入口写径与生效流程不同，按 [fromReader] 路由分流（对齐完整模式
     * 两条字体流程）：
     * - 自阅读页进入：阅读字体，按 [area] 分流写入（正文：系统预设三档 +
     *   字体文件；标题 / 页眉 / 页脚：跟随正文 + 字体文件），
     *   点选应用后即返回阅读页（对齐原浮层点选即关的路径）；
     * - 「我的」进入：应用界面字体（完整模式「外观 → 字体」同流程同键），
     *   选完停留本页，界面字体经设置流实时生效，底栏可清除回落默认。
     */
    data class FontSettings(
        val fromReader: Boolean = false,
        val area: ReaderFontArea = ReaderFontArea.BODY,
    ) : EInkScreen

    /**
     * 备份与恢复（入口：「我的 → 备份与恢复」，引擎能力位
     * [io.legado.app.eink.contract.BackupSyncEngine.supportsWebDavManagement]
     * 开启才渲染入口）：WebDAV 五字段配置（与完整模式同一存储）+
     * 同步阅读进度开关（依赖配置生效，自「我的」迁入）+ 测试/备份/恢复
     * 手动闭环；恢复交互为恢复云端最新一份（确认层后执行）。
     */
    data object WebDavSync : EInkScreen

    /**
     * 翻页设置（入口：「我的 → 翻页设置」）：三项翻页输入统一设置面
     * ——音量键翻页/鼠标滚轮翻页开关 + 自定义翻页按键捕获式录入；
     * 预览条与生产判定同源（事件时实时读设置），滚轮与自定义键在
     * eink 模式与音量键同套全局语义（阅读页 + 各分页列表）。
     */
    data object PagingSettings : EInkScreen

    /**
     * 高亮规则管理（入口：更多排版设置 → 正文 → 高级 →「高亮规则」；宿主
     * 提供规则数据端口 [io.legado.app.eink.contract.ReaderEngine.highlightRules]
     * 时才有入口）。规则列表（启停、排序）、编辑、预设与导入导出都在本页
     * 内完成，与完整模式同一份数据；自阅读页进入，改动落库后宿主即重排，
     * 返回阅读页看到的就是新效果。
     */
    data object HighlightRules : EInkScreen
}
