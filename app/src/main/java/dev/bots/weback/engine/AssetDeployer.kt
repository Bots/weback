package dev.bots.weback.engine

import android.content.Context
import dev.bots.weback.core.AssetEntry
import dev.bots.weback.core.AssetManifest
import dev.bots.weback.core.AssetManifestCodec
import dev.bots.weback.transport.ShellTransport

data class DeployResult(
    val ok: Boolean,
    val error: String = "",
    val staged: Int = 0,
    val skipped: Boolean = false,
)

object AssetDeployer {
    const val WORK = "/data/local/tmp/weback"

    fun load(context: Context): AssetManifest =
        runCatching {
            context.assets.open("manifest.json").use { stream ->
                AssetManifestCodec.decode(stream.readBytes().toString(Charsets.UTF_8))
            }
        }.getOrElse { AssetManifest() }

    fun deploy(
        context: Context,
        transport: ShellTransport,
        manifest: AssetManifest,
        entries: List<AssetEntry>,
        work: String = WORK,
    ): DeployResult {
        if (entries.isEmpty()) return DeployResult(false, "empty asset plan")
        val dir = "$work/assets"
        val names = entries.map { it.path }
        val quoted = names.joinToString(" ") { shellQuote(it) }
        val existing = transport.exec(
            "cd $dir 2>/dev/null && command -v sha256sum >/dev/null && sha256sum $quoted",
            30_000,
        )
        if (existing.exitCode == 0 && hashesMatch(existing.stdout, entries)) {
            return DeployResult(true, staged = 0, skipped = true)
        }
        val apk = context.applicationInfo.sourceDir
        val zipPaths = names.joinToString(" ") { "'assets/${it.replace("'", "'\\''")}'" }
        val tmp = "$work/assets.tmp"
        val move = names.joinToString(" && ") { path ->
            "mkdir -p \"$dir/$(dirname ${shellQuote(path)})\" && mv -f \"$tmp/assets/$path\" \"$dir/$path\""
        }
        val cmd =
            "rm -rf $tmp && mkdir -p $tmp && unzip -o '$apk' $zipPaths -d $tmp >/dev/null 2>&1 && " +
                "mkdir -p $dir && " + move + " && " +
                "chmod 755 $dir/*.sh 2>/dev/null; " +
                "for f in 99491_engine magicroot uid0 ksu_regrant libmagicroot.so; do [ -f \"$dir/\$f\" ] && chmod 755 \"$dir/\$f\"; done; " +
                "rm -rf $tmp; " +
                "cd $dir && command -v sha256sum >/dev/null && sha256sum $quoted"
        val stage = transport.exec(cmd, 60_000)
        if (stage.exitCode != 0) return DeployResult(false, "stage failed: ${stage.stderr.trim()}")
        if (!hashesMatch(stage.stdout, entries)) return DeployResult(false, "hash mismatch after stage")
        return DeployResult(true, staged = entries.size)
    }

    private fun hashesMatch(output: String, entries: List<AssetEntry>): Boolean {
        val actual = output.lineSequence()
            .mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size < 2) null else parts[1] to parts[0]
            }
            .toMap()
        return entries.all { actual[it.path] == it.sha256 }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
