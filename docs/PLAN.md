# WeBack (weback) Plan

Status: phases 0-4 largely landed (scaffold, catalog, transport, orchestration, UI through
PR #33; T2.2 deploy manifest landed); phase 5 native/assets consolidation in progress
(T5.4 module SHA-256 pins landed, T5.1 native sources imported and build with NDK r28c,
T5.2 shared endgame landed, T5.3 size budget landed); phase 6 port tooling/release
started (T6.1 port.py, T6.2 docs, T6.3 release script landed). Prebuilt binaries are kept
as oracle until device verification; emulator UI tests landed, SM-S948U on-device evidence
observed (root live, uid=0, ksu context, Enforcing).

WeBack is device agnostic: devices, builds, exploits, and methods are data (profiles and
methods JSON). Samsung/S26 references below are current example data, not hardcoded app
scope.

## 1. Exploits and architecture

### 1.1 Exploit A: CVE-2026-98260 (POSIX CPU timer UAF after failed execve)

Bug: a non-leader thread calls `execve()`. On failure, `de_thread()` / `exec_mmap()` has
already unlinked the thread's pid, but `exit_itimers()` frees the `k_itimer` object without
unlinking its `it.cpu.node` from the task's `posix_cputimers` timerqueue. When the parent
reaps the zombie, `release_task() -> __exit_signal() -> posix_cpu_timers_exit() ->
cleanup_timerqueue() -> timerqueue_del() -> rb_erase()` erases a stale node living in a
freed slab page. Reclaiming that page with attacker data turns the erase into a controlled
write (fake rb-node: parent = node address, left = target).

Engines:

- Fake-cred variant: calibrates the linear-map base from kmem trace events, spawns a
  CLONE_VM helper, leaks its `task_struct`, triggers the exec/de_thread/SIGKILL race with
  2048 CPU timers (victim at index 1024), waits for the RCU free of the victim order-1 slab,
  reclaims it with an 8 KiB AF_UNIX write carrying a fake cred, reaps the zombie so
  `cleanup_timerqueue()` writes the fake cred pointer into `H->cred`, repeats with a zero
  erase to repair uid. Helper only calls `getuid()/geteuid()` (fake cred has
  `security = NULL`).
- Real-cred zero-write variant (uid0): the exec'd child's private cred is leaked from the
  kmem trace, then the stale-node erase writes `[cred + cred_uid_off] = 0` (`cred_uid_off`
  is 8 on 6.12, 4 on 6.1). Child calls `setuid(0)` (kuid == old uid, no CAP_SETUID needed)
  and `execve("/system/bin/sh")`, yielding uid 0 in `u:r:shell:s0`. Defex PED bypass: the
  exec is stalled in `de_thread()` via ptrace, `bprm->cred` is zeroed at uid/gid and
  euid/egid, and `creds_fast_hash[tgid] + KASLR slide` is cleared so the post-exec check
  whitelists root.
- KernelSU endgame: the same primitive appends three writes: `selinux_state - 7`
  (permissive), `cred + 0x40` (`cap_effective`, bit 16), `cred + 8` (loader uid/gid,
  `setfsuid(0)`). The exec'd child loads a patched `kernelsu.ko` (`finit_module` /
  `init_module`, `allow_shell=1`) and the shared endgame (`native/ksu_endgame.c`) installs
  `ksud`, sets KernelSU features, restores enforcing.

Constraints: process must run as Android `shell` (uid 2000) for tracefs and
`/proc/slabinfo`; exact `uname -r` profile match; KASLR slide calibrated at runtime from
the kmem trace call-site; one victim per boot; a missed plant parks a zombie (`PARKED=1`)
and the same boot must not rerun or clean it.

### 1.2 Exploit B: CVE-2026-99491 (Wacom HID UAF)

Bug: the Wacom HID / vendor input-booster teardown leaves a dangling `shared->touch_input`
(`input_dev` freed while still referenced). The exploit creates UHID devices (a minimal
touch device with no EV_KEY/EV_ABS so the input-booster does not pin it, plus a pad) to
reclaim the freed `input_dev` with a fake one. Injecting input events then makes the input
core write into fake `input_dev` fields (`evbit`, `swbit`, `swstate`, `num`, `max`, `vals`
at fixed offsets), which yields a controlled 32-bit write (zero or fixed word) to an
arbitrary address.

Engine:

- 99491 engine: spray setup (AF_UNIX socket pairs), slide leak from the
  `input_allocate_device` kmalloc record (bytes_req 1592), `kcmp(KCMP_VM)` hold to freeze
  the victim inside `exec_mmap()`, then patch `bprm->cred` (uid/gid, euid/egid, caps) while
  the exec is frozen.
- Endgame: fail-closed unless `uname -r` matches the pinned build, a KernelSU-family
  manager is installed, and the module SHA-256 matches the pinned image. Patches the module
  with `ko_patch` (vermagic, kallsyms VAs from the pinned `ko-syms` table, `track_throne ->
  init_cred`), victim child loads it with `finit_module(..., "allow_shell=1")`, GRANT_ROOT
  via the KernelSU reboot magic, then installs `ksud`, saves/restores the feature config
  and verifies `su`.
- Profiles: `99491-profiles/<BUILD>.profile` (release, call-site/global addresses, struct
  offsets) plus a matching `.ko-syms.txt`; module variants `99491_ksu_module.bin`
  (6.12/6.6) and `99491_ksu_module_6.1.bin` (rebuilt OneSU module with the RKP far-jump
  patch).

### 1.3 Current architecture

- Modules: `app` (Android, Kotlin, Compose Material3), `core` (pure Kotlin/JVM catalog,
  protocol, run policy, precheck, journal), `framework` (reusable root test framework:
  MethodSpec, DeviceTarget, TestPlanner, Preflight, OutcomeClassifier, VerificationPolicy,
  TestLedger, GitHubSource).
- App: `MainActivity` + `WeBackApp.kt` (Compose Material3 UI), data (Ledger, RemoteData,
  RunJournal), device (DeviceSnapshot), engine (EngineRunner, PrecheckReader, RootRunner),
  managers (ManagerDetector, SuManagers), transport (ShellTransport, ShizukuTransport).
- Native payloads (prebuilt in assets, sources pending phase 5): `libmagicroot.so`,
  `magicroot` launcher, `uid0`, static `99491_engine` (99491 engine + hold + endgame +
  ko_patch). `ko_patch` rewrites an ELF `.ko`: symbol relocation by KASLR slide, vermagic,
  manager appid, noenforce, track_throne.
- Assets: 4 shell scripts (`run.sh`, `run_99491.sh`, `run_a55.sh`, `clean.sh`),
  `99491-profiles/*.profile` + `.ko-syms.txt`, `ko-syms` tables, 2 module bins,
  `ksu-ko` modules, deduped `syms/` + `manifest.json`.
- Orchestration: Kotlin -> Shizuku shell (uid 2000) -> deploy assets to
  `/data/local/tmp/weback` -> `run.sh` dispatches by `CVE_EXPLOIT_MODE` (98260 default,
  99491 -> `run_99491.sh`). 98260 runs `magicroot` -> `libmagicroot.so`; 99491 runs
  `99491_engine`. Both endgames patch and load a KernelSU module, install `ksud`, then the
  app relaunches the manager and optionally soft-reboots via `ksud soft-reboot`.
- Build: Gradle 9.7.1, AGP 9.3.2, Kotlin 2.4.10, compileSdk 37, buildTools 37.0.0,
  minSdk 30, targetSdk 37, arm64-v8a, R8 minify + shrinkResources on for release.
- CI: local build gate `scripts/build.sh`; GitHub Actions workflows not added yet (the
  `Bots` account is billing-locked for Actions).
- Port automation: `tools/catalog/gen_catalog.py` exists; `tools/port` missing (phase 6).

### 1.4 Open gaps to close

1. Native sources imported under `native/` and build with NDK r28c (`native/build.sh`);
   prebuilt binaries are kept as oracle until device verification. Module SHA-256 pins
   now enforced for both paths via `assets/verify_module.sh` + `assets/module-hashes.txt`
   (T5.4); the shared endgame lives in `native/ksu_endgame.c` (T5.2).
2. UI tests missing (`app/src/androidTest` empty).
3. Port tooling missing (`tools/port`).
4. CI workflows missing (local build gate only).
5. Docs `ARCHITECTURE.md` / `PORTING.md` missing; release keystore/workflow missing.

## 2. Design goals (what "better" means)

- G1 Clean architecture: layered packages, immutable UI state, pure Kotlin core and
  framework modules testable on the JVM.
- G2 One orchestration: a single engine contract for both CVEs, one shared KernelSU
  endgame, explicit state machine, boot-id journal, safe automatic fallback.
- G3 Leaner dependencies: AndroidX Compose + Material3 BOM; Shizuku isolated behind a
  `ShellTransport` interface (Shizuku primary, optional local/adb fallback); R8 minify +
  resource shrink; deduped, lazily staged assets.
- G4 Trust and safety: SHA-256 manifest for every staged asset and module; precheck before
  run; refuse same-boot rerun after PARKED or an attempt; never clean/kill a parked
  launcher; exact profile match with model tie-break; unverified warnings.
- G5 Real tests: JVM unit tests for catalog/matcher/protocol/journal; host tests for
  `ko_patch` ELF rewriting; Python tests for port tooling; shell tests; Compose UI tests
  on the emulator (KVM available on this machine).
- G6 Reproducible assets and licensing: modules tracked or built from pinned source,
  SHA-256 pinned, SBOM/notices, single syms table per release, no untracked binaries in an
  APK, release signed with a real release keystore (not the debug one).
- G7 Port tooling shipped: `tools/port` derives a profile from boot.img + kallsyms,
  extracts the KMI module from a manager APK, builds a union syms table; adding a device
  is data plus a PR, not code.
- G8 UX: Material3, clear step progress, searchable profile picker with badges and
  mismatch warnings, live log with copy/share, run history, i18n, dark/light, accessible.

### 2.1 Current state vs target

| Area | Current state | Target |
|---|---|---|
| App shape | Compose Material3 app in WeBackApp.kt, layered packages, core/framework modules | smaller UI files, ViewModel + immutable state |
| Orchestration | one engine contract, one shared KernelSU endgame, one catalog | explicit state machine, safe automatic fallback |
| Safety | precheck, boot_id journal, PARKED marker; manifest pending | SHA-256 manifest + module pin on both paths |
| Dependencies | AndroidX Compose Material3, Shizuku behind transport, R8 on | consistent deps, local/adb fallback |
| Size | deduped syms, R8 on; size budget pending | <10 MB APK, lazy staging, pinned modules |
| Build/CI | local build gate; no workflows | CI workflow, verify_assets, tools/port |
| Tests | JVM core/framework/app tests; no UI/host C/Python tests | JVM, host C, Python, shell, Compose UI tests |
| Provenance | notices + pinned module hashes for 99491; 98260 pin pending | pinned source/hash, notices, SBOM |

## 3. Target architecture

```
weback/
  app/                          Android app (Kotlin, Compose Material3)
    src/main/java/dev/bots/weback/
      WeBackApp.kt, MainActivity.kt
      ui/                       Compose screens, theme, dialogs
      domain/                   RunStateMachine, models
      data/                     ProfileCatalog, RunJournal, Prefs
      platform/                 ShizukuShellTransport, SuManagers, JobService
      engine/                   EngineRunner, EngineProtocol, AssetDeployer
    src/test/                   JVM unit tests
    src/androidTest/            Compose UI tests
  core/                         pure Kotlin/JVM module (catalog, protocol, journal logic)
    src/main/kotlin/...         ProfileCatalog, ProfileMatcher, EngineProtocol, RunStateMachine
    src/test/kotlin/...         fast JVM tests (no Android)
  native/                       C sources: engine98260.c, engine99491.c, endgame.c, ko_patch.c,
                                launcher.c, ksu_child.h; build script for arm64
  assets/                       profiles.json, syms/, modules/, scripts/
  tools/port/                   Python: derive, extract-module, union-syms, validate + tests
  scripts/                      build_apk.sh, fetch-deps.sh, verify_assets.py
  docs/                         PLAN.md, ARCHITECTURE.md, PORTING.md, SAFETY.md
  .github/workflows/            test.yml, build.yml, port.yml
```

Key contracts:

- Profile catalog: `assets/profiles.json` is the single source of truth, generated from
  profile data + `ko-syms` metadata. Fields: `id`, `models`, `release` (`uname -r`),
  `android`, `oneui`, `beta`, `verified`, `methods` (`98260`, `99491`), `syms`, `module`.
  Kotlin and shell both read the same data; duplicate matching logic is deleted.
- Matcher: exact `uname -r`; if a release is shared by several models (e.g.
  `6.1.162-android14-11` for SM-A556E and SM-S926B), tie-break on `ro.product.model` /
  `ro.product.device`; deterministic order; unknown -> null with a reason string.
- Shell transport: `interface ShellTransport { suspend fun exec(cmd: String): ShellResult;
  fun stream(cmd: String): Flow<String> }`. `ShizukuShellTransport` wraps
  `IShizukuService.newProcess` (Shizuku 13.1.5) with cancellation and timeouts;
  `LocalShellTransport` is a fallback when the app itself runs as uid 2000/0.
- Engine protocol: stable line contract (`DONE`, `PARKED=1`, `FAIL=<reason>`,
  `KSU_CHAIN_OK`, `KSU_CHAIN_HELD`, `KSU_CHAIN_FAIL`, progress lines). Kotlin parses it;
  no grep-polling of `run.log` inside the shell script.
- Run state machine: `Idle -> Precheck -> Deploy -> Running -> Rooted | Parked | Failed ->
  Clean`. Persisted journal (boot_id, profile id, method, outcome, timestamps) in app
  storage, plus the on-device `/data/local/tmp` marker for the native side.
- Safety invariants: one victim per boot (refuse same-boot rerun after PARKED or an
  attempt); SHA-256 verify before loading a module; never clean while parked; never kill
  a parked launcher; fallback 98260 -> 99491 only when the previous attempt is not PARKED.

## 4. Phases and tasks

Each task is small enough to land as one commit; every code task starts with a failing
test. Paths are exact.

### Phase 0: scaffold (done)

- T0.1 Repo `Bots/weback`, `README.md`, `docs/PLAN.md`, `.gitignore`, `LICENSE` (MIT),
  Serena `.serena/project.yml` + `.serena/memories/`. (done)
- T0.2 Gradle: wrapper 9.7.1, `settings.gradle.kts` (`:app`, `:core`, `:framework`),
  `app/build.gradle.kts` (AndroidX Compose BOM, Material3, lifecycle-viewmodel-compose,
  activity-compose, Shizuku 13.1.5, minSdk 30, compileSdk 37, targetSdk 37, R8 on for
  release). `local.properties` gitignored. (done)
  Test: `./gradlew :app:assembleDebug`; verify APK exists.
- T0.3 `scripts/build.sh` local build gate and CI workflow (JVM tests + assembleDebug);
  note the `Bots` Actions billing lock. Local gate done; workflows pending.
- T0.4 (landed) Emulator smoke: `weback-test` AVD (android-34, KVM), install debug APK,
  launch, screenshot; `adb shell pidof dev.bots.weback` non-empty.

### Phase 1: profile catalog + matcher (pure Kotlin, fast tests) (done)

- T1.1 `tools/catalog/gen_catalog.py`: read profile files + `ko-syms` metadata; emit
  `assets/profiles.json`. Test: `pytest tools/catalog/test_gen_catalog.py`; assert every
  profile is represented and no duplicates.
- T1.2 `core/src/main/kotlin/.../ProfileCatalog.kt` + `ProfileMatcher.kt`: parse JSON,
  match by `uname -r`, model tie-break, reason codes.
  Test: `./gradlew :core:test` (fixtures: S948U, S926B/A556E shared release, unknown).
- T1.3 Replace Kotlin `detectAutoProfile` and shell `pick_profile` with catalog lookup;
  delete the `case` fallback. Test: matcher returns the same profile for every fixture.

### Phase 2: transport + deploy manifest (done)

- T2.1 `platform/ShellTransport.kt`, `ShizukuShellTransport.kt`,
  `LocalShellTransport.kt`. Test: JVM fake transport + emulator `newProcess` smoke.
- T2.2 (done) `scripts/gen_manifest.py` -> `assets/manifest.json` (sha256 + size per asset);
  `core/AssetManifest.kt`, `engine/AssetPlanner.kt`, `engine/AssetDeployer.kt`: stage only
  what the chosen profile/method needs, tmp+rename atomically, verify sha256 on device,
  skip unchanged. Test: JVM plan tests (asset set for 98260 vs 99491), manifest tests,
  emulator deploy test landed (`AssetDeployerTest`, 4 tests; found and fixed missing `&&`
  between moves).
- T2.3 Dedupe syms: canonical `syms/<release>.txt`, profiles reference it; remove duplicate
  groups. Test: `scripts/verify_assets.py` asserts unique hashes and manifest coverage.

### Phase 3: orchestration + journal + precheck (largely done)

- T3.1 `core/.../RunStateMachine.kt` + `data/RunJournal.kt`: transitions, boot_id check,
  refuse same-boot rerun after PARKED/attempt, clean-only-when-safe. Test: JVM state tests
  (parked rerun, fallback, clean refusal, process death reload).
- T3.2 `engine/Precheck.kt`: uname -r, model, Android SDK, vendor OS version (if any),
  tracefs/tracing_on, `/proc/slabinfo` readable, SELinux enforcing, boot_id, installed
  manager, Shizuku. Test: JVM parser tests + emulator precheck output.
- T3.3 `core/.../EngineProtocol.kt`: parse DONE / PARKED=1 / FAIL= / KSU_CHAIN_* / progress
  into structured `LogEntry`s with timestamp, level, source. Test: JVM protocol fixtures.
- T3.4 `engine/EngineRunner.kt`: method selection from profile, env contract
  (`CVE_KSU_MANAGER`, appid, lib, `CVE98260_RELEASE`, `CVE_EXPLOIT_MODE`), run through
  transport, parse, update state, relaunch manager, optional soft reboot, safe fallback.
  Test: JVM with a fake engine script that prints DONE/PARKED/FAIL; emulator integration
  landed (`FakeEngineTest`, 4 tests; found and fixed `DONE` classification).
- T3.5 `engine/SuManagers.kt`: detect installed KernelSU-family managers by `libksud.so`
  (native dir or APK zip), picker, disable-modules and auto-soft-reboot prefs. Test: JVM
  zip/package fixtures.

### Phase 4: UI (Compose Material3) (largely done, UI tests open)

- T4.1 Theme (dark/light, AMOLED-friendly), typography, strings (en; optional zh/ru/vi),
  `MainActivity` + `WeBackApp` + ViewModel wiring.
- T4.2 RootScreen: device/profile header (kernel, model, build, Android, vendor OS version
  if any, boot_id), Shizuku card, manager card, profile card (auto match + picker), method
  selector, deploy/run/clean buttons with progress, outcome banner.
- T4.3 (landed) ProfilePicker: `ProfilePickerDialog` with search, family grouping, tablets,
  badges (NEW / verified / untested / methods), and a mismatch warning dialog; manual pick
  overrides the auto match. Scroll-to-accept disclaimer remains to be added.
- T4.4 ConsoleScreen: live log with filter, copy, share/export (FileProvider or SAF), run
  history; InfoScreen: credits, licenses, links, version.
- T4.5 (landed) UI tests: `WeBackUiTest.kt` covers splash Continue and the Root/Details
  tabs; `WeBackComponentsTest.kt` covers the disclaimer gate (`RunConfirmDialog`), button
  states (`PrimaryActionCard`), outcome dialogs (`ResultCard`), and the open-log dialog
  (`LogDialog`, with Copy inside), and the profile picker (`ProfilePickerTest`).
  `./gradlew :app:connectedDebugAndroidTest` passes 24 tests on the `weback-test`
  emulator.

### Phase 5: native/assets consolidation (next)

- T5.1 (sources imported, build verified) Keep the prebuilt C engines initially (98260 +
  99491) behind one CLI contract; build both from source locally/CI with NDK r28c; track
  or build the `ksu-ko` modules from pinned KernelSU-family source (RKP far-jump patch),
  pin SHA-256 in the manifest. Test: `native/build.sh` (rebuilt hashes differ from
  prebuilt; `--install` copies into assets and requires manifest regeneration); host
  `ko_patch` tests against a fixture ELF (pending).
- T5.2 (done) Unify the endgame: `native/ksu_endgame.c` is the one shared module for
  KernelSU patch + load + GRANT_ROOT + ksud install + feature policy; both the 98260 path
  (`cve98260.c`/`launcher.c`) and the 99491 adapter (`endgame99491.c`) call it, and
  `root_stage.sh` is gone. Test: `pytest` for the su-request policy + host ELF tests.
- T5.3 (done) R8 minify + `shrinkResources` (release), strip native binaries (`-s` in
  `native/build.sh`, `llvm-strip` on the oracle assets), size budget (<10 MB APK),
  `scripts/verify_assets.py --apk` asserts required assets, manifest hashes, stripped
  binaries, and size. Test: `./gradlew :app:assembleRelease` + `scripts/verify_assets.py
  --apk` + `tests/python/test_verify_assets.py`.
- T5.4 Safety pins (done): module SHA-256 verified in both paths (not just 99491); fail
  closed on mismatch. Test: `tests/shell/test_module_hash.sh` (corrupted module, missing
  entry, missing manifest).

### Phase 7: device expansion (open)

Strategy and triage live in `docs/EXPANSION.md`; every branch there ends in a concrete
next action.

- T7.1 (landed) Expansion doc: what a phone needs for each exploit, a five-minute adb
  triage with verdicts, the non-Samsung gap list (vendor sepolicy, per-kernel module
  builds, layout tables, profile distribution), and a prioritized candidate list.
- T7.2 (open) Verify the 17 unverified catalog builds on real devices.
- T7.3 (open) Non-Samsung triage: collect precheck output (tracefs, slabinfo, uhid,
  sepolicy) from Pixel and one other vendor before any porting effort.
- T7.4 (open) Per-kernel module builds from pinned KernelSU-family source for
  non-Samsung targets; pin SHA-256 per build.
- T7.5 (open) Publish derived profiles to the remote catalog so new phones do not
  require an app release.

### Phase 6: port tooling, docs, release

- T6.1 (landed) `tools/port/port.py` + `port-manifest.json` + `union-syms.py` + tests:
  derive a profile from vmlinux + kallsyms, extract the KMI module from a manager APK,
  union syms, validate, `apply` appends to the catalog. Test: `tests/python/test_port.py`.
- T6.2 (landed) Docs: `ARCHITECTURE.md`, `PORTING.md`, `SAFETY.md`, `THIRD_PARTY_NOTICES.md`,
  `SBOM.md`, README usage and warnings.
- T6.3 (landed) Release workflow: `scripts/release.sh` builds, verifies, signs with a
  user-supplied release keystore (never committed), prints SHA-256, and publishes a GitHub
  release when `TAG` is set; `.github/workflows/release.yml` runs it on `v*` tags.
- T6.4 (device evidence) Final verification: emulator UI/build (`connectedDebugAndroidTest`
  passes 32 tests on `weback-test`); SM-S948U on-device evidence observed on boot
  `e538379e`: `su -c id` -> `uid=0(root) ... context=u:r:ksu:s0`, `/proc/modules` shows
  `kernelsu ... Live`, SELinux Enforcing; debug APK installed and launched on SM-S948U.
  Record verified flags only after real evidence.
- T6.5 (implemented, device verification pending) App-grant persistence across soft
  reboot. Verified on SM-S948U (2026-12-23): after `ksud soft-reboot`, kernel-side root
  grants for app uids are lost (Root Checker uid 10357 and WeBack uid 10451 both failed
  `su` with ENOENT; the su path hook only rewrites for granted uids). The on-disk
  `/data/adb/ksu/.allowlist` still lists the uids but nothing re-syncs it (ksud has no
  allowlist code; restarting the manager does not help). Re-toggling the app in the
  KernelSU manager Superuser list restores the grant immediately (kernel sets the app's
  root profile; dmesg shows `KDP cred install`). WeBack's own ROOT CHECK is unaffected
  (it runs `su` through Shizuku as shell uid 2000, which is always allowed).
  Fix landed: `native/ksu_regrant` (run as root via su) reads the module's own
  `/data/adb/ksu/.allowlist` (u32 magic 0x7f4b5355, u32 version, N x struct
  app_profile; v2/v3 records migrated like the kernel loader does) and re-issues the
  manager's KSU_IOCTL_SET_APP_PROFILE for every record over a KSU driver fd (reboot
  magic hook, `/dev/ksu` fallback). SET_APP_PROFILE is manager-only in the KernelSU
  supercall permission model, but is_manager() is a pure uid check, so the helper
  borrows the manager identity: KSU_IOCTL_GET_MANAGER_APPID (root-allowed), then
  setresuid to that appid for the ioctls. Also issues REPORT_EVENT(EVENT_POST_FS_DATA)
  first as a no-op belt-and-braces for forks whose post-fs-data hook reloads the
  allowlist. Protocol lines GRANT_TOTAL/APPLIED/FAILED/VERIFIED/DONE/FAIL are parsed by
  `AppGrants.parse` (JVM-tested); the Root tab has an "App root grants" card with a
  Re-apply button (visible once root is live), and the helper stages with every run
  (AssetPlanner COMMON). Remaining: verify on SM-S948U after a real soft reboot that
  re-applied grants let a previously granted app run `su` (dmesg `KDP cred install`).
- T6.6 (landed) Pixel support with unlocked bootloaders. An unlocked Pixel needs no
  exploit: the app reads ro.boot.flash.locked / ro.boot.verifiedbootstate through
  Shizuku and, for an unlocked Pixel, shows a Pixel card with the flash path (patch
  init_boot.img in the KernelSU manager, flash it with fastboot from a PC) and a
  dedicated next step. Core helper `PixelSupport` with JVM tests. The exploit path for
  Pixels (no unlock required) is still open: it needs a 5.10 layout table for
  tools/port and sepolicy triage (shell access to tracefs and /proc/slabinfo).

## 5. Tests and validation

- JVM: `./gradlew :core:test :framework:test :app:testDebugUnitTest`
- Android UI/instrumented: `./gradlew :app:connectedDebugAndroidTest` (emulator, KVM)
- Python tooling: `python3 -m pytest tools/ tests/` + `python3 tests/python/test_gen_manifest.py`
- Shell: `shellcheck scripts/*.sh assets/*.sh` + `bash tests/shell/test_module_hash.sh`
- Host C: `./native/build.sh` (NDK r28c, arm64-v8a) + `make -C native test` (ko_patch ELF fixture, protocol parsing)
- Assets: `python3 scripts/verify_assets.py` (sha256 manifest, dedupe, size budget)
- Emulator smoke: install, launch, fake engine run (DONE/PARKED/FAIL), screenshots
- Device (only if available): SM-S948U real run for the verified profile

## 6. Risks, tradeoffs, open questions

- Real-device proof is the only proof for the exploit; the emulator can verify build, UI,
  staging and protocol, not the kernel exploit. The SM-S948U is available per the user;
  its exact build/Android/vendor OS version still needs to be recorded for the verified
  profile.
- Full clean-room rewrite (user decision): app, engines, and port tooling are rewritten.
  Keep prebuilt binaries as an oracle during bring-up and verify each rewritten engine on
  the SM-S948U before setting `verified`.
- Shizuku cannot be removed for an unrooted uid 2000 shell; it can only be isolated behind
  a transport interface with an optional local fallback.
- KernelSU modules are GPL-3.0; bundling them requires source availability/notices. Some
  bundled module provenance is unknown; this rewrite should pin and document exact sources.
- Toolchain: SDK 37 + build-tools 37.0.0 + NDK r28c are not installed on this machine
  (only android-34/build-tools 34.0.0, JDK 17 at ~/opt/jdk17, Gradle 8.9 at ~/opt); needs
  downloads (~1-2 GB) and 51 GB free disk.
- CI: `Bots` GitHub Actions is billing-locked; Forgejo runner exists for botsmith only.
  Local build script is the reliable gate; CI can be added later.
- Port tooling (`tools/port`) is missing even though docs describe it; port automation
  must be rebuilt from `docs/port-automation.md` + `scripts/adapt.py`.
- `deps.lock` (user-supplied Shizuku jars) contradicts Maven resolution; pick one (Maven
  is simpler; keep deps.lock only for binary assets).
- One victim per boot; the 98260 engine has ~7% readback miss and PARKED states;
  reliability is a hardware property, not something the app can fix.
- Instrumented tests cannot run on the SM-S948U (Android 16): the Espresso idle hook
  calls `InputManager.getInstance`, which is absent on that build, so every UI test
  fails with `NoSuchMethodException`. Run `connectedDebugAndroidTest` on the emulator
  only; device evidence comes from the ledger and manual runs.

### Decisions so far (user answers)

1. Scope: full clean-room rewrite of app, native engines, and port tooling (prebuilt
   binaries kept only as an oracle during bring-up).
2. Test device: SM-S948U is available for on-device verification (build/Android/vendor OS
   version to be recorded).
3. Dependencies: AndroidX Compose Material3 + Shizuku isolated behind transport (local/adb
   fallback optional).
4. Repo/host: current `Bots/weback` public at `/home/bots/Work/weback`; still open
   if the user wants Forgejo/private/another name.
5. CI: still open (local build script + Forgejo mirror vs GitHub Actions on the
   billing-locked `Bots` account).

## 7. GitHub ToS/AUP compliance (do not get banned)

GitHub's Active Malware or Exploits policy explicitly allows dual-use content and posting
exploits "for research into vulnerabilities, malware, or exploits" with educational value;
it only restricts content in rare widespread-abuse cases (usually behind authentication).
Our posture:

- Dual-use local tool, not attack infrastructure/C2/malware CDN; run only on devices you
  own or have permission to test; disclaimer and no-warranty kept in README/docs.
- Not "unlawful or promotes unlawful activities": user-owned devices, research/testing
  framing, no unauthorized access instructions.
- IP: our code MIT with upstream copyright/credits kept; KernelSU modules GPL-3.0 with
  pinned source links, hashes, build instructions and `THIRD_PARTY_NOTICES.md`; no
  proprietary firmware images committed (port tooling takes a user-supplied `boot.img`);
  Samsung/Google trademarks disclaimed, no affiliation.
- No license-key bypass: root is local privilege escalation, not product licensing key
  generation.
- Export/trade controls: user responsibility; SHA-256 and ELF patching are not encryption
  software.
- Compliance notes live in `docs/SAFETY.md`, `THIRD_PARTY_NOTICES.md`, and `SECURITY.md`;
  keep them updated whenever binaries or modules land.
