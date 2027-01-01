package dev.bots.weback.framework

object Preflight {
    fun check(target: DeviceTarget, method: MethodSpec): List<String> = buildList {
        if (target.model.isBlank()) add("model missing")
        if (target.device.isBlank()) add("device missing")
        if (target.kernelRelease.isBlank()) add("kernel release missing")
        if (method.requiresProfile && target.profileId == null) add("profile missing")
        if (method.requiresSyms && target.kernelRelease.isBlank()) add("kernel release missing for syms")
        if (method.requiresModule && target.managerPackage == null) add("manager missing")
        if (!target.shizukuGranted) add("shizuku permission not granted")
        if (!target.selinuxEnforcing) add("selinux not enforcing")
        if (method.rootKind == "ksu") {
            if (!target.tracefsAvailable) add("tracefs unavailable")
            if (!target.slabinfoReadable) add("slabinfo unreadable")
        }
    }
}
