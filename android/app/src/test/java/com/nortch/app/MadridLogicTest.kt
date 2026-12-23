package com.nortch.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.nortch.app.data.Settings
import com.nortch.app.island.KitLook
import com.nortch.app.madrid.HONOURS
import com.nortch.app.madrid.Kit
import com.nortch.app.madrid.KitIcons
import com.nortch.app.madrid.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Real Madrid design's rules: words you can read on every kit, whose icon is whose, cutting out a badge. */
class MadridLogicTest {
    @Test
    fun theNewSettingsAreSaved() {
        val s = Settings(kit = "gold", shirtName = "José", shirtNumber = "9", kitIcons = false)
        val back = Settings.fromJson(s.toJson().toString())
        assertEquals(listOf("gold", "José", "9", false), listOf(back.kit, back.shirtName, back.shirtNumber, back.kitIcons))
        val new = Settings.fromJson("{}")
        assertEquals("home", new.kit)
        assertTrue(new.kitIcons)
        // The shirt it starts with; one left empty stays empty.
        assertEquals("Cris" to "7", new.shirtName to new.shirtNumber)
        assertEquals("", Settings.fromJson(Settings(shirtName = "").toJson().toString()).shirtName)
    }

    /** Contrast between two colours, as the web's reading guidelines count it (1–21). */
    private fun contrast(a: Color, b: Color): Double {
        val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (x + 0.05) / (y + 0.05)
    }

    @Test
    fun everythingOnACardCanBeRead() {
        for (k in Kit.entries) {
            val l = KitLook.of(k.id)
            for (paper in listOf(l.paper, l.paper2)) {
                assertTrue("$k words", contrast(l.ink.main, paper) >= 7)
                assertTrue("$k quiet words", contrast(l.ink.dim, paper) >= 4.0)
                assertTrue("$k accent", contrast(l.ink.accent, paper) >= 3.8)
                assertTrue("$k remove", contrast(l.ink.bad, paper) >= 4.0)
            }
            assertTrue("$k on what's filled", contrast(l.onFill, l.fill) >= 4.0)
            assertNotNull(KitIcons.TILES[l.icons])
            assertNotNull(KitIcons.TILES[l.cardIcons])
        }
    }

    @Test
    fun phonesOwnAppsGetTheirDrawing() {
        fun same(a: String, b: String) = assertEquals(a, KitIcons.drawingFor(b, "")?.name, KitIcons.drawingFor(a, "")?.name)
        for (p in listOf("com.google.android.dialer", "com.samsung.android.dialer", "com.android.phone")) same(p, "com.android.dialer")
        for (p in listOf("com.google.android.apps.messaging", "com.samsung.android.messaging")) same(p, "com.android.mms")
        for (p in listOf("com.oppo.camera", "com.sec.android.app.camera", "com.google.android.GoogleCamera")) same(p, "com.android.camera")
        for (p in listOf("com.vivo.gallery", "com.coloros.gallery3d", "com.sec.android.gallery3d")) same(p, "com.miui.gallery")
        for (p in listOf("com.android.BBKClock", "com.google.android.deskclock", "com.sec.android.app.clockpackage", "com.coloros.alarmclock")) same(p, "com.android.deskclock")
        for (p in listOf("com.android.bbkcalculator", "com.google.android.calculator", "com.coloros.calculator")) same(p, "com.android.calculator2")
        for (p in listOf("com.vivo.weather", "com.coloros.weather2")) same(p, "com.miui.weather2")
        for (p in listOf("com.iqoo.secure", "com.coloros.phonemanager")) same(p, "com.miui.securitycenter")
        assertEquals("Phone and Contacts in one app", KitIcons.drawingFor("com.android.dialer", "")?.name, KitIcons.drawingFor("com.android.contacts", "com.android.contacts.activities.DialtactsActivity")?.name)
        for (p in listOf("com.whatsapp", "com.spotify.music", "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.instagram.android", "com.facebook.orca", "in.org.npci.upiapp", "com.google.android.apps.photos", "com.android.vending", "com.jio.myjio", "com.phonepe.app", "net.one97.paytm", "com.truecaller", "com.google.android.gm", "com.android.chrome")) {
            assertNull("$p keeps its own logo", KitIcons.drawingFor(p, ""))
        }
        assertNotNull(KitIcons.drawingFor("com.android.settings", ""))
    }

    @Test
    fun aBadgesPlainBackgroundIsCutOut() {
        val n = 60
        // A blue ring with a white middle, on white.
        fun pic(back: Int) = IntArray(n * n) { i ->
            val d = Math.hypot(i % n - 29.5, i / n - 29.5)
            if (d < 12) -1 else if (d < 24) 0xFF1B4FA0.toInt() else back
        }
        val px = pic(-1)
        assertTrue(Pictures.cutOut(px, n, n))
        assertEquals("the corner is clear", 0, px[0] ushr 24)
        assertEquals("the ring stays", 0xFF1B4FA0.toInt(), px[30 * n + 11])
        assertEquals("the white middle stays", -1, px[30 * n + 30])
        assertFalse("clear already", Pictures.cutOut(pic(0), n, n))
        val rnd = java.util.Random(1)
        assertFalse("a photo", Pictures.cutOut(IntArray(n * n) { rnd.nextInt() or (0xFF shl 24) }, n, n))
    }

    @Test
    fun honours() {
        assertEquals(15, HONOURS.first { it.name == "Champions" }.count)
        assertEquals(36, HONOURS.first { it.name == "La Liga" }.count)
        assertEquals("a cup drawn for each", HONOURS.size, HONOURS.map { it.cup }.distinct().size)
    }
}
