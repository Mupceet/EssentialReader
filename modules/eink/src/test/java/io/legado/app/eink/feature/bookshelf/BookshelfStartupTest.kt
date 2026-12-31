package io.legado.app.eink.feature.bookshelf

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.BookshelfCoverRefUiModel
import io.legado.app.eink.contract.BookshelfItemUiModel
import io.legado.app.eink.contract.BookshelfShelfEntryUiModel.Book
import io.legado.app.eink.contract.BookshelfShelfEntryUiModel.Group
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookshelfStartupTest {
    private fun book(id: String) = Book(
        BookshelfItemUiModel(
            bookUrl = id,
            name = id,
            author = "",
            displayAuthor = "",
            coverUrl = id,
            origin = "",
            currentChapterTitle = null,
            latestChapterTitle = null,
            unreadCount = 0,
            hasNewChapter = false,
        )
    )

    @Test fun groupsConsumeSlotsBeforeFiltering() {
        val refs = List(8) { BookshelfCoverRefUiModel("cover$it", "", null, null) }
        val entries = listOf(Group(1, "group", 8, refs), book("A"), book("B"))
        val requests = firstPageCovers(entries, 2, DpSize(100.dp, 140.dp), Density(2f))
        assertEquals(8, requests.size)
        assertEquals(setOf("A") + (0..6).map { "cover$it" }, requests.map { it.url }.toSet())
        assertEquals(200, requests.single { it.url == "A" }.widthPx)
        assertEquals(3, requests.count { it.widthPx == 96 && it.heightPx == 136 })
        assertEquals(4, requests.count { it.widthPx == 44 && it.heightPx == 64 })
    }

    @Test fun readyOnTimeoutEvenWhenIoDoesNotStopImmediately() = runTest {
        var ready = false
        launch {
            awaitLocalCovers(
                prewarm = { withContext(NonCancellable) { delay(5000) } },
                onReady = { ready = true },
            )
        }
        advanceTimeBy(FIRST_SCREEN_COVER_WAIT_MS)
        assertFalse(ready)
        runCurrent()
        assertTrue(ready)
    }

    @Test fun immediateCompletionAndFailureBothReleaseShelf() = runTest {
        var releases = 0
        awaitLocalCovers({}, { releases++ })
        awaitLocalCovers({ error("cache unavailable") }, { releases++ })
        assertEquals(2, releases)
    }

    @Test fun cancellationDoesNotReleaseAnOldShelf() = runTest {
        var released = false
        val job = launch { awaitLocalCovers({ delay(1000) }, { released = true }) }
        runCurrent()
        job.cancel()
        runCurrent()
        assertFalse(released)
    }

    @Test fun continuousRefreshPublishesProgressAndFinalState() = runTest {
        val urls = MutableStateFlow(emptySet<String>())
        val results = mutableListOf<Set<String>>()
        backgroundScope.launch { urls.batchRefreshBadges().collect { results.add(it) } }
        runCurrent()
        repeat(10) {
            urls.value = setOf(it.toString())
            advanceTimeBy(40)
        }
        assertTrue(results.any { it.isNotEmpty() })
        urls.value = emptySet()
        advanceTimeBy(200)
        assertEquals(emptySet<String>(), results.last())
        assertTrue(results.size < 10)
    }
}
