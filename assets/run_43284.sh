#!/system/bin/sh
# CVE-2026-43284 (Dirty Frag) window check.
# Reports whether this build sits in the vulnerable kernel window.
# Does NOT root the phone: the DFRoot engine is not integrated yet and
# the method is registered as untested.
kernel=$(uname -r)
spl=$(getprop ro.build.version.security_patch)
echo "kernel: $kernel"
echo "security patch: $spl"
case "$kernel" in
  *-p84ec37b-*)
    case "$spl" in
      2026-12-*|2027-*)
        echo "[!!] PATCHED: the 2026-12-05 BZL wave carries the CVE-2026-43284 fix."
        exit 1
        ;;
    esac
    ;;
esac
echo "[OK] kernel is inside the CVE-2026-43284 window (pre-fix build)."
echo "[!!] DFRoot engine not integrated yet; method is untested."
exit 0
