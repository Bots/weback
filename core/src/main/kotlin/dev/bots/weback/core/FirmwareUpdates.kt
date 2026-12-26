package dev.bots.weback.core

/**
 * Samsung firmware/OTA updater packages and the pm commands that toggle them.
 *
 * Disabling is ordinary Android package state: it survives reboots and does
 * not require root to stay in effect, so the block holds even after the
 * one-root-per-boot session ends. `pm disable-user` runs from the Shizuku
 * (adb) shell; no superuser needed.
 */
object FirmwareUpdates {
    val PACKAGES = listOf(
        "com.wssyncml.dm",            // FOTA DM client
        "com.sec.android.soagent",    // software update scheduler
        "com.sec.android.fotaclient", // FOTA client
        "com.idm.fotaagent",          // FOTA agent (older builds)
    )

    enum class State { DISABLED, ENABLED, PARTIAL, UNAVAILABLE }

    /** Parse `pm list packages [-d|-e]` output into a set of package names. */
    fun packageLines(output: String): Set<String> = output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:") }
        .filter { it.isNotEmpty() }
        .toSet()

    /** OTA updaters actually present on this device, from `pm list packages` output. */
    fun installedOtaPackages(output: String): Set<String> =
        packageLines(output).intersect(PACKAGES.toSet())

    fun state(installed: Set<String>, disabled: Set<String>): State = when {
        installed.isEmpty() -> State.UNAVAILABLE
        disabled.containsAll(installed) -> State.DISABLED
        installed.any { it in disabled } -> State.PARTIAL
        else -> State.ENABLED
    }

    fun disableCommands(installed: Set<String>): List<String> =
        installed.map { "pm disable-user --user 0 $it" }

    fun enableCommands(installed: Set<String>): List<String> =
        installed.map { "pm enable $it" }
}
