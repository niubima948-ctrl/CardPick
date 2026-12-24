@file:Suppress("DEPRECATION")

package com.cardpick.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridPrefetchScope
import androidx.compose.foundation.lazy.grid.LazyGridPrefetchStrategy
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope
import androidx.compose.foundation.lazy.layout.PrefetchScheduler

internal fun isSafePrefetchLineIndex(lineIndex: Int): Boolean = lineIndex >= 0

internal fun shouldSkipPrefetchOnScroll(
    delta: Float,
    visibleLineIndices: List<Int>
): Boolean {
    if (visibleLineIndices.isEmpty()) return true
    val scrollingForward = delta < 0f
    return if (scrollingForward) {
        visibleLineIndices.last() < 0
    } else {
        // DefaultLazyGridPrefetchStrategy computes `visibleItemsInfo.first().row - 1` when scrolling backward.
        visibleLineIndices.first() <= 0
    }
}

internal fun shouldSkipPrefetchOnVisibleItemsUpdated(
    visibleLineIndices: List<Int>
): Boolean {
    if (visibleLineIndices.isEmpty()) return true
    return visibleLineIndices.first() < 0 || visibleLineIndices.last() < 0
}

/**
 * Workaround for Compose Foundation 1.7.3's `DefaultLazyGridPrefetchStrategy` bug:
 * during rapid scrolling with `animateItem` and full-span headers, `visibleItemsInfo` can
 * contain exiting/disappearing items whose `row`/`column` is `UnknownRow (-1)`.
 * `DefaultLazyGridPrefetchStrategy.onScroll` computes `first().row - 1 = -2` without checking,
 * causing `LazyGridSpanLayoutProvider.getLineConfiguration(-2)` to crash with either
 * `IndexOutOfBoundsException: Index -2` or `IllegalStateException: currentLine > lineIndex`.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class SafeLazyGridPrefetchStrategy(
    private val delegate: LazyGridPrefetchStrategy = LazyGridPrefetchStrategy()
) : LazyGridPrefetchStrategy {

    override val prefetchScheduler: PrefetchScheduler?
        get() = delegate.prefetchScheduler

    override fun LazyGridPrefetchScope.onScroll(delta: Float, layoutInfo: LazyGridLayoutInfo) {
        val visibleItems = layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty()) return
        val isVertical = layoutInfo.orientation == Orientation.Vertical
        val firstLine = if (isVertical) visibleItems.first().row else visibleItems.first().column
        val lastLine = if (isVertical) visibleItems.last().row else visibleItems.last().column
        val boundaryLines = if (visibleItems.size == 1) listOf(firstLine) else listOf(firstLine, lastLine)
        if (shouldSkipPrefetchOnScroll(delta, boundaryLines)) return

        val safeScope = SafeLazyGridPrefetchScope(this)
        with(delegate) {
            safeScope.onScroll(delta, layoutInfo)
        }
    }

    override fun LazyGridPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyGridLayoutInfo) {
        val visibleItems = layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty()) return
        val isVertical = layoutInfo.orientation == Orientation.Vertical
        val firstLine = if (isVertical) visibleItems.first().row else visibleItems.first().column
        val lastLine = if (isVertical) visibleItems.last().row else visibleItems.last().column
        val boundaryLines = if (visibleItems.size == 1) listOf(firstLine) else listOf(firstLine, lastLine)
        if (shouldSkipPrefetchOnVisibleItemsUpdated(boundaryLines)) return

        val safeScope = SafeLazyGridPrefetchScope(this)
        with(delegate) {
            safeScope.onVisibleItemsUpdated(layoutInfo)
        }
    }

    override fun NestedPrefetchScope.onNestedPrefetch(firstVisibleItemIndex: Int) {
        if (firstVisibleItemIndex < 0) return
        with(delegate) {
            onNestedPrefetch(firstVisibleItemIndex)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class SafeLazyGridPrefetchScope(
    private val delegate: LazyGridPrefetchScope
) : LazyGridPrefetchScope {
    override fun scheduleLinePrefetch(lineIndex: Int): List<LazyLayoutPrefetchState.PrefetchHandle> {
        if (!isSafePrefetchLineIndex(lineIndex)) return emptyList()
        return delegate.scheduleLinePrefetch(lineIndex)
    }
}
