package dev.bots.weback.boot

import android.content.Context
import dev.bots.weback.core.AssetManifestCodec
import dev.bots.weback.core.Trust

data class BootStage(
    val id: String,
    val label: String,
    val ok: Boolean,
    val fatal: Boolean = true,
    val detail: String = "",
)

/**
 * Verified boot chain, checked on every launch before anything can run:
 *
 *   1. manifest.json signature        (root of the artifact chain, fatal)
 *   2. every asset file vs the signed manifest hashes (fatal)
 *   3. methods.json signature         (fatal)
 *   4. profiles.json signature        (fatal)
 *   5. ledger.json signature          (community data, warn only)
 *
 * Any fatal failure leaves the toolchain unverified and ROOT disabled.
 */
object BootVerifier {
    fun run(context: Context): List<BootStage> {
        val stages = mutableListOf<BootStage>()

        val manifestBytes = readAsset(context, "manifest.json")
        val manifestSig = readAsset(context, "manifest.json.sig")
        val manifestOk = manifestBytes != null && manifestSig != null &&
            Trust.verify(manifestBytes, manifestSig.toString(Charsets.UTF_8))
        stages += BootStage("manifest", "manifest.json signature", manifestOk)

        if (!manifestOk) {
            stages += BootStage("assets", "asset files", ok = false, detail = "skipped: untrusted manifest")
            stages += catalogStage(context, "methods.json")
            stages += catalogStage(context, "profiles.json")
            stages += catalogStage(context, "ledger.json", fatal = false)
            return stages
        }

        stages += assetStage(context, manifestBytes!!)
        stages += catalogStage(context, "methods.json")
        stages += catalogStage(context, "profiles.json")
        stages += catalogStage(context, "ledger.json", fatal = false)
        return stages
    }

    private fun assetStage(context: Context, manifestBytes: ByteArray): BootStage {
        val manifest = runCatching {
            AssetManifestCodec.decode(manifestBytes.toString(Charsets.UTF_8))
        }.getOrNull() ?: return BootStage("assets", "asset files", ok = false, detail = "manifest unreadable")

        var checked = 0
        for (entry in manifest.files) {
            val bytes = readAsset(context, entry.path)
                ?: return BootStage("assets", "asset files", ok = false, detail = "${entry.path}: missing")
            if (Trust.sha256Hex(bytes) != entry.sha256.lowercase()) {
                return BootStage("assets", "asset files", ok = false, detail = "${entry.path}: hash mismatch")
            }
            checked++
        }
        return BootStage("assets", "asset files", ok = true, detail = "$checked files")
    }

    private fun catalogStage(context: Context, name: String, fatal: Boolean = true): BootStage {
        val data = readAsset(context, name)
        val sig = readAsset(context, "$name.sig")
        val ok = data != null && sig != null && Trust.verify(data, sig.toString(Charsets.UTF_8))
        return BootStage(name.substringBefore('.'), "$name signature", ok, fatal)
    }

    private fun readAsset(context: Context, path: String): ByteArray? =
        runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull()
}
