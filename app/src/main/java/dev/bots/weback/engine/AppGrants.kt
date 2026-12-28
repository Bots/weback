package dev.bots.weback.engine

import android.content.Context
import dev.bots.weback.transport.ShellTransport

/**
 * Re-apply KernelSU app root grants after a soft reboot.
 *
 * The in-kernel uid policy does not survive a soft reboot, and the
 * module's own persistent copy at /data/adb/ksu/.allowlist does not
 * exist on every fork (the OneSU samsung build never writes it). So
 * the native `ksu_regrant` helper (run as root through su) works from
 * a snapshot WeBack takes itself:
 *
 *  - [snapshot] runs `ksu_regrant --snapshot` while root is live: it
 *    enumerates granted uids (GET_ALLOW_LIST), reads each app profile
 *    (GET_APP_PROFILE as the manager) and saves them to
 *    /data/local/tmp/weback/grants.bin.
 *  - [reapply] runs `ksu_regrant`, which replays the snapshot (or the
 *    module's .allowlist when present) via SET_APP_PROFILE.
 */
data class RegrantResult(
    val total: Int = 0,
    val applied: Int = 0,
    val failed: Int = 0,
    val verified: Int = 0,
    val fatal: String? = null,
) {
    val ok: Boolean get() = fatal == null && failed == 0 && total > 0

    fun summary(): String = when {
        fatal != null -> "Failed: $fatal."
        total == 0 -> "No saved grants found to re-apply."
        failed > 0 -> "Applied $applied of $total grants ($failed failed)."
        else -> "Applied $applied of $total grants."
    }
}

data class SnapshotResult(
    val total: Int = 0,
    val fatal: String? = null,
) {
    val ok: Boolean get() = fatal == null && total > 0
}

object AppGrants {
    const val ASSET = "ksu_regrant"

    /** Pure parser for the helper's GRANT_* protocol lines. */
    fun parse(output: String): RegrantResult {
        val total = Regex("GRANT_TOTAL=(\\d+)").findAll(output)
            .lastOrNull()?.groupValues[1]?.toIntOrNull() ?: 0
        val done = Regex("GRANT_DONE applied=(\\d+) failed=(\\d+)").find(output)
        val applied = done?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("GRANT_APPLIED=").findAll(output).count()
        val failed = done?.groupValues?.get(2)?.toIntOrNull()
            ?: Regex("GRANT_FAILED=").findAll(output).count()
        val verified = Regex("GRANT_VERIFIED=").findAll(output).count()
        val fatal = Regex("GRANT_FAIL=([^\\r\\n]+)").findAll(output)
            .lastOrNull()?.groupValues?.get(1)?.trim()
        return RegrantResult(total, applied, failed, verified, fatal)
    }

    /** Pure parser for the helper's SNAPSHOT_* protocol lines. */
    fun parseSnapshot(output: String): SnapshotResult {
        val total = Regex("SNAPSHOT_TOTAL=(\\d+)").findAll(output)
            .lastOrNull()?.groupValues[1]?.toIntOrNull() ?: 0
        val fatal = Regex("SNAPSHOT_FAIL=([^\\r\\n]+)").findAll(output)
            .lastOrNull()?.groupValues?.get(1)?.trim()
        return SnapshotResult(total, fatal)
    }

    private fun runHelper(
        context: Context,
        transport: ShellTransport,
        args: String,
    ): String {
        val manifest = AssetDeployer.load(context)
        val entry = manifest.byPath()[ASSET]
            ?: return "error: $ASSET missing from asset manifest"
        val deploy = AssetDeployer.deploy(context, transport, manifest, listOf(entry), RootRunner.WORK)
        if (!deploy.ok) return "error: deploy failed: ${deploy.error}"
        val result = transport.exec("su -c '${RootRunner.WORK}/assets/$ASSET$args'", 60_000)
        return result.stdout + result.stderr
    }

    /**
     * Stage the helper (if needed) and run it as root. Returns the raw
     * combined output for the log; parse it with [parse].
     */
    fun reapply(context: Context, transport: ShellTransport): String =
        runHelper(context, transport, "")

    /**
     * Save the currently live grants so [reapply] can restore them
     * after a soft reboot. Returns the raw combined output; parse it
     * with [parseSnapshot].
     */
    fun snapshot(context: Context, transport: ShellTransport): String =
        runHelper(context, transport, " --snapshot")
}
