package dev.bots.weback.core

/**
 * Support for devices with an unlockable bootloader (Pixel, OnePlus, Motorola,
 * Nothing, Xiaomi, and others).
 *
 * An unlocked bootloader does not need a kernel exploit: the KernelSU manager
 * patches the boot image and the user flashes it from a PC with fastboot. This
 * helper detects that case from system properties and returns the step list the
 * UI shows.
 */
data class FlashGuidance(
    val model: String,
    val oem: String,
    val steps: List<Pair<String, String>>,
)

object PixelSupport {

    fun isPixel(brand: String?, model: String?): Boolean =
        brand?.equals("google", ignoreCase = true) == true ||
            model?.startsWith("Pixel", ignoreCase = true) == true

    /**
     * ro.boot.flash.locked is 0 when the bootloader is unlocked;
     * ro.boot.verifiedbootstate is orange for the same state.
     */
    fun bootloaderUnlocked(flashLocked: String?, verifiedBootState: String?): Boolean =
        flashLocked == "0" || verifiedBootState.equals("orange", ignoreCase = true)

    private fun oemName(brand: String?, model: String?): String = when {
        brand.equals("google", ignoreCase = true) -> "Pixel"
        brand.isNullOrBlank() -> "your phone"
        brand.any { it.isUpperCase() } -> brand
        else -> brand.replaceFirstChar { it.uppercase() }
    }

    /**
     * Guidance for any device with an unlocked bootloader. Pixels get
     * Pixel-specific wording; everyone else gets the generic GKI steps
     * (init_boot.img on Android 13+, boot.img otherwise).
     */
    fun guidance(
        model: String?,
        brand: String?,
        flashLocked: String?,
        verifiedBootState: String?,
    ): FlashGuidance? {
        if (model.isNullOrBlank()) return null
        if (!bootloaderUnlocked(flashLocked, verifiedBootState)) return null
        val oem = oemName(brand, model)
        val steps = if (isPixel(brand, model)) {
            listOf(
                "Get init_boot.img" to
                    "Download the factory image for your exact build from Google and unpack init_boot.img.",
                "Patch it" to
                    "In the KernelSU manager tap Install and select the init_boot.img to patch.",
                "Flash from a PC" to
                    "adb reboot bootloader, then fastboot flash init_boot <patched>.img, then fastboot reboot.",
                "Confirm" to
                    "Open the KernelSU manager and check root. No exploit needed on an unlocked Pixel.",
            )
        } else {
            listOf(
                "Get the boot image" to
                    "Download the firmware for your exact build from the maker and unpack the boot image (init_boot.img on Android 13 and newer, boot.img otherwise).",
                "Patch it" to
                    "In the KernelSU manager tap Install and select the image to patch.",
                "Flash from a PC" to
                    "adb reboot bootloader, then fastboot flash the patched image back, then fastboot reboot.",
                "Confirm" to
                    "Open the KernelSU manager and check root. No exploit needed with an unlocked bootloader.",
            )
        }
        return FlashGuidance(model = model, oem = oem, steps = steps)
    }
}
