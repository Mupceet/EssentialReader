package io.legado.app.eink.feature.reader.screensaver

import io.legado.app.eink.contract.ReaderPageLine
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPaintSpec
import io.legado.app.eink.contract.ReaderRuleLine
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.feature.reader.ReaderBookmarkFoldLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScreensaverFingerprintTest {

    private val settings = ReaderScreensaverSettings(
        screensaverEnabled = true,
        bookScreenSaverStyle = 5,
        illustrationEnabled = true,
        illustrationValue = "overlay2.png",
        activeLockScreenTypeValue = IREADER_LOCK_SCREEN_TYPE_READING_PROGRESS,
    )

    @Test
    fun foldLayoutOnlyMattersForBookmarkedPages() {
        val marked = request("page", bookmarked = true)
        val plain = request("page")
        val changed = marked.bookmarkFold.copy(topGapPx = 42f)
        assertNotEquals(fingerprint(marked, settings), fingerprint(marked.copy(bookmarkFold = changed), settings))
        assertEquals(fingerprint(plain, settings), fingerprint(plain.copy(bookmarkFold = changed), settings))
    }

    @Test
    fun ignoresPageVersionButReflectsVisibleContentAndSettings() {
        val request = request(text = "same page")
        val same = request(text = "same page")

        assertEquals(
            fingerprint(request, settings),
            fingerprint(same, settings),
        )
        assertNotEquals(
            fingerprint(request, settings),
            fingerprint(request(text = "next page"), settings),
        )
        assertNotEquals(
            fingerprint(request, settings),
            fingerprint(
                request,
                settings.copy(illustrationValue = "custom.png"),
            ),
        )
        assertNotEquals(
            fingerprint(request, settings),
            fingerprint(request.copyWithBookName("another book"), settings),
        )
    }

    @Test
    fun reflectsPageRuleLinesInReadingMode() {
        // 页级横线（整页文字下划线/分隔线）属于可见内容：开关或几何变化必须重绘
        val withUnderline = request(
            text = "same page",
            ruleLines = listOf(
                ReaderRuleLine(
                    left = 20f,
                    top = 108f,
                    right = 1840f,
                    bottom = 108f,
                    colorArgb = 0xff333333.toInt(),
                    widthPx = 2f,
                    dashed = false,
                    dashOnPx = 6f,
                    dashOffPx = 6f,
                ),
            ),
        )
        assertNotEquals(
            fingerprint(request(text = "same page"), settings),
            fingerprint(withUnderline, settings),
        )
        assertEquals(
            fingerprint(withUnderline, settings),
            fingerprint(
                request(text = "same page", ruleLines = withUnderline.page.ruleLines),
                settings,
            ),
        )
    }

    @Test
    fun publicationGateSkipsDuplicateUntilForcedOrReset() {
        val gate = ReaderScreensaverPublicationGate()

        assertTrue(gate.shouldPublish("a", force = false))
        gate.markPublished("a")
        assertFalse(gate.shouldPublish("a", force = false))
        assertTrue(gate.shouldPublish("a", force = true))
        assertTrue(gate.shouldPublish("b", force = false))
        gate.reset()
        assertTrue(gate.shouldPublish("a", force = false))
    }

    @Test
    fun coverModeIgnoresPagesButReflectsCoverAndBookIdentity() {
        val coverSettings = settings.copy(bookScreenSaverStyle = 2)
        val request = request(text = "same page")

        assertEquals(
            fingerprint(request, coverSettings, coverDigest = "cover-a"),
            fingerprint(
                request(text = "different page"),
                coverSettings,
                coverDigest = "cover-a",
            ),
        )
        assertNotEquals(
            fingerprint(request, coverSettings, coverDigest = "cover-a"),
            fingerprint(request, coverSettings, coverDigest = "cover-b"),
        )
        assertNotEquals(
            fingerprint(request, coverSettings, coverDigest = "cover-a"),
            fingerprint(
                request.copyWithBookAuthor("another author"),
                coverSettings,
                coverDigest = "cover-a",
            ),
        )
        assertNotEquals(
            fingerprint(request, coverSettings, coverDigest = "cover-a"),
            fingerprint(
                request.copyWithBookUrl("another url"),
                coverSettings,
                coverDigest = "cover-a",
            ),
        )
    }

    @Test
    fun reflectsTheWallpaperTargetSizeInBothModes() {
        val request = request(text = "same page")
        val coverSettings = settings.copy(bookScreenSaverStyle = 2)

        // 阅读页模式：目标画布尺寸变化（换设备/旋转）必须重发
        assertNotEquals(
            fingerprint(request, settings, targetWidthPx = 1860, targetHeightPx = 2480),
            fingerprint(request, settings, targetWidthPx = 1200, targetHeightPx = 1600),
        )
        assertEquals(
            fingerprint(request, settings, targetWidthPx = 1860, targetHeightPx = 2480),
            fingerprint(request, settings, targetWidthPx = 1860, targetHeightPx = 2480),
        )
        // 封面模式同样随目标尺寸缩放，尺寸变化必须重发
        assertNotEquals(
            fingerprint(
                request,
                coverSettings,
                coverDigest = "cover-a",
                targetWidthPx = 1860,
                targetHeightPx = 2480,
            ),
            fingerprint(
                request,
                coverSettings,
                coverDigest = "cover-a",
                targetWidthPx = 1200,
                targetHeightPx = 1600,
            ),
        )
    }

    @Test
    fun reflectsTheDisplayRotationInBothModes() {
        val request = request(text = "same page")
        val coverSettings = settings.copy(bookScreenSaverStyle = 2)

        // 0/180 两种朝向窗口尺寸相同、目标画布相同，但输出内容不同：
        // 旋转角独立入账，全局方向翻转到 180 才不会复用未旋转的旧指纹
        assertNotEquals(
            fingerprint(request, settings),
            fingerprint(request, settings, rotationDegrees = 180),
        )
        assertNotEquals(
            fingerprint(request, settings),
            fingerprint(request, settings, rotationDegrees = 90),
        )
        assertEquals(
            fingerprint(request, settings, rotationDegrees = 90),
            fingerprint(request, settings, rotationDegrees = 90),
        )
        // 封面模式同样随旋转角重发
        assertNotEquals(
            fingerprint(request, coverSettings, coverDigest = "cover-a"),
            fingerprint(
                request,
                coverSettings,
                coverDigest = "cover-a",
                rotationDegrees = 270,
            ),
        )
    }

    private fun fingerprint(
        request: ReaderScreensaverRequest,
        settings: ReaderScreensaverSettings,
        targetWidthPx: Int = 1860,
        targetHeightPx: Int = 2480,
        rotationDegrees: Int = 0,
        coverDigest: String? = null,
    ): String = ReaderScreensaverFingerprint.of(
        request = request,
        settings = settings,
        targetWidthPx = targetWidthPx,
        targetHeightPx = targetHeightPx,
        rotationDegrees = rotationDegrees,
        coverDigest = coverDigest,
    )

    private fun request(
        text: String,
        ruleLines: List<ReaderRuleLine> = emptyList(),
        bookmarked: Boolean = false,
    ): ReaderScreensaverRequest {
        val spec = ReaderPaintSpec(
            textSizePx = 40f,
            letterSpacing = 0f,
            typeface = null,
            fontVariationSettings = null,
        )
        val page = ReaderPageSnapshot(
            title = "chapter",
            readProgress = "10%",
            titleSpec = spec,
            contentSpec = spec,
            lines = listOf(
                ReaderPageLine(
                    baseY = 80f,
                    isTitle = false,
                    chunks = listOf(text),
                    x = floatArrayOf(20f),
                    chapterPositions = intArrayOf(0),
                    top = 40f,
                    bottom = 100f,
                ),
            ),
            images = emptyList(),
            ruleLines = ruleLines,
            bookmarkBadge = bookmarked,
        )
        return ReaderScreensaverRequest(
            page = page,
            chapterTitle = "chapter",
            bookName = "book",
            bookAuthor = "author",
            bookUrl = "book-url",
            pageAndTotal = "2/20 10%",
            readProgress = "10%",
            headerVisible = true,
            footerVisible = true,
            autoPlay = false,
            style = ReaderTextStyle(),
            viewportWidthPx = 1860,
            viewportHeightPx = 2480,
            density = 2f,
            colors = ReaderScreensaverColors(
                backgroundArgb = 0xffffffff.toInt(),
                textArgb = 0xff000000.toInt(),
                highlightArgb = 0xffcccccc.toInt(),
                tipArgb = 0xff222222.toInt(),
            ),
            headerTypeface = null,
            footerTypeface = null,
            imageAntiAlias = true,
            headerExtentPx = 60f,
            bookmarkFold = ReaderBookmarkFoldLayout(50f, 72f, 92f, 40f),
            footerExtentPx = 90f,
            systemBarTopInsetPx = 50f,
            systemBarBottomInsetPx = 30f,
            contentPaddingLeftPx = 0f,
            contentPaddingRightPx = 0f,
        )
    }

    private fun ReaderScreensaverRequest.copyWithBookName(name: String): ReaderScreensaverRequest =
        ReaderScreensaverRequest(
            page = page,
            chapterTitle = chapterTitle,
            bookName = name,
            bookAuthor = bookAuthor,
            bookUrl = bookUrl,
            pageAndTotal = pageAndTotal,
            readProgress = readProgress,
            headerVisible = headerVisible,
            footerVisible = footerVisible,
            autoPlay = autoPlay,
            style = style,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
            colors = colors,
            headerTypeface = headerTypeface,
            footerTypeface = footerTypeface,
            imageAntiAlias = imageAntiAlias,
            headerExtentPx = headerExtentPx,
            bookmarkFold = bookmarkFold,
            footerExtentPx = footerExtentPx,
            systemBarTopInsetPx = systemBarTopInsetPx,
            systemBarBottomInsetPx = systemBarBottomInsetPx,
            contentPaddingLeftPx = contentPaddingLeftPx,
            contentPaddingRightPx = contentPaddingRightPx,
        )

    private fun ReaderScreensaverRequest.copyWithBookAuthor(
        author: String,
    ): ReaderScreensaverRequest =
        ReaderScreensaverRequest(
            page = page,
            chapterTitle = chapterTitle,
            bookName = bookName,
            bookAuthor = author,
            bookUrl = bookUrl,
            pageAndTotal = pageAndTotal,
            readProgress = readProgress,
            headerVisible = headerVisible,
            footerVisible = footerVisible,
            autoPlay = autoPlay,
            style = style,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
            colors = colors,
            headerTypeface = headerTypeface,
            footerTypeface = footerTypeface,
            imageAntiAlias = imageAntiAlias,
            headerExtentPx = headerExtentPx,
            bookmarkFold = bookmarkFold,
            footerExtentPx = footerExtentPx,
            systemBarTopInsetPx = systemBarTopInsetPx,
            systemBarBottomInsetPx = systemBarBottomInsetPx,
            contentPaddingLeftPx = contentPaddingLeftPx,
            contentPaddingRightPx = contentPaddingRightPx,
        )

    private fun ReaderScreensaverRequest.copyWithBookUrl(
        url: String,
    ): ReaderScreensaverRequest =
        ReaderScreensaverRequest(
            page = page,
            chapterTitle = chapterTitle,
            bookName = bookName,
            bookAuthor = bookAuthor,
            bookUrl = url,
            pageAndTotal = pageAndTotal,
            readProgress = readProgress,
            headerVisible = headerVisible,
            footerVisible = footerVisible,
            autoPlay = autoPlay,
            style = style,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
            colors = colors,
            headerTypeface = headerTypeface,
            footerTypeface = footerTypeface,
            imageAntiAlias = imageAntiAlias,
            headerExtentPx = headerExtentPx,
            bookmarkFold = bookmarkFold,
            footerExtentPx = footerExtentPx,
            systemBarTopInsetPx = systemBarTopInsetPx,
            systemBarBottomInsetPx = systemBarBottomInsetPx,
            contentPaddingLeftPx = contentPaddingLeftPx,
            contentPaddingRightPx = contentPaddingRightPx,
        )
}
