package dev.bots.weback.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelTest {

    @Test
    fun detectsPixelByBrandOrModel() {
        assertTrue(PixelSupport.isPixel("google", "Pixel 7"))
        assertTrue(PixelSupport.isPixel(null, "Pixel 7 Pro"))
        assertTrue(PixelSupport.isPixel("Google", "panther"))
        assertFalse(PixelSupport.isPixel("samsung", "SM-S948U"))
        assertFalse(PixelSupport.isPixel(null, null))
    }

    @Test
    fun detectsUnlockedBootloader() {
        assertTrue(PixelSupport.bootloaderUnlocked("0", "orange"))
        assertTrue(PixelSupport.bootloaderUnlocked("0", null))
        assertTrue(PixelSupport.bootloaderUnlocked("1", "orange"))
        assertFalse(PixelSupport.bootloaderUnlocked("1", "green"))
        assertFalse(PixelSupport.bootloaderUnlocked(null, null))
    }

    @Test
    fun guidanceOnlyForUnlockedPixels() {
        val ok = PixelSupport.guidance("Pixel 7", "google", "0", "orange")
        assertEquals("Pixel 7", ok?.model)
        assertEquals("Pixel", ok?.oem)
        assertEquals(4, ok?.steps?.size)
        assertNull(PixelSupport.guidance("Pixel 7", "google", "1", "green"))
        assertNull(PixelSupport.guidance("SM-S948U", "samsung", "1", "green"))
    }

    @Test
    fun stepsMentionInitBootAndFastboot() {
        val steps = PixelSupport.guidance("Pixel 7", "google", "0", "orange")?.steps.orEmpty()
        val text = steps.joinToString(" ") { it.first + " " + it.second }
        assertTrue("init_boot" in text)
        assertTrue("fastboot flash init_boot" in text)
    }

    @Test
    fun otherUnlockableBrandsGetGenericGuidance() {
        val oneplus = PixelSupport.guidance("CPH2551", "OnePlus", "0", "orange")
        assertEquals("OnePlus", oneplus?.oem)
        assertEquals(4, oneplus?.steps?.size)
        val text = oneplus?.steps.orEmpty().joinToString(" ") { it.first + " " + it.second }
        assertTrue("init_boot.img" in text)
        assertTrue("fastboot" in text)

        val moto = PixelSupport.guidance("moto g play", "motorola", null, "orange")
        assertEquals("Motorola", moto?.oem)
        assertEquals(4, moto?.steps?.size)
    }

    @Test
    fun lockedNonPixelGetsNothing() {
        assertNull(PixelSupport.guidance("CPH2551", "OnePlus", "1", "green"))
        assertNull(PixelSupport.guidance(null, "google", "0", "orange"))
    }
}
