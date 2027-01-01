package dev.bots.weback.framework

import kotlinx.serialization.Serializable

@Serializable
data class MethodSpec(
    val id: String,
    val label: String,
    val cve: String? = null,
    val poc: String? = null,
    val runner: String,
    val mode: String? = null,
    val requiresProfile: Boolean = true,
    val requiresSyms: Boolean = true,
    val requiresModule: Boolean = false,
    val moduleName: String? = null,
    val notes: String = "",
    val verified: Boolean = false,
    val evidence: String? = null,
    val rootKind: String = "ksu",
) {
    fun engineMode(): String = mode ?: id

    /** ksu: full root via KernelSU endgame. shell: temp uid 0 in shell context, no su. */
    fun isShellRoot(): Boolean = rootKind == "shell"
}

object MethodRegistry {
    val methods: List<MethodSpec> = listOf(
        MethodSpec(
            id = "98260",
            label = "POSIX CPU timer UAF",
            cve = "CVE-2026-98260",
            poc = "poc_98260",
            runner = "run.sh",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "ksu-ko",
            notes = "Generic kernel path. More likely to park a zombie or panic.",
            verified = true,
            evidence = "https://github.com/woshigenm/CVE-2026-98260",
        ),
        MethodSpec(
            id = "99491",
            label = "Wacom HID UAF",
            cve = "CVE-2026-99491",
            poc = "poc_99491",
            runner = "run.sh",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "99491_ksu_module.bin",
            notes = "Wacom HID path. Preferred when a profile lists it.",
            verified = true,
            evidence = "https://github.com/gsmchen/CVE-2026-99491-SAMSUNG-S25-POC",
        ),
        MethodSpec(
            id = "98260-a55",
            label = "POSIX CPU timer UAF (Defex-aware)",
            cve = "CVE-2026-98260",
            poc = "poc_98260_a55",
            runner = "run_a55.sh",
            mode = "98260",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "ksu-ko",
            notes = "Defex-aware uid0 path. Use on profiles that list this method.",
            verified = true,
            evidence = "https://github.com/minhmc2007/CVE-2026-98260-My-A55",
        ),
        MethodSpec(
            id = "99491-s25",
            label = "Wacom HID UAF (compat)",
            cve = "CVE-2026-99491",
            poc = "poc_99491_s25",
            runner = "run.sh",
            mode = "99491",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "99491_ksu_module.bin",
            notes = "Wacom HID compat path for family profiles.",
            verified = true,
            evidence = "https://github.com/gsmchen/CVE-2026-99491-SAMSUNG-S25-POC",
        ),
        MethodSpec(
            id = "98260-s25",
            label = "POSIX CPU timer UAF (compat)",
            cve = "CVE-2026-98260",
            poc = "poc_98260_s25",
            runner = "run.sh",
            mode = "98260",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "ksu-ko",
            notes = "Generic POSIX timer compat path for family profiles.",
            verified = true,
            evidence = "https://github.com/k-o-n-t-o-r/sm-s936b-cve-2026-98260",
        ),
        MethodSpec(
            id = "143466",
            label = "IPV6_ADDRFORM stale pinet6 UAF",
            cve = "CVE-2026-143466",
            poc = "poc_143466",
            runner = "run_143466.sh",
            requiresProfile = true,
            requiresSyms = true,
            requiresModule = true,
            moduleName = "ksu-ko",
            notes = "S26U port. Overwrites modprobe_path and runs the KernelSU endgame as root.",
            verified = false,
            evidence = "https://github.com/AwesomeHyper/CVE-2026-143466",
        ),
        MethodSpec(
            id = "43503",
            label = "DirtyClone page-cache write",
            cve = "CVE-2026-43503",
            poc = "poc_43503",
            runner = "run_43503.sh",
            requiresProfile = false,
            requiresSyms = false,
            requiresModule = false,
            notes = "Universal GRO/ESP page-cache write into init's libbase. Temp uid 0 in shell context, no manager, gone on reboot.",
            verified = false,
            evidence = "https://gitlab.com/vanshsantoshi/DirtyCloneAndroid",
            rootKind = "shell",
        ),
        MethodSpec(
            id = "99284",
            label = "NFQUEUE ESP page-cache write",
            cve = "CVE-2026-99284",
            poc = "poc_99284",
            runner = "run_99284.sh",
            requiresProfile = false,
            requiresSyms = false,
            requiresModule = false,
            notes = "Universal IPsec/NFQUEUE page-cache write, libc setresuid hook resolved from ELF metadata. Temp uid 0 in shell context, no manager, gone on reboot.",
            verified = false,
            evidence = "https://gitlab.com/vanshsantoshi/cve-2026-99284-android",
            rootKind = "shell",
        ),
        MethodSpec(
            id = "43284",
            label = "Dirty Frag page-cache write",
            cve = "CVE-2026-43284",
            poc = "poc_43284",
            runner = "run_43284.sh",
            requiresProfile = true,
            requiresSyms = false,
            requiresModule = false,
            notes = "ESP in-place decrypt corrupts spliced page-cache frags (DFRoot chain, full KernelSU root). Cataloged by kernel window only, untested on every device. Samsung patched the 2026-12-05 BZL wave (6.12.69 p84ec37b); those profiles are excluded.",
            verified = false,
            evidence = "https://github.com/diabl0w/DFRoot",
        ),
    )

    val catalog: MethodCatalog = MethodCatalog(methods)

    fun byId(id: String): MethodSpec? = catalog.byId(id)

    fun ids(): List<String> = catalog.ids()

    fun register(spec: MethodSpec): List<MethodSpec> = methods + spec
}
