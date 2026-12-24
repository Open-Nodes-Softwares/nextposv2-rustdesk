package com.carriez.flutter_hbb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextposCallersTest {
    private val pos = "a".repeat(64)
    private val kds = "b".repeat(64)
    private val other = "c".repeat(64)
    private val list = NextposCallers.parse(
        """
        # comment
        ca.nextpos.pos=$pos
        ca.nextpos.kds = ${kds.uppercase().chunked(2).joinToString(":")}  # colons and capitals are fine
        bad line
        ca.nextpos.kiosk=tooshort
        """.trimIndent()
    )

    @Test
    fun parsesGoodLinesAndDropsBadOnes() {
        assertEquals(setOf("ca.nextpos.pos", "ca.nextpos.kds"), list.keys)
        assertEquals(setOf(kds), list["ca.nextpos.kds"])
        assertTrue(NextposCallers.parse("").isEmpty())
    }

    @Test
    fun anEmptyListRefusesEveryone() {
        assertFalse(NextposCallers.isAllowed(emptyMap(), "ca.nextpos.pos", listOf(pos)))
    }

    @Test
    fun onlyListedAppsWithTheirOwnCertificate() {
        assertTrue(NextposCallers.isAllowed(list, "ca.nextpos.pos", listOf(pos)))
        assertTrue(NextposCallers.isAllowed(list, "ca.nextpos.kds", listOf(kds.uppercase())))
        // Another certificate, another app's certificate, an extra signer, none, or no package.
        assertFalse(NextposCallers.isAllowed(list, "ca.nextpos.pos", listOf(other)))
        assertFalse(NextposCallers.isAllowed(list, "ca.nextpos.pos", listOf(kds)))
        assertFalse(NextposCallers.isAllowed(list, "ca.nextpos.pos", listOf(pos, other)))
        assertFalse(NextposCallers.isAllowed(list, "ca.nextpos.pos", emptyList()))
        assertFalse(NextposCallers.isAllowed(list, "com.example.app", listOf(pos)))
        assertFalse(NextposCallers.isAllowed(list, null, listOf(pos)))
    }

    @Test
    fun nextposIsInChargeWhenInstalledOtherwiseTheOneScreenApp() {
        assertEquals("ca.nextpos.pos", NextposCallers.inCharge(setOf("ca.nextpos.kds", "ca.nextpos.pos")))
        assertEquals("ca.nextpos.kds", NextposCallers.inCharge(setOf("ca.nextpos.kds")))
        assertNull(NextposCallers.inCharge(setOf("ca.nextpos.kds", "ca.nextpos.kiosk")))
        assertNull(NextposCallers.inCharge(emptySet()))
    }
}
