# Third-Party Notices

Project code is MIT-licensed (see `LICENSE`). Credits to PoC projects and bundled components are
listed below. Keep this file and the license texts in `licenses/` when redistributing.

## Upstream projects

| Component | Source | License | Notes |
|---|---|---|---|
| Analysis base | https://github.com/jonrazta89/1Root-S26 | MIT | Fork/derivative base |
| CVE-2026-98260 PoC/research | https://github.com/woshigenm/CVE-2026-98260 | MIT | PoC |
| CVE-2026-99491 PoC (S25/S26U) | gsmchen / jonrazta89 | MIT | 99491 engine |
| OneSU | https://github.com/jonrazta89/OneSU-Manager | GPL-3.0 | KernelSU Samsung fork; manager app and kernel module source (kernel/, uapi/) |
| KernelSU | https://github.com/tiann/KernelSU | GPL-3.0 | Kernel module and userspace |
| KernelSU-Next | https://github.com/KernelSU-Next/KernelSU-Next | GPL-3.0 | Module compatibility reference |
| Shizuku | https://github.com/RikkaApps/Shizuku | Apache-2.0 | Shell uid 2000 transport (13.1.5) |

## Android dependencies (Apache-2.0)

- AndroidX core-ktx, activity-compose, lifecycle ViewModel/Compose
- AndroidX Compose (Material3, BOM) if used; JetBrains Compose Multiplatform if kept
- Kotlin standard library, kotlinx.coroutines

## Bundled KernelSU modules (GPL-3.0)

Shipped binaries and their provenance:

- `assets/ksu-ko/android*-kernelsu.ko` (8 GKI builds, Android 12-17): built from the OneSU
  KernelSU fork, https://github.com/jonrazta89/OneSU-Manager (GPL-3.0). Manager-reported
  module version at import: `samsung-v3.3.1-32794-05098c6b-1-g8ee03be8` (32795-6). The exact
  upstream commit was not recorded when the binaries were staged (repo commit `0e15b71`);
  the upstream tree carries the kernel module source (`kernel/`, `uapi/`) and the build
  script (`build-ksu-all.sh`).
- `assets/99491_ksu_module.bin` and `assets/99491_ksu_module_6.1.bin`: 99491 exploit-path
  modules, same OneSU source, patched per `poc/99491/patches/onesu-rkp-far-jump.patch`.

SHA-256 pins: 99491 module `0a45fdd0e95a3bbf7776a6e404dfd4d736590ed6ef9e3b817696802839215ec2`
(6.12/6.6) and `00a4cd9a77cd3ad7089739baf646328f2b3e4e6a750aa72715f5631b2e81a6d2` (6.1).
Bundled `ksu-ko` module hashes live in `assets/module-hashes.txt` and are enforced by
`assets/verify_module.sh` before load.
GPL-3.0 requires source availability for the corresponding binary; the upstream repository
link above satisfies it. Keep `licenses/GPL-3.0.txt` when redistributing.

## Firmware and trademarks

- No proprietary OEM firmware images (for example Samsung) or signing keys are
  redistributed; port tooling takes a user-supplied `boot.img`.
- No affiliation with Samsung, Google, KernelSU, or OneSU. Trademarks belong to their owners.
