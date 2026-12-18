package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XmpPendingSyncTest {

    @Test
    fun `restoreUnsyncedKeys intersects persisted keys with live scanned card keys`() {
        val persisted = setOf("DSC00001.JPG|1000", "DSC00002.JPG|2000", "OLD_CARD.JPG|3000")
        val scanned = setOf("DSC00001.JPG|1000", "DSC00003.JPG|4000", "DSC00002.JPG|2000")

        val restored = restoreUnsyncedKeys(persisted, scanned)

        assertEquals(setOf("DSC00001.JPG|1000", "DSC00002.JPG|2000"), restored)
    }

    @Test
    fun `restoreUnsyncedKeys returns empty when persisted or scanned is empty`() {
        assertTrue(restoreUnsyncedKeys(emptySet(), setOf("A.JPG|1")).isEmpty())
        assertTrue(restoreUnsyncedKeys(setOf("A.JPG|1"), emptySet()).isEmpty())
        assertTrue(restoreUnsyncedKeys(setOf("A.JPG|1"), setOf("B.JPG|2")).isEmpty())
    }
}
