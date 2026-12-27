package dev.bots.weback.core

/**
 * SELinux mode query and toggle helpers.
 *
 * The exploit flow needs permissive SELinux and the engine sets it during a
 * root session, but the mode only lives for the current boot. After rooting,
 * the user can flip back to enforcing for security (or permissive again if
 * something misbehaves) with `setenforce`, which requires a live root
 * session: it runs through `su -c` from the Shizuku shell.
 */
object SelinuxMode {
    enum class Mode { ENFORCING, PERMISSIVE, UNKNOWN }

    /** Parse `getenforce` output into a Mode. */
    fun parse(output: String): Mode = when (output.trim().uppercase()) {
        "ENFORCING" -> Mode.ENFORCING
        "PERMISSIVE" -> Mode.PERMISSIVE
        else -> Mode.UNKNOWN
    }

    /** Command that queries the current mode (run from the Shizuku shell). */
    const val QUERY_COMMAND: String = "su -c getenforce"

    /** Command that switches to the given mode (run from the Shizuku shell). */
    fun setCommand(mode: Mode): String = when (mode) {
        Mode.ENFORCING -> "su -c 'setenforce 1'"
        Mode.PERMISSIVE -> "su -c 'setenforce 0'"
        Mode.UNKNOWN -> throw IllegalArgumentException("cannot set UNKNOWN mode")
    }
}
