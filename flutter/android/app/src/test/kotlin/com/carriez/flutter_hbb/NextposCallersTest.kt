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

    @Test
    fun onlyTheAppInChargeMayTurnSupportOn() {
        // Both NextPOS and the kitchen screen installed with their own certificates: NextPOS only.
        val both = mapOf("ca.nextpos.pos" to listOf(pos), "ca.nextpos.kds" to listOf(kds))
        val certs = { p: String -> both[p] ?: emptyList() }
        assertTrue(NextposCallers.mayTurnOn(list, "ca.nextpos.pos", certs))
        assertFalse(NextposCallers.mayTurnOn(list, "ca.nextpos.kds", certs))
        // The kitchen screen alone on the device: it's in charge.
        assertTrue(NextposCallers.mayTurnOn(list, "ca.nextpos.kds") { p -> if (p == "ca.nextpos.kds") listOf(kds) else emptyList() })
        // NextPOS installed but signed by someone else doesn't count, and doesn't get in.
        val fake = { p: String -> if (p == "ca.nextpos.pos") listOf(other) else if (p == "ca.nextpos.kds") listOf(kds) else emptyList() }
        assertFalse(NextposCallers.mayTurnOn(list, "ca.nextpos.pos", fake))
        assertTrue(NextposCallers.mayTurnOn(list, "ca.nextpos.kds", fake))
        // Nobody known, or an empty list.
        assertFalse(NextposCallers.mayTurnOn(list, null, certs))
        assertFalse(NextposCallers.mayTurnOn(emptyMap(), "ca.nextpos.pos", certs))
    }

    @Test
    fun theSharedReleaseCertificateAloneLetsNoOtherAppIn() {
        // The support app is signed with NextPOS's own release certificate (owner, 2026-12-25). Any other app with that
        // certificate, the support app itself included, is still refused: the list pairs the certificate with
        // NextPOS's package name, and only NextPOS's package with it gets in.
        val sameSigner = { _: String -> listOf(pos) }
        for (app in listOf("ca.nextpos.support", "ca.nextpos.support.bench", "com.example.trial", "ca.nextpos.pos.extra")) {
            assertFalse(app, NextposCallers.isAllowed(list, app, listOf(pos)))
            assertFalse(app, NextposCallers.mayTurnOn(list, app, sameSigner))
        }
        assertTrue(NextposCallers.mayTurnOn(list, "ca.nextpos.pos", sameSigner))
    }
}
