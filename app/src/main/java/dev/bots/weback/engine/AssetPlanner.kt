package dev.bots.weback.engine

import dev.bots.weback.core.AssetEntry
import dev.bots.weback.core.AssetManifest
import dev.bots.weback.core.Profile
import dev.bots.weback.framework.MethodSpec

object AssetPlanner {

    private val COMMON = listOf(
        "run.sh",
        "run_99491.sh",
        "run_a55.sh",
        "run_143466.sh",
        "run_43503.sh",
        "run_99284.sh",
        "run_43284.sh",
        "clean.sh",
        "verify_module.sh",
        "module-hashes.txt",
        "ksu_regrant",
    )

    private val KMI = Regex("""^(\d+)\.(\d+)\.\d+.*-android(\d+)""")

    fun plan(spec: MethodSpec?, profile: Profile?, manifest: AssetManifest): List<AssetEntry> {
        val byPath = manifest.byPath()
        // Shell-root methods are universal: no profile, syms, or module, so they
        // plan from a fixed asset list and never fall back to "deploy everything".
        if (spec != null && spec.isShellRoot()) {
            val paths = linkedSetOf<String>()
            paths += COMMON
            paths += "ipsec-setup.jar"
            if (spec.engineMode() == "43503") {
                paths += "exp43503"
                paths += "dcshell"
                paths += "dc_payload_core.bin"
            } else if (spec.engineMode() == "99284") {
                paths += "exp99284"
            }
            return paths.mapNotNull { byPath[it] }.sortedBy { it.path }
        }
        if (spec == null || profile == null) return manifest.files.sortedBy { it.path }
        val paths = linkedSetOf<String>()
        paths += COMMON
        if (spec.engineMode() == "99491") {
            paths += "99491_engine"
            paths += "99491_ko-syms.txt"
            paths += "99491-profiles/${profile.id}.profile"
            paths += "99491-profiles/${profile.id}.ko-syms.txt"
            paths += if (profile.release.startsWith("6.1.")) {
                "99491_ksu_module_6.1.bin"
            } else {
                "99491_ksu_module.bin"
            }
        } else if (spec.engineMode() == "143466") {
            paths += "143466_engine"
            paths += "endgame143466"
            paths += "143466-profiles/${profile.id}-cve143466-profile.json"
            kmi(profile.release)?.let { paths += "ksu-ko/${it}_kernelsu.ko" }
            paths += "ko-syms-${profile.release}.txt"
        } else {
            paths += "magicroot"
            paths += "libmagicroot.so"
            if (spec.id == "98260-a55") paths += "uid0"
            kmi(profile.release)?.let { paths += "ksu-ko/${it}_kernelsu.ko" }
            paths += "ko-syms-${profile.release}.txt"
            manifest.files.map { it.path }
                .filter { it.startsWith("ko-syms-${profile.release}__") }
                .forEach { paths += it }
        }
        return paths.mapNotNull { byPath[it] }.sortedBy { it.path }
    }

    fun kmi(release: String): String? =
        KMI.find(release)?.let { "android${it.groupValues[3]}-${it.groupValues[1]}.${it.groupValues[2]}" }
}
