package dev.bots.weback.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import dev.bots.weback.R
import dev.bots.weback.boot.BootStage
import dev.bots.weback.boot.BootVerifier
import dev.bots.weback.core.Trust
import dev.bots.weback.core.FirmwareUpdates
import dev.bots.weback.core.LedgerCodec
import dev.bots.weback.core.LedgerEntry
import dev.bots.weback.core.LedgerMerger
import dev.bots.weback.core.MatchResult
import dev.bots.weback.core.FlashGuidance
import dev.bots.weback.core.PixelSupport
import dev.bots.weback.core.Profile
import dev.bots.weback.core.SelinuxMode
import dev.bots.weback.core.ProfileCatalog
import dev.bots.weback.core.ProfileCatalogCodec
import dev.bots.weback.core.ProfileMatcher
import dev.bots.weback.data.Ledger
import dev.bots.weback.data.RemoteData
import dev.bots.weback.device.DeviceSnapshot
import dev.bots.weback.device.DeviceSnapshotReader
import dev.bots.weback.engine.AppGrants
import dev.bots.weback.engine.RootRunner
import dev.bots.weback.framework.DeviceTarget
import dev.bots.weback.framework.GitHubSource
import dev.bots.weback.framework.MethodCatalog
import dev.bots.weback.framework.MethodCatalogCodec
import dev.bots.weback.framework.MethodRegistry
import dev.bots.weback.framework.MethodSpec
import dev.bots.weback.framework.OutcomeClassifier
import dev.bots.weback.framework.RootFramework
import dev.bots.weback.framework.TestOutcome
import dev.bots.weback.managers.InstalledManager
import dev.bots.weback.managers.ManagerDetector
import dev.bots.weback.transport.ShizukuGate
import dev.bots.weback.transport.ShizukuState
import dev.bots.weback.transport.ShizukuTransport
import rikka.shizuku.Shizuku

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7CFFB2),
    onPrimary = Color(0xFF04130A),
    background = Color(0xFF070B10),
    surface = Color(0xFF10161F),
    surfaceVariant = Color(0xFF172230),
    onSurface = Color(0xFFEAF2F8),
    onSurfaceVariant = Color(0xFF8FA3B8),
    error = Color(0xFFFF7A7A),
)

private val Amber = Color(0xFFF5B74A)
private val Mint = Color(0xFF7CFFB2)
private val Sky = Color(0xFF8AB4F8)
private val Red = Color(0xFFFF7A7A)

// Samsung builds that received the 2026-12-05 DirtyFrag fix-chain backport
// (symbol-verified on S948BXXS7BZL3 6.12.69 p84ec37b and S741BXXS4AZL2
// 6.6.127: esp_input/esp6_input test SKBFL_SHARED_FRAG). The ESP
// page-cache methods (43284/43503/99284) cannot work on these.
private val DirtyFragPatchedProfiles = setOf(
    "S942USQS7BZL5",
    "S947USQS7BZL5",
    "S948BXXS7BZL3",
    "S948NKSS7BZL5",
    "S948USQS7BZL3",
    "S948USQS7BZL5",
    "S942BXXS7BZL3",
    "S741USQS4AZL3",
    "S741BXXS4AZL2",
)

/**
 * Root run state lives outside the composition so an in-flight run and its log
 * survive rotation. Process death still resets it; the poll loop re-detects
 * live root after that.
 */
private object RootRunState {
    var running by mutableStateOf(false)
    var log by mutableStateOf("")
    var stage by mutableStateOf("")
    var check by mutableStateOf("")
    var checking by mutableStateOf(false)
    var live by mutableStateOf(false)
}

@Composable
fun WeBackTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content,
    )
}

@Composable
fun WeBackApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("weback", Context.MODE_PRIVATE) }
    val bootStages = remember { BootVerifier.run(context) }
    val verifiedBoot = bootStages.none { !it.ok && it.fatal }
    var bootDone by remember { mutableStateOf(false) }
    if (!bootDone) {
        BootSequenceScreen(bootStages, onDone = { bootDone = true })
        return
    }
    var disclaimerAgreed by remember {
        mutableStateOf(prefs.getBoolean("disclaimer_agreed", false))
    }
    if (!disclaimerAgreed) {
        DisclaimerModal(onAgree = {
            prefs.edit().putBoolean("disclaimer_agreed", true).apply()
            disclaimerAgreed = true
        })
        return
    }
    var showSplash by remember { mutableStateOf(!prefs.getBoolean("splash_seen", false)) }
    if (showSplash) {
        SplashScreen(onContinue = {
            prefs.edit().putBoolean("splash_seen", true).apply()
            showSplash = false
        })
        return
    }
    var welcomeSeen by remember {
        mutableStateOf(prefs.getBoolean("welcome_seen", false))
    }
    val device = remember { DeviceSnapshotReader.read() }
    var catalog by remember { mutableStateOf(loadBundledProfiles(context)) }
    var methodCatalog by remember { mutableStateOf(loadBundledMethods(context)) }
    var dataSource by remember { mutableStateOf("bundled") }
    var remoteLedgerEntries by remember { mutableStateOf<List<LedgerEntry>>(emptyList()) }
    LaunchedEffect(Unit) {
        Thread {
            val remoteMethods = verifiedRemote(
                "methods.json",
                MethodCatalogCodec::decode,
            )
            val remoteProfiles = verifiedRemote(
                "profiles.json",
                ProfileCatalogCodec::decode,
            )
            val remoteLedger = verifiedRemote(
                "ledger.json",
                LedgerCodec::decode,
            )?.entries
            if (remoteMethods != null) {
                methodCatalog = remoteMethods
                dataSource = "github:${GitHubSource.DEFAULT_REPO}"
            }
            if (remoteProfiles != null) {
                catalog = remoteProfiles
            }
            if (remoteLedger != null) {
                remoteLedgerEntries = remoteLedger
            }
        }.start()
    }
    val match = remember(catalog, device) {
        catalog?.let {
            ProfileMatcher(it).match(
                device.kernelRelease,
                device.model,
                device.device,
                device.kernelVersion,
            )
        }
    }
    var pickedProfile by remember { mutableStateOf<Profile?>(null) }
    val effectiveMatch: MatchResult? = pickedProfile?.let {
        MatchResult.Match(it, "manual pick")
    } ?: match
    val plannedMethods = remember(effectiveMatch, methodCatalog) {
        val planned = when (effectiveMatch) {
            is MatchResult.Match -> RootFramework.plan(
                effectiveMatch.profile.methods,
                effectiveMatch.profile.verifiedMethods,
                catalog = methodCatalog,
            ).map { it.method.id }
            else -> methodCatalog.methods.map { it.id }
        }
        // Universal shell-root methods run on almost any phone, so offer them
        // by default. Skip them on the patched 2026-12-05 BZL wave: Samsung
        // backported the DirtyFrag ESP fix chain into those kernels, so the
        // page-cache shell-root writes cannot work there.
        val matchedProfile = (effectiveMatch as? MatchResult.Match)?.profile
        val dirtyFragPatched = matchedProfile != null && matchedProfile.id in DirtyFragPatchedProfiles
        planned + (if (dirtyFragPatched) emptyList() else methodCatalog.methods
            .filter { it.isShellRoot() && it.id !in planned }
            .map { it.id })
    }
    var selectedMethod by remember(plannedMethods) {
        mutableStateOf(plannedMethods.firstOrNull() ?: "99491")
    }
    val profileId = (effectiveMatch as? MatchResult.Match)?.profile?.id
    val ledger = remember { Ledger(context) }
    var ledgerEntries by remember { mutableStateOf(ledger.load()) }
    val allLedgerEntries = remember(ledgerEntries, remoteLedgerEntries) {
        LedgerMerger.merge(ledgerEntries, remoteLedgerEntries)
    }
    val verifiedHere = allLedgerEntries.any {
        it.verified && it.model == device.model && it.kernelRelease == device.kernelRelease
    }
    val verifiedForMethod = allLedgerEntries.any {
        it.verified && it.model == device.model &&
            it.kernelRelease == device.kernelRelease &&
            it.method == selectedMethod
    }
    val verifiedPhones = remember(allLedgerEntries) {
        allLedgerEntries
            .filter { it.verified }
            .sortedBy { it.model }
            .distinctBy { "${it.model}|${it.kernelRelease}|${it.method}" }
    }
    val shouldWorkProfiles = remember(catalog, selectedMethod, verifiedPhones) {
        (catalog?.profiles.orEmpty())
            .filter { p -> p.methods.isEmpty() || selectedMethod in p.methods }
            .filter { p ->
                val models = p.models.ifEmpty { listOf(p.id) }
                models.any { m -> verifiedPhones.none { v -> v.model == m } }
            }
            .sortedBy { it.family ?: "zzz${it.id}" }
    }
    val managers = remember { ManagerDetector.installed(context) }
    var shizukuState by remember {
        mutableStateOf(ShizukuGate.state())
    }
    var pixelGuidance by remember {
        mutableStateOf<FlashGuidance?>(null)
    }
    val currentBootId = remember {
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrNull()
    }
    var reRootReminder by remember {
        mutableStateOf(prefs.getBoolean("re_root_reminder", true))
    }
    LaunchedEffect(shizukuState) {
        if (shizukuState == ShizukuState.GRANTED) {
            Thread {
                val transport = ShizukuTransport()
                val brand = transport.exec("getprop ro.product.brand").stdout.trim()
                val model = transport.exec("getprop ro.product.model").stdout.trim()
                val flashLocked = transport.exec("getprop ro.boot.flash.locked").stdout.trim()
                val verifiedBoot = transport.exec("getprop ro.boot.verifiedbootstate").stdout.trim()
                pixelGuidance = PixelSupport.guidance(model, brand, flashLocked, verifiedBoot)
            }.start()
        } else {
            pixelGuidance = null
        }
    }
    // Backed by RootRunState so a run and its log survive rotation.
    val rootRunning = RootRunState.running
    val rootLog = RootRunState.log
    val rootCheck = RootRunState.check
    val rootChecking = RootRunState.checking
    val rootLive = RootRunState.live
    val rootStage = RootRunState.stage
    LaunchedEffect(shizukuState) {
        if (shizukuState == ShizukuState.GRANTED && !RootRunState.live) {
            Thread {
                val probe = runCatching { ShizukuTransport().exec("su -c id", 10_000) }.getOrNull()
                if (probe != null && !probe.timedOut && probe.exitCode == 0 &&
                    probe.stdout.contains("uid=0")
                ) {
                    RootRunState.live = true
                    RootRunState.check = checkSuId()
                }
            }.start()
        }
    }
    var rebootMessage by remember { mutableStateOf("") }
    var tabIndex by remember { mutableStateOf(0) }
    var showRunConfirm by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }
    var showRootCheckDialog by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val rootOutcome = OutcomeClassifier.classify(rootLog)
    val methodSpec = methodCatalog.byId(selectedMethod)
    val target = DeviceTarget(
        model = device.model,
        device = device.device,
        kernelRelease = device.kernelRelease,
        kernelVersion = device.kernelVersion,
        android = device.android,
        sdk = device.sdk,
        fingerprint = device.fingerprint,
        profileId = profileId,
        managerPackage = managers.firstOrNull()?.packageName,
        shizukuGranted = shizukuState == ShizukuState.GRANTED,
    )
    val preflightIssues = methodSpec?.let { RootFramework.preflight(target, it) }.orEmpty()
    val preflightClear = preflightIssues.isEmpty() && rootOutcome != TestOutcome.PARKED
    val shellRoot = methodSpec?.isShellRoot() == true
    val canRun = verifiedBoot &&
        (profileId != null || shellRoot) &&
        (managers.isNotEmpty() || shellRoot) &&
        shizukuState == ShizukuState.GRANTED &&
        methodSpec?.verified == true &&
        preflightClear
    val rebootedSinceRoot = reRootReminder &&
        rootOutcome != TestOutcome.ROOTED &&
        currentBootId != null &&
        prefs.getString("last_root_boot_id", null)?.let { it != currentBootId } == true
    val nextStep = when {
        rootRunning -> "Running. Wait for the log to finish."
        shizukuState == ShizukuState.NOT_RUNNING ->
            "Start Shizuku, then request permission."
        shizukuState == ShizukuState.NOT_GRANTED ->
            "Tap Request Shizuku permission and allow it."
        managers.isEmpty() && !shellRoot -> "Install KernelSU or OneSU manager first."
        profileId == null && pixelGuidance != null && !shellRoot ->
            "Pixel with unlocked bootloader: no exploit needed. Flash root from a PC, see the Pixel card."
        profileId == null && shellRoot ->
            "No profile for this phone yet. TEMP ROOT methods run on any device."
        profileId == null -> "No exact profile match. Do not run yet."
        methodSpec?.verified != true -> "Select a method with public evidence."
        rootOutcome == TestOutcome.PARKED -> "PARKED=1. Reboot the phone before another run."
        rootLive -> "Root is live. Verify with su -c id, then share the log."
        rootOutcome == TestOutcome.ROOTED && shellRoot ->
            "Temp root is live. It is gone after reboot."
        rootOutcome == TestOutcome.ROOTED -> "Root done. Verify with su -c id, then share the logs."
        rootOutcome == TestOutcome.FAILED -> "Failed. Open Details to read the reason and log."
        preflightIssues.isNotEmpty() ->
            "Blocked: ${preflightIssues.first()}. Fix it, then tap ROOT NOW."
        rebootedSinceRoot -> "Phone rebooted since the last root. Tap ROOT NOW to get root back for this boot."
        else -> "Tap ROOT NOW and wait for the log."
    }
    val performRoot: () -> Unit = {
        val state = ShizukuGate.state()
        shizukuState = state
        when (state) {
            ShizukuState.NOT_RUNNING -> {
                RootRunState.log = "Shizuku is not running. Start Shizuku first, then tap ROOT NOW again."
            }
            ShizukuState.NOT_GRANTED -> {
                ShizukuGate.requestPermission()
                shizukuState = ShizukuGate.state()
                RootRunState.log = "Shizuku permission requested. Grant it, then tap ROOT NOW again."
            }
            ShizukuState.GRANTED -> {
                RootRunState.running = true
                RootRunState.stage = "Deploying assets..."
                RootRunState.log = "deploying and running $selectedMethod..."
                Thread {
                    val log = runCatching {
                        RootRunner.deployAndRun(
                            context,
                            ShizukuTransport(),
                            selectedMethod,
                            methodSpec?.runner ?: "run.sh",
                            methodSpec?.engineMode() ?: selectedMethod,
                            methodSpec = methodSpec,
                            profile = (effectiveMatch as? MatchResult.Match)?.profile,
                            onStage = { RootRunState.stage = it },
                        )
                    }.getOrElse { "error: $it" }
                    RootRunState.log = log
                    val outcomeEnum = OutcomeClassifier.classify(log)
                    if (outcomeEnum == TestOutcome.ROOTED) {
                        RootRunState.live = true
                        RootRunState.check = checkSuId()
                        currentBootId?.let {
                            prefs.edit().putString("last_root_boot_id", it).apply()
                        }
                    }
                    val outcome = outcomeEnum.id
                    if (outcome != "unknown") {
                        ledger.record(
                            LedgerEntry(
                                model = device.model,
                                device = device.device,
                                kernelRelease = device.kernelRelease,
                                profileId = profileId,
                                method = selectedMethod,
                                outcome = outcome,
                                verified = false,
                                timestamp = System.currentTimeMillis(),
                                note = OutcomeClassifier.failureReason(log),
                            )
                        )
                        ledgerEntries = ledger.load()
                    }
                    RootRunState.running = false
                }.start()
            }
        }
    }

    val verifyRoot: () -> Unit = {
        RootRunState.checking = true
        Thread {
            RootRunState.check = checkSuId()
            RootRunState.checking = false
            showRootCheckDialog = true
        }.start()
    }

    var fwState by remember { mutableStateOf<FirmwareUpdates.State?>(null) }
    var fwBusy by remember { mutableStateOf(false) }
    var fwMessage by remember { mutableStateOf("") }
    val queryFwState: () -> Unit = {
        Thread {
            val transport = ShizukuTransport()
            val all = FirmwareUpdates.installedOtaPackages(transport.exec("pm list packages", 15_000).stdout)
            val disabled = FirmwareUpdates.installedOtaPackages(transport.exec("pm list packages -d", 15_000).stdout)
            fwState = FirmwareUpdates.state(all, disabled)
        }.start()
    }
    LaunchedEffect(shizukuState) {
        if (shizukuState == ShizukuState.GRANTED) queryFwState()
    }
    val setFwDisabled: (Boolean) -> Unit = { disable ->
        if (!fwBusy) {
            fwBusy = true
            fwMessage = ""
            Thread {
                val transport = ShizukuTransport()
                val all = FirmwareUpdates.installedOtaPackages(transport.exec("pm list packages", 15_000).stdout)
                val cmds = if (disable) FirmwareUpdates.disableCommands(all) else FirmwareUpdates.enableCommands(all)
                var ok = 0
                for (cmd in cmds) {
                    if (transport.exec(cmd, 15_000).exitCode == 0) ok++
                }
                fwMessage = "$ok of ${cmds.size} updaters " + if (disable) "disabled" else "enabled"
                val disabled = FirmwareUpdates.installedOtaPackages(transport.exec("pm list packages -d", 15_000).stdout)
                fwState = FirmwareUpdates.state(all, disabled)
                fwBusy = false
            }.start()
        }
    }
    var grantReapplyAvailable by remember { mutableStateOf(false) }
    var selinuxMode by remember { mutableStateOf<SelinuxMode.Mode?>(null) }
    var selinuxBusy by remember { mutableStateOf(false) }
    var selinuxMessage by remember { mutableStateOf("") }
    val querySelinux: () -> Unit = {
        Thread {
            val result = runCatching { ShizukuTransport().exec(SelinuxMode.QUERY_COMMAND, 10_000) }.getOrNull()
            selinuxMode = if (result != null && !result.timedOut && result.exitCode == 0) {
                SelinuxMode.parse(result.stdout)
            } else {
                SelinuxMode.Mode.UNKNOWN
            }
        }.start()
    }
    LaunchedEffect(rootLive) {
        if (rootLive) querySelinux()
    }
    val setSelinux: (SelinuxMode.Mode) -> Unit = { mode ->
        if (!selinuxBusy) {
            selinuxBusy = true
            selinuxMessage = ""
            Thread {
                val result = runCatching { ShizukuTransport().exec(SelinuxMode.setCommand(mode), 10_000) }.getOrNull()
                selinuxMessage = when {
                    result == null -> "setenforce failed to start"
                    result.timedOut -> "setenforce timed out"
                    result.exitCode == 0 -> "SELinux is now ${mode.name.lowercase()}."
                    else -> "setenforce exit ${result.exitCode}: ${result.stderr.trim()}"
                }
                val check = runCatching { ShizukuTransport().exec(SelinuxMode.QUERY_COMMAND, 10_000) }.getOrNull()
                selinuxMode = if (check != null && !check.timedOut && check.exitCode == 0) {
                    SelinuxMode.parse(check.stdout)
                } else {
                    SelinuxMode.Mode.UNKNOWN
                }
                selinuxBusy = false
            }.start()
        }
    }
    var grantBusy by remember { mutableStateOf(false) }
    var grantSummary by remember { mutableStateOf<String?>(null) }
    var grantMessage by remember { mutableStateOf("") }
    val reapplyGrants: () -> Unit = {
        if (!grantBusy) {
            grantBusy = true
            grantMessage = ""
            Thread {
                val out = runCatching { AppGrants.reapply(context, ShizukuTransport()) }
                    .getOrElse { "error: $it" }
                val parsed = AppGrants.parse(out)
                grantSummary = parsed.summary()
                if (parsed.fatal != null) {
                    grantMessage = out.trim().takeLast(400)
                }
                grantBusy = false
            }.start()
        }
    }
    // Snapshot the live grants while root is up, so a later soft reboot
    // has something to replay. Disabled by default: on some forks
    // (OneSU samsung) the module's GET_APP_PROFILE handler panics the
    // kernel for uids without allowlist entries.
    var grantSnapshotNote by remember { mutableStateOf<String?>(null) }
    val snapshotEnabled = prefs.getBoolean("grant_snapshot_enabled", false)
    LaunchedEffect(rootLive, snapshotEnabled) {
        while (rootLive && snapshotEnabled) {
            val out = runCatching { AppGrants.snapshot(context, ShizukuTransport()) }
                .getOrElse { "error: $it" }
            val parsed = AppGrants.parseSnapshot(out)
            grantSnapshotNote = when {
                parsed.fatal != null -> "Grant snapshot failed: ${parsed.fatal}."
                parsed.total == 0 -> "No app grants to save yet."
                else -> "Saved ${parsed.total} grant(s)."
            }
            delay(30_000)
        }
    }
    val rebootPhone: () -> Unit = {
        rebootMessage = "Requesting reboot..."
        Thread {
            val result = runCatching { ShizukuTransport().exec("reboot", 5_000) }.getOrNull()
            rebootMessage = when {
                result == null -> "reboot failed"
                result.timedOut -> "reboot requested"
                result.exitCode == 0 -> "reboot requested"
                else -> "reboot exit ${result.exitCode}: ${result.stderr.trim()}"
            }
        }.start()
    }

    LaunchedEffect(shizukuState, rootRunning) {
        if (shizukuState != ShizukuState.GRANTED) {
            RootRunState.live = false
            return@LaunchedEffect
        }
        while (true) {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ShizukuTransport().exec(
                        "grep -q '^kernelsu ' /proc/modules && echo live || echo none",
                        5_000,
                    )
                }.getOrNull()
            }
            RootRunState.live = result != null && !result.timedOut && result.exitCode == 0 &&
                result.stdout.trim() == "live"
            if (RootRunState.live && !grantReapplyAvailable) {
                val probe = withContext(Dispatchers.IO) {
                    runCatching {
                        ShizukuTransport().exec(
                            "su -c 'test -f /data/adb/ksu/.allowlist && echo yes || echo no'",
                            5_000,
                        )
                    }.getOrNull()
                }
                grantReapplyAvailable = probe?.stdout?.trim() == "yes"
            } else if (!RootRunState.live) {
                grantReapplyAvailable = false
            }
            delay(4_000)
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, _ ->
            shizukuState = ShizukuGate.state()
        }
        Shizuku.addRequestPermissionResultListener(listener)
        // Track the Shizuku server lifecycle so the readiness chip updates live
        // instead of waiting for the next button tap or an app relaunch.
        val onBinderReceived = Shizuku.OnBinderReceivedListener {
            shizukuState = ShizukuGate.state()
        }
        val onBinderDead = Shizuku.OnBinderDeadListener {
            shizukuState = runCatching { ShizukuGate.state() }.getOrDefault(ShizukuState.NOT_RUNNING)
        }
        runCatching { Shizuku.addBinderReceivedListener(onBinderReceived) }
        runCatching { Shizuku.addBinderDeadListener(onBinderDead) }
        onDispose {
            Shizuku.removeRequestPermissionResultListener(listener)
            runCatching { Shizuku.removeBinderReceivedListener(onBinderReceived) }
            runCatching { Shizuku.removeBinderDeadListener(onBinderDead) }
        }
    }

    // Safety net: if the binder listeners miss a transition (provider not bound
    // yet, server started via adb), re-check periodically while not granted.
    LaunchedEffect(shizukuState) {
        while (shizukuState != ShizukuState.GRANTED) {
            delay(2_000)
            shizukuState = ShizukuGate.state()
        }
    }

    Scaffold(containerColor = Color(0xFF070B10)) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF070B10), Color(0xFF0B1622))
                    )
                )
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                PrimaryTabRow(
                    selectedTabIndex = tabIndex,
                    containerColor = Color(0xFF10161F),
                ) {
                    Tab(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        text = { Text("Root") },
                    )
                    Tab(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        text = { Text("Community") },
                    )
                    Tab(
                        selected = tabIndex == 2,
                        onClick = { tabIndex = 2 },
                        text = { Text("Device") },
                    )
                }
                Crossfade(
                    targetState = tabIndex,
                    label = "tabs",
                    modifier = Modifier.weight(1f),
                ) { tab ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            when (tab) {
                                0 -> {
                            AnimatedVisibility(
                                visible = !welcomeSeen,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                WelcomeCard(
                                    deviceModel = device.model,
                                    deviceKernel = device.kernelRelease,
                                    verifiedHere = verifiedHere,
                                    match = effectiveMatch,
                                    onDismiss = {
                                        prefs.edit().putBoolean("welcome_seen", true).apply()
                                        welcomeSeen = true
                                    },
                                )
                            }
                            PrimaryActionCard(
                                verified = verifiedForMethod,
                                verifiedHere = verifiedHere,
                                model = device.model,
                                profileId = profileId,
                                method = selectedMethod,
                                dataSource = dataSource,
                                nextStep = nextStep,
                                canRun = canRun,
                                running = rootRunning,
                                rootLive = rootLive,
                                shellRoot = shellRoot,
                                shizukuState = shizukuState,
                                managers = managers,
                                rootOutcome = rootOutcome,
                                rootStage = rootStage,
                                rebootMessage = rebootMessage,
                                onReboot = rebootPhone,
                                onRequestPermission = {
                                    ShizukuGate.requestPermission()
                                    shizukuState = ShizukuGate.state()
                                },
                                onRoot = { showRunConfirm = true },
                            )
                            if (plannedMethods.size > 1) {
                                MethodChoiceCard(
                                    methods = plannedMethods.mapNotNull { methodCatalog.byId(it) },
                                    selected = selectedMethod,
                                    running = rootRunning,
                                    verifiedFor = { id ->
                                        ledgerEntries.any {
                                            it.verified && it.model == device.model &&
                                                it.kernelRelease == device.kernelRelease &&
                                                it.method == id
                                        }
                                    },
                                    onSelect = { if (!rootRunning) selectedMethod = it },
                                )
                            }
                            if (rootLog.isNotEmpty()) {
                                ResultCard(
                                    outcome = rootOutcome,
                                    log = rootLog,
                                    method = selectedMethod,
                                    model = device.model,
                                    rootCheck = rootCheck,
                                    rootChecking = rootChecking,
                                    rootRunning = rootRunning,
                                    onVerifyRoot = verifyRoot,
                                    onShareLog = { shareLog(context, rootLog) },
                                    onOpenLog = { showLogDialog = true },
                                    onOpenDetails = { tabIndex = 2 },
                                )
                            }
                            val setupDone = listOf(
                                shizukuState == ShizukuState.GRANTED,
                                managers.isNotEmpty(),
                                profileId != null,
                                rootLive,
                            ).count { it }
                            if (setupDone < 4) {
                                ReadinessStrip(
                                    shizukuState = shizukuState,
                                    managers = managers,
                                    profileId = profileId,
                                    rootLive = rootLive,
                                    onClick = { tabIndex = 2 },
                                )
                            }
                            WorksOnCard(
                                phones = verifiedPhones,
                                shouldWorkProfiles = shouldWorkProfiles,
                                methodCatalog = methodCatalog,
                                deviceModel = device.model,
                                deviceKernel = device.kernelRelease,
                            )
                            pixelGuidance?.let {
                                PixelCard(it)
                            }
                            }
                            1 -> {
                            LedgerCard(
                                entries = allLedgerEntries,
                                verifiedHere = verifiedHere,
                                onShare = { shareLedger(context, allLedgerEntries) },
                                latestLocal = ledger.latestLocal(),
                                onShareResult = {
                                    val local = ledger.latestLocal()
                                    val flashEntry = if (local == null && rootLive) LedgerEntry(
                                        model = device.model,
                                        device = device.device,
                                        kernelRelease = device.kernelRelease,
                                        method = "flash",
                                        outcome = "rooted",
                                        timestamp = System.currentTimeMillis() / 1000,
                                        note = "Rooted via unlocked bootloader flash " +
                                            "(KernelSU manager), no exploit run",
                                    ) else null
                                    shareResult(context, local ?: flashEntry, device, methodCatalog)
                                },
                            )
                            PlainEnglish(
                                "The ledger is the public list of every phone root has " +
                                    "worked on. VERIFIED means a human confirmed the run " +
                                    "on real hardware. Tap Submit result to open a " +
                                    "pre-filled issue; once it is promoted into the " +
                                    "ledger repo, every install picks it up on launch."
                            )
                            AboutCard()
                            }
                            else -> {
                            DiagnosticsCard(
                                shizukuState = shizukuState,
                                managers = managers,
                                profileId = profileId,
                                method = selectedMethod,
                                rootOutcome = rootOutcome,
                                rootLive = rootLive,
                                onRequestPermission = {
                                    ShizukuGate.requestPermission()
                                    shizukuState = ShizukuGate.state()
                                },
                            )
                            FirmwareUpdatesCard(
                                state = fwState,
                                busy = fwBusy,
                                message = fwMessage,
                                shizukuGranted = shizukuState == ShizukuState.GRANTED,
                                onToggle = setFwDisabled,
                            )
                            if (rootLive) {
                                SelinuxCard(
                                    mode = selinuxMode,
                                    busy = selinuxBusy,
                                    message = selinuxMessage,
                                    rootLive = rootLive,
                                    onSet = setSelinux,
                                )
                            }
                            if (grantReapplyAvailable) {
                                AppGrantsCard(
                                    busy = grantBusy,
                                    summary = grantSummary,
                                    message = grantMessage,
                                    snapshotNote = grantSnapshotNote,
                                    rootLive = rootLive,
                                    onReapply = reapplyGrants,
                                )
                            }
                            PersistenceCard(
                                reminder = reRootReminder,
                                onToggle = {
                                    reRootReminder = it
                                    prefs.edit().putBoolean("re_root_reminder", it).apply()
                                },
                            )
                            DeviceCard(device)
                            ProfileCard(effectiveMatch, verifiedHere, onPick = { showPicker = true })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            }
            if (showRunConfirm) {
                RunConfirmDialog(
                    deviceModel = device.model,
                    method = selectedMethod,
                    onConfirm = {
                        showRunConfirm = false
                        performRoot()
                    },
                    onDismiss = { showRunConfirm = false },
                )
            }
            if (showRootCheckDialog) {
                RootCheckDialog(
                    result = rootCheck,
                    onDismiss = { showRootCheckDialog = false },
                )
            }
            if (showLogDialog) {
                LogDialog(log = rootLog, onDismiss = { showLogDialog = false })
            }
            if (showPicker) {
                ProfilePickerDialog(
                    catalog = catalog,
                    currentProfileId = profileId,
                    deviceRelease = device.kernelRelease,
                    deviceModel = device.model,
                    onSelect = {
                        pickedProfile = it
                        showPicker = false
                    },
                    onDismiss = { showPicker = false },
                )
            }
        }
    }
}

@Composable
internal fun ProfilePickerDialog(
    catalog: ProfileCatalog?,
    currentProfileId: String?,
    deviceRelease: String,
    deviceModel: String,
    onSelect: (Profile) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Profile?>(null) }
    val profiles = catalog?.profiles.orEmpty()
    val filtered = profiles.filter { profile ->
        val q = query.trim()
        q.isEmpty() || profile.id.contains(q, true) || profile.release.contains(q, true) ||
            profile.models.any { it.contains(q, true) } ||
            (profile.family ?: "").contains(q, true)
    }
    val groups = filtered.groupBy { it.family ?: "Other" }.toSortedMap()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search id, release, model, family") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groups.forEach { (family, list) ->
                        Text(
                            family,
                            style = MaterialTheme.typography.labelSmall,
                            color = Mint,
                            fontWeight = FontWeight.Bold,
                        )
                        list.forEach { profile ->
                            val active = profile.id == currentProfileId
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile-${profile.id}")
                                    .background(
                                        if (active) Color(0xFF172230) else MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { pending = profile }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        profile.id,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (profile.beta != null) StatusPill("NEW", Sky)
                                    if (profile.verified) StatusPill("VERIFIED", Mint)
                                    else StatusPill("UNTESTED", Amber)
                                    if (profile.tablet) StatusPill("TABLET", Sky)
                                }
                                Text(
                                    profile.release,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    profile.models.joinToString(", ").ifEmpty { "no models" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "methods: " + profile.methods.joinToString(", ").ifEmpty { "none" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        Text("No profiles match.", style = MaterialTheme.typography.bodySmall, color = Amber)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
    pending?.let { profile ->
        val mismatch = profile.release.trim() != deviceRelease.trim()
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (mismatch) "Profile mismatch" else "Use profile") },
            text = {
                Text(
                    if (mismatch) {
                        "This profile is for ${profile.release}. Your device reports " +
                            "$deviceRelease ($deviceModel). Using it may brick your phone."
                    } else {
                        "Use ${profile.id} for ${profile.release}."
                    },
                )
            },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    onSelect(profile)
                }) {
                    Text("Use anyway")
                }
            },
            dismissButton = {
                Button(onClick = { pending = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
internal fun RootCheckDialog(result: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val live = result.contains("uid=0(root)")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (live) "Root is live" else "Root is not live") },
        text = {
            Column {
                Text(
                    if (live) "su -c id returned uid=0(root)."
                    else "su -c id did not return uid=0(root). Root is not active on this boot.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    result.ifEmpty { "(no output)" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            Button(onClick = { copyLog(context, result) }) {
                Text("Copy")
            }
        },
    )
}

@Composable
internal fun LogDialog(log: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log") },
        text = {
            Text(
                log,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            Button(onClick = { copyLog(context, log) }) {
                Text("Copy")
            }
        },
    )
}

@Composable
internal fun RunConfirmDialog(
    deviceModel: String,
    method: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Before you root") },
        text = {
            Text(
                "Device $deviceModel. Method $method. " +
                    "This may brick your phone, bootloop, panic, or lose data. " +
                    "You are responsible for your device and data. By continuing " +
                    "you release all liability from the authors and maintainers. " +
                    "One victim per boot. Root is not persistent across reboot.",
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("I accept and run now")
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun BootSequenceScreen(stages: List<BootStage>, onDone: () -> Unit) {
    val verified = stages.none { !it.ok && it.fatal }
    var shown by remember { mutableStateOf(1) }
    LaunchedEffect(stages) {
        while (shown < stages.size) {
            delay(160)
            shown++
        }
        if (verified) {
            delay(600)
            onDone()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B10))
            .padding(28.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "WEBACK BOOT",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "verifying toolchain against pinned key",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            stages.take(shown).forEach { stage ->
                val tag = when {
                    stage.ok -> "[ OK ]"
                    stage.fatal -> "[FAIL]"
                    else -> "[WARN]"
                }
                val color = when {
                    stage.ok -> Mint
                    stage.fatal -> Red
                    else -> Amber
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tag,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = color,
                    )
                    Text(
                        buildString {
                            append(stage.label)
                            if (stage.detail.isNotEmpty()) append("  (${stage.detail})")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (shown >= stages.size && !verified) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Toolchain failed verification. ROOT is disabled.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = Red,
                )
                Button(onClick = onDone) {
                    Text("Continue anyway", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun <T> verifiedRemote(name: String, decode: (String) -> T): T? {
    val data = RemoteData.fetch(GitHubSource.rawUrl(name)) ?: return null
    val sig = RemoteData.fetch(GitHubSource.rawUrl("$name.sig")) ?: return null
    if (!Trust.verify(data.toByteArray(), sig)) return null
    return runCatching { decode(data) }.getOrNull()
}

@Composable
private fun FirmwareUpdatesCard(
    state: FirmwareUpdates.State?,
    busy: Boolean,
    message: String,
    shizukuGranted: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Disable firmware updates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !shizukuGranted -> "Needs Shizuku to change."
                            state == null -> "Checking Samsung update checkers..."
                            state == FirmwareUpdates.State.DISABLED -> "Update checkers are disabled. No OTA prompts, even without root."
                            state == FirmwareUpdates.State.PARTIAL -> "Some update checkers are still enabled."
                            state == FirmwareUpdates.State.UNAVAILABLE -> "No Samsung update packages found."
                            else -> "Samsung update checkers are enabled."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (message.isNotEmpty()) {
                        Text(
                            message,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = Mint,
                        )
                    }
                }
                Switch(
                    checked = state == FirmwareUpdates.State.DISABLED,
                    onCheckedChange = onToggle,
                    enabled = shizukuGranted && !busy && state != null &&
                        state != FirmwareUpdates.State.UNAVAILABLE,
                )
            }
            PlainEnglish(
                "Turning this off blocks Samsung's update checkers at the system level, so " +
                    "the phone stops nagging about firmware updates. The block is normal " +
                    "Android package state: it survives reboots and does not need root to " +
                    "stay on. Turn it back on any time to check for updates again.",
            )
        }
    }
}

@Composable
private fun SelinuxCard(
    mode: SelinuxMode.Mode?,
    busy: Boolean,
    message: String,
    rootLive: Boolean,
    onSet: (SelinuxMode.Mode) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Disable SELinux", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !rootLive -> "Needs a live root session to change."
                            mode == null -> "Checking SELinux mode..."
                            mode == SelinuxMode.Mode.UNKNOWN -> "Could not read SELinux mode."
                            mode == SelinuxMode.Mode.ENFORCING -> "On. Policy violations are blocked."
                            else -> "Off (permissive). Policy violations are logged, not blocked. Resets on reboot."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (message.isNotEmpty()) {
                        Text(
                            message,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = Mint,
                        )
                    }
                }
                Switch(
                    checked = mode == SelinuxMode.Mode.PERMISSIVE,
                    onCheckedChange = { permissive ->
                        onSet(if (permissive) SelinuxMode.Mode.PERMISSIVE else SelinuxMode.Mode.ENFORCING)
                    },
                    enabled = rootLive && !busy && mode != null && mode != SelinuxMode.Mode.UNKNOWN,
                )
            }
            PlainEnglish(
                "SELinux is Android's security referee. The root session runs with it " +
                    "permissive (referee watches but does not blow the whistle). Flip this " +
                    "on to switch back to enforcing without rebooting, or off to go " +
                    "permissive again. The mode resets on reboot either way.",
            )
        }
    }
}

@Composable
private fun AppGrantsCard(
    busy: Boolean,
    summary: String?,
    message: String,
    snapshotNote: String?,
    rootLive: Boolean,
    onReapply: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("App root grants", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                when {
                    !rootLive -> "Needs a live root session. Tap ROOT NOW first."
                    summary == null -> "Apps can lose root after a soft reboot. Re-apply the saved grants."
                    else -> summary
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (snapshotNote != null) {
                Text(
                    snapshotNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Mint,
                )
            }
            Button(
                onClick = onReapply,
                enabled = rootLive && !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(if (busy) "Re-applying..." else "Re-apply app grants")
            }
            PlainEnglish(
                "After a soft reboot, apps that had root can lose it until they are " +
                    "granted again. This replays the saved grant list so you do not " +
                    "have to open the KernelSU manager and toggle each app by hand.",
            )
        }
    }
}

@Composable
private fun DisclaimerModal(onAgree: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text("Before you continue", fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                "WeBack modifies your device at the system level. This software may " +
                    "brick your phone, bootloop, panic, or lose data. You are solely " +
                    "responsible for your device and your data. By tapping I agree you " +
                    "release the authors and maintainers from all liability for any " +
                    "damage, data loss, or voided warranty.",
            )
        },
        confirmButton = {
            Button(onClick = onAgree) {
                Text("I agree", fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun SplashScreen(onContinue: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0B1622), Color(0xFF070B10)))
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.splash_art),
                contentDescription = "WeBack splash art",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(20.dp)),
                contentScale = ContentScale.Crop,
            )
            Text("WeBack", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(
                "by botsOne",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "One clear button, readable logs, and a community ledger that only " +
                    "claims what is verified. The full story lives on the Community tab.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("I understand, continue", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}



@Composable
internal fun PrimaryActionCard(
    verified: Boolean,
    verifiedHere: Boolean,
    model: String,
    profileId: String?,
    method: String,
    dataSource: String,
    nextStep: String,
    canRun: Boolean,
    running: Boolean,
    rootLive: Boolean,
    shellRoot: Boolean,
    shizukuState: ShizukuState,
    managers: List<InstalledManager>,
    rootOutcome: TestOutcome,
    rootStage: String,
    rebootMessage: String,
    onReboot: () -> Unit,
    onRequestPermission: () -> Unit,
    onRoot: () -> Unit,
) {
    val parked = rootOutcome == TestOutcome.PARKED
    val tempRootLive = shellRoot && rootOutcome == TestOutcome.ROOTED
    SectionCard(
        "Root",
        subtitle = "One tap",
        badge = when {
            parked -> "REBOOT"
            running -> "RUNNING"
            canRun -> "READY"
            else -> "WAITING"
        },
        badgeColor = when {
            parked -> Amber
            running -> Sky
            canRun -> Mint
            else -> Amber
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                when {
                    rootLive -> "ROOT LIVE"
                    tempRootLive -> "TEMP ROOT"
                    verifiedHere -> "VERIFIED"
                    else -> "UNTESTED"
                },
                when {
                    rootLive -> Mint
                    tempRootLive -> Mint
                    verifiedHere -> Mint
                    else -> Amber
                },
            )
        }
        Text(
            "NEXT STEP",
            style = MaterialTheme.typography.labelSmall,
            color = Mint,
            fontWeight = FontWeight.Bold,
        )
        Text(
            nextStep,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (running && rootStage.isNotEmpty()) {
            Text(
                rootStage,
                style = MaterialTheme.typography.bodySmall,
                color = Sky,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (parked) {
            Button(
                onClick = onReboot,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Amber,
                    contentColor = Color(0xFF04130A),
                ),
            ) {
                Text("Reboot phone", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (rebootMessage.isNotEmpty()) {
                Text(
                    rebootMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                )
            }
        } else when {
            shizukuState == ShizukuState.NOT_GRANTED -> Button(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Request Shizuku permission", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            shizukuState == ShizukuState.NOT_RUNNING -> Text(
                "Start Shizuku first, then come back.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
            managers.isEmpty() && !shellRoot -> Text(
                "Install KernelSU or OneSU manager first.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
            profileId == null && shellRoot -> Text(
                "No profile for this phone yet. TEMP ROOT methods run on any device.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
            profileId == null -> Text(
                "No exact profile match. Do not run yet.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
            rootLive -> {
                val blink = rememberInfiniteTransition(label = "liveBlink")
                val liveAlpha by blink.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.35f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "liveBlinkAlpha",
                )
                Text(
                    "ROOT LIVE",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Mint,
                    modifier = Modifier.alpha(liveAlpha),
                )
            }
            tempRootLive -> {
                val blink = rememberInfiniteTransition(label = "tempLiveBlink")
                val liveAlpha by blink.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.35f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "tempLiveBlinkAlpha",
                )
                Text(
                    "TEMP ROOT LIVE",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Mint,
                    modifier = Modifier.alpha(liveAlpha),
                )
                Text(
                    "uid 0 in shell context. No su, no manager. Gone after reboot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                )
            }
            else -> {
                val pulse = rememberInfiniteTransition(label = "rootPulse")
                val scale by pulse.animateFloat(
                    initialValue = 1f,
                    targetValue = if (canRun && !running) 1.025f else 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(900),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "rootPulseScale",
                )
                Button(
                    enabled = canRun && !running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .scale(scale),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (verified) Mint else Amber,
                        contentColor = Color(0xFF04130A),
                    ),
                    onClick = onRoot,
                ) {
                    Text(
                        if (running) "Running..."
                        else if (verified) "ROOT NOW"
                        else "TEST ROOT NOW",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                }
            }
        }
        TechDetails {
            Text(
                "$model  ${profileId ?: "no profile"}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "method $method  data $dataSource",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "When you tap ROOT NOW, WeBack runs a public exploit (a published " +
                    "kernel bug) through Shizuku as shell (uid 2000), loads the " +
                    "KernelSU module, grants root, and restores SELinux enforcing. " +
                    "The full log is classified into ROOTED, PARKED, or FAILED.",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


@Composable
internal fun ResultCard(
    outcome: TestOutcome,
    log: String,
    method: String,
    model: String,
    rootCheck: String,
    rootChecking: Boolean,
    rootRunning: Boolean,
    onVerifyRoot: () -> Unit,
    onShareLog: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    val failure = OutcomeClassifier.failureReason(log)
    val text = when (outcome) {
        TestOutcome.ROOTED -> "Rooted. The exploit finished and root is active."
        TestOutcome.PARKED -> "PARKED=1. Reboot before another run."
        TestOutcome.FAILED -> "Failed. ${failure ?: "See the log for details."}"
        else -> if (log.contains("deploying and running")) "Running..." else "No clear result yet."
    }
    val color = when (outcome) {
        TestOutcome.ROOTED -> Mint
        TestOutcome.PARKED -> Amber
        TestOutcome.FAILED -> Red
        else -> Sky
    }
    val rootDone = outcome == TestOutcome.ROOTED
    val suInLog = log.contains("uid=0(root)")
    val suInCheck = rootCheck.contains("uid=0(root)")
    val selinux = log.contains("selinux enforcing restored") || rootCheck.contains("enforcing")
    val moduleLive = log.contains("module live")
    SectionCard(
        "Result",
        subtitle = "Last run",
        badge = outcome.id.uppercase(),
        badgeColor = color,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        InfoLine("DEVICE", model)
        InfoLine("METHOD", method, mono = true)
        ChecklistRow(
            "Exploit finished",
            rootDone,
            when (outcome) {
                TestOutcome.ROOTED -> "ROOT DONE"
                TestOutcome.FAILED -> failure ?: "FAIL"
                TestOutcome.PARKED -> "PARKED=1"
                else -> "waiting"
            },
        )
        ChecklistRow(
            "su usable",
            suInLog || suInCheck,
            when {
                suInCheck -> rootCheck
                suInLog -> "uid=0(root) in log"
                else -> "not checked"
            },
        )
        ChecklistRow(
            "SELinux enforcing",
            selinux,
            if (selinux) "restored" else "not confirmed",
        )
        ChecklistRow(
            "KernelSU module live",
            moduleLive,
            if (moduleLive) "live" else "not confirmed",
        )
        RootCheckRow(checking = rootChecking, result = rootCheck)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val verifyContainer = when {
                rootChecking -> Sky
                rootCheck.contains("uid=0(root)") -> Mint
                rootCheck.isNotEmpty() -> Red
                else -> MaterialTheme.colorScheme.primary
            }
            Button(
                onClick = onVerifyRoot,
                enabled = !rootChecking,
                colors = ButtonDefaults.buttonColors(
                    containerColor = verifyContainer,
                    contentColor = Color(0xFF04130A),
                ),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(if (rootChecking) "Checking..." else "Verify root")
            }
            Button(
                onClick = onShareLog,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Share log")
            }
            Button(
                onClick = onOpenLog,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Open log")
            }
        }
        Button(
            onClick = onOpenDetails,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Open Details")
        }
        // Guidance rows only when the run needs attention; the ROOTED
        // checklist above already covers the success path.
        if (outcome != TestOutcome.ROOTED) {
            val steps = when (outcome) {
                TestOutcome.PARKED -> listOf(
                    "Reboot now" to "Reboot the phone before another run.",
                    "Do not retry" to "One victim per boot. Do not run another method this boot.",
                    "After reboot" to "Tap ROOT NOW and wait for the log.",
                )
                TestOutcome.FAILED -> listOf(
                    "Read the reason" to "Check the FAIL= line in the log.",
                    "Share log" to "Tap Share log so the failure can be diagnosed.",
                    "Retry safely" to "Fix the issue, reboot if needed, then run again.",
                )
                else -> listOf(
                    "Wait" to if (rootRunning) "The run is still in progress." else "The log did not contain a clear verdict.",
                    "Share log" to "Tap Share log if the result stays unclear.",
                )
            }
            steps.forEachIndexed { index, (title, detail) ->
                NumberedStep(index + 1, title, detail)
            }
        }
    }
}


@Composable
private fun NumberedStep(number: Int, title: String, detail: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "$number.",
            fontFamily = FontFamily.Monospace,
            color = Mint,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}




private data class RootCheckState(
    val mark: String,
    val color: Color,
    val detail: String,
)

@Composable
private fun RootCheckRow(checking: Boolean, result: String) {
    val state = when {
        checking -> RootCheckState("[~]", Sky, "running su -c id ...")
        result.contains("uid=0(root)") -> RootCheckState("[x]", Mint, result)
        result.isNotEmpty() -> RootCheckState("[-]", Red, result)
        else -> RootCheckState("[ ]", Amber, "not checked yet")
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            state.mark,
            fontFamily = FontFamily.Monospace,
            color = state.color,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "ROOT CHECK",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = state.color,
            )
            Text(
                state.detail,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChecklistRow(title: String, done: Boolean, detail: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            if (done) "[x]" else "[ ]",
            fontFamily = FontFamily.Monospace,
            color = if (done) Mint else Amber,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceCard(device: DeviceSnapshot) {
    SectionCard("Device", subtitle = "Current Android build") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("MODEL", device.model, Modifier.weight(1f))
            StatTile("DEVICE", device.device, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("ANDROID", device.android, Modifier.weight(1f))
            StatTile("SDK", device.sdk.toString(), Modifier.weight(1f))
        }
        InfoLine("KERNEL RELEASE", device.kernelRelease, mono = true)
        InfoLine("KERNEL VERSION", device.kernelVersion ?: "unknown", mono = true)
        InfoLine("FINGERPRINT", device.fingerprint, mono = true)
    }
}

@Composable
private fun ProfileCard(match: MatchResult?, verifiedHere: Boolean, onPick: () -> Unit) {
    SectionCard(
        "Profile",
        subtitle = "Matched against bundled catalog",
        badge = if (verifiedHere) "VERIFIED HERE" else "UNTESTED HERE",
        badgeColor = if (verifiedHere) Mint else Amber,
    ) {
        when (match) {
            null -> InfoLine("CATALOG", "asset missing")
            is MatchResult.Match -> {
                InfoLine("PROFILE", match.profile.id, mono = true)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("FAMILY", match.profile.family ?: "?", Modifier.weight(1f))
                    StatTile("TABLET", if (match.profile.tablet) "yes" else "no", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MethodChip("98260", "98260" in match.profile.methods)
                    MethodChip("99491", "99491" in match.profile.methods)
                }
                InfoLine(
                    "REFERENCE VERIFIED",
                    match.profile.verifiedMethods.joinToString(", ").ifEmpty { "none" },
                    mono = true,
                )
                InfoLine("STATUS", if (verifiedHere) "Verified on this device" else "Untested on this device")
                InfoLine("REASON", match.reason)
                match.profile.note?.let { InfoLine("NOTE", it) }
            }
            is MatchResult.Ambiguous -> InfoLine(
                "PROFILE",
                "ambiguous (${match.candidates.size} candidates)",
            )
            is MatchResult.NoMatch -> InfoLine("PROFILE", match.reason)
        }
        Button(
            onClick = onPick,
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Pick profile")
        }
    }
}

@Composable
private fun ReadinessStrip(
    shizukuState: ShizukuState,
    managers: List<InstalledManager>,
    profileId: String?,
    rootLive: Boolean,
    onClick: () -> Unit,
) {
    val shizukuReady = shizukuState == ShizukuState.GRANTED
    val managerReady = managers.isNotEmpty()
    val profileReady = profileId != null
    val done = listOf(shizukuReady, managerReady, profileReady, rootLive).count { it }
    SectionCard(
        "Setup",
        subtitle = "What you need before the first run",
        badge = "$done/4 READY",
        badgeColor = if (done == 4) Mint else Amber,
    ) {
        ChecklistRow(
            "Shizuku",
            shizukuReady,
            if (shizukuReady) "granted"
            else "a helper app that lets WeBack send commands to your phone without root yet. Start it, then grant permission below.",
        )
        ChecklistRow(
            "Manager",
            managerReady,
            if (managerReady) managers.joinToString(", ") { it.label }
            else "the app that will hold and hand out root. Install KernelSU or OneSU manager.",
        )
        ChecklistRow(
            "Profile",
            profileReady,
            if (profileReady) profileId ?: ""
            else "a recipe for your exact phone model and software build. No match means no run.",
        )
        ChecklistRow(
            "Root live",
            rootLive,
            if (rootLive) "root is active on this boot"
            else "runs once you tap ROOT NOW. Lasts until reboot.",
        )
        if (done < 4) {
            PlainEnglish(
                "Three things stand between you and root: Shizuku (talks to your " +
                    "phone), a manager (holds root), and a profile (your phone's " +
                    "recipe). The app checks all three for you. Each row above " +
                    "explains what to do next.",
                startOpen = true,
            )
        }
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Open Device tab")
        }
    }
}


@Composable
private fun DiagnosticsCard(
    shizukuState: ShizukuState,
    managers: List<InstalledManager>,
    profileId: String?,
    method: String,
    rootOutcome: TestOutcome,
    rootLive: Boolean,
    onRequestPermission: () -> Unit,
) {
    val badge = if (rootLive) "ROOT LIVE" else rootOutcome.id.uppercase()
    val badgeColor = if (rootLive) Mint else outcomeColor(rootOutcome.id)
    SectionCard(
        "Diagnostics",
        subtitle = "Current state",
        badge = badge,
        badgeColor = badgeColor,
    ) {
        InfoLine("SHIZUKU", shizukuState.name.replace('_', ' '))
        InfoLine(
            "MANAGER",
            managers.joinToString(", ") { "${it.label} ${it.version}" }.ifEmpty { "not installed" },
        )
        InfoLine("PROFILE", profileId ?: "no exact match")
        InfoLine("METHOD", method, mono = true)
        InfoLine("LAST OUTCOME", rootOutcome.id)
        InfoLine("ROOT LIVE", if (rootLive) "yes" else "no")
        if (managers.isEmpty()) {
            Text(
                "Install KernelSU or OneSU manager first.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
        }
        if (shizukuState == ShizukuState.NOT_RUNNING) {
            Text(
                "Start Shizuku first, then request permission here.",
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
        }
        if (shizukuState == ShizukuState.NOT_GRANTED) {
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Request Shizuku permission")
            }
        }
    }
}




@Composable
private fun PixelCard(guidance: FlashGuidance) {
    SectionCard(
        guidance.oem,
        subtitle = "Unlocked bootloader: permanent root, no exploit",
        badge = "FLASHABLE",
        badgeColor = Mint,
    ) {
        guidance.steps.forEachIndexed { index, (title, detail) ->
            NumberedStep(index + 1, title, detail)
        }
        Text(
            "Flashed root survives reboots. Want the exploit path instead? Help us add " +
                "a profile for this device. See docs/EXPANSION.md in the repo.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MethodChoiceCard(
    methods: List<MethodSpec>,
    selected: String,
    running: Boolean,
    verifiedFor: (String) -> Boolean,
    onSelect: (String) -> Unit,
) {
    SectionCard(
        "Root method",
        subtitle = "Pick how to root this device",
        badge = "CHOOSE",
        badgeColor = Sky,
    ) {
        if (!verifiedFor(selected)) {
            PlainEnglish(
                "A method is the exploit we use, different phones need different " +
                    "ones. VERIFIED HERE means it worked on this exact phone before. " +
                    "EXPERIMENTAL means the recipe exists but nobody has confirmed it " +
                    "on hardware yet.",
                startOpen = true,
            )
        }
        methods.forEach { spec ->
            val active = spec.id == selected
            val verifiedHere = verifiedFor(spec.id)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (active) Color(0x147CFFB2) else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(12.dp),
                    )
                    .border(
                        1.dp,
                        if (active) Mint else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(enabled = !running) { onSelect(spec.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        spec.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        spec.cve ?: spec.id,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (verifiedHere) "VERIFIED HERE" else "EXPERIMENTAL",
                    color = if (verifiedHere) Mint else Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            "Both methods root this device. Pick one; switch any time before running.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PersistenceCard(reminder: Boolean, onToggle: (Boolean) -> Unit) {
    SectionCard(
        "Root persistence",
        subtitle = "Per boot by default",
        badge = "HOLD",
        badgeColor = Sky,
    ) {
        Text(
            "The exploit roots this boot only. On a Samsung with a locked bootloader that is the only safe option: flashing for permanent root trips KNOX. On a Pixel with an unlocked bootloader, permanent root is possible; see the Pixel card on the Root tab.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!reminder) },
        ) {
            Text(
                "Remind me to re-root after reboot",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = reminder, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun AboutCard() {
    SectionCard(
        "About WeBack",
        subtitle = "Why it exists, how it works, how to help",
        badge = "ABOUT",
        badgeColor = Sky,
    ) {
        Text(
            "Rooting felt dead; AI made the research loop fast again. WeBack is an open " +
                "framework for multiple devices, exploits, CVEs, and PoCs, built as a " +
                "community effort. One clear button, readable logs, and a test ledger " +
                "that only claims what is verified.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TechDetails {
            Text(
                "How it works",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            NumberedStep(1, "Snapshot the device", "Read model, Android build, kernel release, fingerprint. The app never guesses.")
            NumberedStep(2, "Match an exact profile", "Profiles describe a device and its supported methods. No exact match, no run.")
            NumberedStep(3, "Select a method", "Methods carry id, CVE, PoC, runner, assets, and public evidence. The planner picks primary and safe fallbacks.")
            NumberedStep(4, "Preflight", "Check profile, manager, Shizuku, SELinux, tracefs, slabinfo, and PARKED=1. Any missing prerequisite disables the run button.")
            NumberedStep(5, "Deploy through Shizuku", "A shell uid 2000 process stages assets into /data/local/tmp/weback and runs the selected runner.")
            NumberedStep(6, "Run the exploit", "The runner executes the CVE PoC and the shared KernelSU endgame: load module, grant root, install ksud, restore SELinux.")
            NumberedStep(7, "Classify the result", "OutcomeClassifier turns the log into ROOTED, PARKED, FAILED, or UNKNOWN. The UI shows a checklist.")
            NumberedStep(8, "Verify root", "Run su -c id and confirm uid=0(root) and u:r:ksu:s0. Root is active for this boot only.")
            NumberedStep(9, "Record the ledger", "Every run records an outcome. Only entries promoted after manual confirmation are claimed as verified.")
            Text(
                "Profiles, methods, assets, and ledger entries are data. The app is a client; the framework is shared Kotlin/JVM code; shell runners are exploit adapters.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Community effort",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "WeBack is open source and help is wanted. The app is a client; the data repo is the shared source of truth at github.com/Bots/weback-data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            NumberedStep(1, "Add a device", "Got another phone? Add its profile and symbol table, run it, record the outcome. A device is a data entry, not a new app.")
            NumberedStep(2, "Add a method", "Register a MethodSpec, add its runner/assets, and attach public evidence. No new APK.")
            NumberedStep(3, "Add a result", "Run it, share the log, and submit a ledger entry. Only verified entries are promoted, so claims stay honest.")
            NumberedStep(4, "Contribute via PRs", "Code, profiles, methods, docs, and test plans are PRs on github.com/Bots/weback. Test plan: docs/TEST_PLAN.md.")
            Text(
                "Public evidence over private claims. Every method has a CVE/PoC/evidence link; every verified claim has a log and a ledger record.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LedgerCard(
    entries: List<LedgerEntry>,
    verifiedHere: Boolean,
    onShare: () -> Unit,
    latestLocal: LedgerEntry? = null,
    onShareResult: () -> Unit = {},
) {
    // A verified entry supersedes older unverified runs of the same
    // phone+build+method, so the list never shows both "worked" and
    // "failed" for the same device. The badge counts what is shown.
    val verifiedKeys = entries
        .filter { it.verified }
        .map { "${it.model}|${it.kernelRelease}|${it.method}" }
        .toSet()
    val display = entries
        .filter { it.verified || "${it.model}|${it.kernelRelease}|${it.method}" !in verifiedKeys }
        .sortedWith(compareByDescending<LedgerEntry> { it.verified }.thenByDescending { it.timestamp })
    SectionCard(
        "Ledger",
        subtitle = "Proof, not promises",
        badge = if (display.size == 1) "1 ENTRY" else "${display.size} ENTRIES",
        badgeColor = Sky,
    ) {
        Text(
            if (verifiedHere) "This device is verified in the ledger."
            else "This device is not verified yet. Run ROOT and record the result.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        display.forEach { LedgerEntryCard(it) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (latestLocal != null) {
                Button(
                    onClick = onShareResult,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Submit result")
                }
            }
            Button(
                onClick = onShare,
                shape = RoundedCornerShape(12.dp),
                modifier = if (latestLocal != null) Modifier.weight(1f) else Modifier,
            ) {
                Text("Share ledger")
            }
        }
    }
}

@Composable
private fun WelcomeCard(
    deviceModel: String,
    deviceKernel: String,
    verifiedHere: Boolean,
    match: MatchResult?,
    onDismiss: () -> Unit,
) {
    val title: String
    val body: String
    when {
        verifiedHere -> {
            title = "Good news: we think this will work on your phone"
            body = "Your $deviceModel on build $deviceKernel is verified in the " +
                "community ledger. Tap ROOT NOW when you are ready."
        }
        match is MatchResult.Match -> {
            title = "We think this will work on your phone"
            body = "We have a profile for your exact build (${match.profile.id}). " +
                "Nobody has verified it on hardware yet, so you would be the first. " +
                "Untested means untested: read the warning before you run."
        }
        match is MatchResult.Ambiguous -> {
            title = "Your phone might work"
            body = "We found ${match.candidates.size} candidate profiles for build " +
                "$deviceKernel but could not pick one automatically. Pick one on the " +
                "Community tab. Untested on hardware."
        }
        else -> {
            title = "We do not have a profile for your phone yet"
            body = "Your $deviceModel on $deviceKernel has no profile. New profiles " +
                "ship over the air, so check back after an update. You can still " +
                "look around."
        }
    }
    SectionCard(
        "Welcome",
        subtitle = "Will this work on your phone?",
        badge = "START HERE",
        badgeColor = Sky,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Got it", fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorksOnCard(
    phones: List<LedgerEntry>,
    shouldWorkProfiles: List<Profile>,
    methodCatalog: MethodCatalog,
    deviceModel: String,
    deviceKernel: String,
) {
    SectionCard(
        "Works on",
        subtitle = "Verified roots from the community ledger. If your phone is on " +
            "this list, it works.",
        badge = "${phones.size} PHONE" + if (phones.size == 1) "" else "S",
        badgeColor = Mint,
    ) {
        if (phones.none { it.model == deviceModel && it.kernelRelease == deviceKernel }) {
            PlainEnglish(
                "VERIFIED means someone ran WeBack on real hardware and root worked. " +
                    "If your phone is not here it may still work; it just has not " +
                    "been proven yet."
            )
        }
        if (phones.isEmpty()) {
            Text(
                "No verified phones yet. Run ROOT on yours and share the result to " +
                    "put the first phone on the list.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val sorted = phones.sortedWith(
                compareByDescending<LedgerEntry> {
                    it.model == deviceModel && it.kernelRelease == deviceKernel
                }.thenByDescending { it.model == deviceModel }.thenBy { it.model }
            )
            sorted.forEach { entry ->
                val methodLine = methodLabel(entry.method, methodCatalog)
                val thisPhone = entry.model == deviceModel &&
                    entry.kernelRelease == deviceKernel
                val sameModel = entry.model == deviceModel
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (thisPhone) Color(0x147CFFB2)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(14.dp),
                        )
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.model,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            entry.kernelRelease,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            methodLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (thisPhone) {
                        StatusPill("THIS PHONE", Mint)
                    } else if (sameModel) {
                        StatusPill("SAME MODEL", Amber)
                    } else {
                        StatusPill("VERIFIED", Mint)
                    }
                }
            }
        }
        val recipeHere = shouldWorkProfiles.any { p ->
            p.release == deviceKernel ||
                p.models.any { m -> m.equals(deviceModel, ignoreCase = true) }
        }
        if (recipeHere && phones.none { it.model == deviceModel && it.kernelRelease == deviceKernel }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x14F5B74A), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Your phone has a recipe.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Nobody has confirmed root on this exact build yet. " +
                            "Run it and be the first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill("SHOULD WORK", Amber)
            }
        }
        if (shouldWorkProfiles.isNotEmpty()) {
            val totalModels = shouldWorkProfiles.sumOf { p ->
                if (p.models.isEmpty()) 1 else p.models.size
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatBlock("${phones.size}", "verified on hardware")
                StatBlock("$totalModels", "recipes ready")
                StatBlock(
                    "${shouldWorkProfiles.groupBy { it.family }.size}",
                    "device families",
                )
            }
            val groups = shouldWorkProfiles
                .groupBy { p -> p.family?.trim().takeUnless { f -> f.isNullOrEmpty() } ?: "Other" }
                .toSortedMap()
            groups.forEach { (family, profiles) ->
                val models = profiles
                    .flatMap { p -> p.models.ifEmpty { listOf(p.id) } }
                    .distinct()
                    .sorted()
                val mine = profiles.any { p ->
                    p.release == deviceKernel ||
                        p.models.any { m -> m.equals(deviceModel, ignoreCase = true) }
                }
                FamilySection(
                    family = family,
                    count = models.size,
                    models = models,
                    startOpen = mine,
                )
            }
        }
        Text(
            "Pixel or another phone with an unlockable bootloader? You do not need " +
                "this list at all: root flashes straight from fastboot, no exploit.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun StatBlock(number: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            number,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FamilySection(
    family: String,
    count: Int,
    models: List<String>,
    startOpen: Boolean,
) {
    var open by remember { mutableStateOf(startOpen) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { open = !open }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                family,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$count build" + if (count == 1) "" else "s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (open) "[-]" else "[+]",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        AnimatedVisibility(visible = open) {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                models.forEach { model ->
                    Text(
                        model,
                        style = MaterialTheme.typography.labelSmall,
                        color = Amber,
                        modifier = Modifier
                            .background(Color(0x14F5B74A), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgerEntryCard(entry: LedgerEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${entry.model}  ${entry.profileId ?: "unknown"}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            StatusPill(
                if (entry.verified) "VERIFIED" else entry.outcome.uppercase(),
                if (entry.verified) Mint else outcomeColor(entry.outcome),
            )
        }
        Text(
            entry.kernelRelease,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "method ${entry.method}  outcome ${entry.outcome}",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        entry.note?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


@Composable
private fun SectionCard(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    badgeColor: Color = Mint,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (badge != null) StatusPill(badge, badgeColor)
            }
            content()
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String, mono: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else null,
        )
    }
}

@Composable
private fun MethodChip(label: String, active: Boolean) {
    Text(
        label,
        color = if (active) Color(0xFF04130A) else MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(
                if (active) Mint else MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(50),
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun PlainEnglish(
    text: String,
    teaser: String = "What's this?",
    startOpen: Boolean = false,
) {
    var open by remember { mutableStateOf(startOpen) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x147CFFB2), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable { open = !open }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "IN PLAIN ENGLISH",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (open) "hide" else teaser,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (open) "[-]" else "[+]",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        AnimatedVisibility(visible = open) {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun TechDetails(content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (open) "[-] Hide technical details" else "[+] Show technical details",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = open) {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) { content() }
        }
    }
}

@Composable
internal fun StatusPill(text: String, color: Color) {
    Text(
        text,
        color = Color(0xFF04130A),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(color, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

private fun checkSuId(): String = runCatching {
    val result = ShizukuTransport().exec("su -c id", 15_000)
    when {
        result.timedOut -> "timed out"
        result.exitCode != 0 -> "exit ${result.exitCode}: ${result.stderr.trim()}"
        else -> result.stdout.trim().ifEmpty { "exit 0, no output" }
    }
}.getOrElse { "error: $it" }

private fun outcomeColor(outcome: String): Color = when (outcome) {
    "rooted" -> Mint
    "parked" -> Amber
    "failed" -> Red
    else -> Sky
}

internal fun copyLog(context: Context, log: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("WeBack log", log))
}

private fun shareLog(context: Context, log: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, log)
    }
    context.startActivity(Intent.createChooser(intent, "Share log"))
}

/**
 * Pre-formats this device's latest local run and opens a pre-filled issue on the
 * data repo, the single intake point for ledger promotion. The pasted block is
 * what a maintainer needs to promote the entry into ledger.json.
 */
private fun methodLabel(methodId: String, methodCatalog: MethodCatalog): String {
    val spec = methodCatalog.methods.firstOrNull { it.id == methodId }
    if (spec != null) return listOfNotNull(spec.label, spec.cve).joinToString(" ")
    return when (methodId) {
        "flash" -> "Unlocked bootloader flash"
        else -> methodId
    }
}

private fun shareResult(
    context: Context,
    entry: LedgerEntry?,
    device: DeviceSnapshot,
    methodCatalog: MethodCatalog,
) {
    val local = entry ?: return
    val methodLine = methodLabel(local.method, methodCatalog)
    val text = buildString {
        appendLine("WeBack root report")
        appendLine("Model: ${device.model} (${device.device})")
        appendLine("Android: ${device.android} (SDK ${device.sdk})")
        appendLine("Kernel: ${device.kernelRelease}")
        appendLine("Fingerprint: ${device.fingerprint}")
        appendLine("Profile: ${local.profileId ?: "none"}")
        appendLine("Method: $methodLine")
        appendLine("Outcome: ${local.outcome}${if (local.verified) " (verified)" else ""}")
        local.note?.takeIf { it.isNotBlank() }?.let { appendLine("Note: $it") }
        appendLine("Timestamp: ${local.timestamp}")
    }
    val title = "Ledger entry: ${device.model} ${local.outcome}"
    val url = "https://github.com/${GitHubSource.DEFAULT_REPO}/issues/new" +
        "?title=" + URLEncoder.encode(title, "UTF-8") +
        "&body=" + URLEncoder.encode(text, "UTF-8")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        // No browser: fall back to the plain share sheet.
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share result"))
    }
}

private fun shareLedger(context: Context, entries: List<LedgerEntry>) {
    val text = entries.joinToString("\n") { entry ->
        "${entry.model} ${entry.profileId.orEmpty()} ${entry.method} ${entry.outcome}" +
            (if (entry.verified) " verified" else "") +
            " ${entry.kernelRelease}"
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share ledger"))
}

private fun loadBundledProfiles(context: Context): ProfileCatalog? = runCatching {
    context.assets.open("profiles.json").bufferedReader().use { it.readText() }
        .let(ProfileCatalogCodec::decode)
}.getOrNull()

private fun loadBundledMethods(context: Context): MethodCatalog = runCatching {
    context.assets.open("methods.json").bufferedReader().use { it.readText() }
        .let(MethodCatalogCodec::decode)
}.getOrNull() ?: MethodRegistry.catalog
