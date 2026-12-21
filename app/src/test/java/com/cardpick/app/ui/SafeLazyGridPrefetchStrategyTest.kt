package com.cardpick.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeLazyGridPrefetchStrategyTest {

    @Test
    fun isSafePrefetchLineIndex_rejectsNegativeIndices() {
        assertFalse(isSafePrefetchLineIndex(-2))
        assertFalse(isSafePrefetchLineIndex(-1))
        assertTrue(isSafePrefetchLineIndex(0))
        assertTrue(isSafePrefetchLineIndex(12))
    }

    @Test
    fun shouldSkipPrefetchOnScroll_blocksUnknownOrNegativeTargetLines() {
        assertTrue(shouldSkipPrefetchOnScroll(delta = 12f, visibleLineIndices = emptyList()))
        assertTrue(shouldSkipPrefetchOnScroll(delta = -12f, visibleLineIndices = emptyList()))
        // Backward scroll with UnknownRow (-1) or line 0 would request line -2 or -1.
        assertTrue(shouldSkipPrefetchOnScroll(delta = 12f, visibleLineIndices = listOf(-1, 3)))
        assertTrue(shouldSkipPrefetchOnScroll(delta = 12f, visibleLineIndices = listOf(0, 3)))
        assertFalse(shouldSkipPrefetchOnScroll(delta = 12f, visibleLineIndices = listOf(1, 3)))
        // Forward scroll with UnknownRow (-1) at end is skipped; valid end proceeds.
        assertTrue(shouldSkipPrefetchOnScroll(delta = -12f, visibleLineIndices = listOf(0, -1)))
        assertFalse(shouldSkipPrefetchOnScroll(delta = -12f, visibleLineIndices = listOf(0, 2)))
    }

    @Test
    fun shouldSkipPrefetchOnVisibleItemsUpdated_rejectsEmptyOrUnknownBoundaries() {
        assertTrue(shouldSkipPrefetchOnVisibleItemsUpdated(emptyList()))
        assertTrue(shouldSkipPrefetchOnVisibleItemsUpdated(listOf(-1, 2)))
        assertTrue(shouldSkipPrefetchOnVisibleItemsUpdated(listOf(0, -1)))
        assertFalse(shouldSkipPrefetchOnVisibleItemsUpdated(listOf(0, 2)))
    }
}
