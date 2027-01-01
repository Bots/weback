#!/usr/bin/env python3
"""Verify asset manifest coverage, syms dedupe, and APK content/size budget.

Default mode checks assets/ against assets/manifest.json.  --apk checks a
release APK: size budget, required assets, manifest hashes, and that native
binaries are stripped.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
import struct
import subprocess
import tempfile
import zipfile
from pathlib import Path

MANIFEST_NAME = "manifest.json"
SIGNED_ASSETS = ("manifest.json", "methods.json", "profiles.json", "ledger.json")
DEFAULT_MAX_APK_BYTES = 10 * 1024 * 1024
REQUIRED_ASSETS = (
    "run.sh",
    "run_99491.sh",
    "run_a55.sh",
    "clean.sh",
    "verify_module.sh",
    "module-hashes.txt",
    "magicroot",
    "libmagicroot.so",
    "uid0",
    "99491_engine",
    "99491_ksu_module.bin",
    "99491_ksu_module_6.1.bin",
    "profiles.json",
    "methods.json",
    "manifest.json",
)
NATIVE_BINARIES = ("magicroot", "libmagicroot.so", "uid0", "99491_engine")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def elf_section_names(data: bytes) -> list[str]:
    """Return ELF64 section names, or [] when the image is not ELF64."""
    if len(data) < 64 or data[:4] != b"\x7fELF" or data[4] != 2:
        return []
    shoff = int.from_bytes(data[0x28:0x30], "little")
    shentsize = int.from_bytes(data[0x3A:0x3C], "little")
    shnum = int.from_bytes(data[0x3C:0x3E], "little")
    shstrndx = int.from_bytes(data[0x3E:0x40], "little")
    if shentsize < 64 or shnum == 0 or shstrndx >= shnum:
        return []
    shdrs = []
    for i in range(shnum):
        off = shoff + i * shentsize
        if off + 64 > len(data):
            return []
        shdrs.append(struct.unpack_from("<IIQQQQIIQQ", data, off))
    str_off, str_size = shdrs[shstrndx][4], shdrs[shstrndx][5]
    if str_off + str_size > len(data):
        return []
    shstr = data[str_off:str_off + str_size]
    names = []
    for sh in shdrs:
        n = sh[0]
        end = shstr.find(b"\0", n)
        names.append(shstr[n:end].decode("ascii", "replace"))
    return names


def is_stripped(data: bytes) -> bool:
    names = elf_section_names(data)
    if not names:
        return True
    return not any(n == ".symtab" or n.startswith(".debug") for n in names)


def pinned_key() -> Path:
    return Path(__file__).resolve().parent.parent / "trust" / "signing-pub.pem"


def signature_ok(data: bytes, sig_b64: bytes, key: Path) -> bool:
    """ECDSA/SHA-256 over data, base64 DER signature, via the openssl CLI."""
    try:
        der = base64.b64decode(sig_b64.strip())
    except Exception:
        return False
    with tempfile.NamedTemporaryFile(suffix=".sig") as tf:
        tf.write(der)
        tf.flush()
        proc = subprocess.run(
            ["openssl", "dgst", "-sha256", "-verify", str(key),
             "-signature", tf.name],
            input=data, capture_output=True)
    return proc.returncode == 0


def check_signatures(assets: Path) -> list[str]:
    """Verify every bundled asset signature against the pinned public key.

    The app fail-closes on these at launch (verified boot disables ROOT), so
    a stale .sig must fail this gate instead of shipping: v0.2.4 went out
    with a manifest.json whose .sig did not match, and every install booted
    into 'Toolchain failed verification. ROOT is disabled.'
    """
    key = pinned_key()
    if not key.is_file():
        return [f"missing pinned signing key: {key}"]
    errors: list[str] = []
    for name in SIGNED_ASSETS:
        file = assets / name
        sig = assets / f"{name}.sig"
        if not file.is_file() or not sig.is_file():
            errors.append(f"missing signed asset or signature: {name}(.sig)")
            continue
        if not signature_ok(file.read_bytes(), sig.read_bytes(), key):
            errors.append(f"signature mismatch for {name} against pinned key")
    return errors


def check_apk_signatures(zf: zipfile.ZipFile) -> list[str]:
    """Same signature gate for the bundled copies inside a release APK."""
    key = pinned_key()
    if not key.is_file():
        return [f"missing pinned signing key: {key}"]
    errors: list[str] = []
    names = set(zf.namelist())
    for name in SIGNED_ASSETS:
        if f"assets/{name}" not in names or f"assets/{name}.sig" not in names:
            errors.append(f"APK missing signed asset or signature: assets/{name}(.sig)")
            continue
        if not signature_ok(zf.read(f"assets/{name}"), zf.read(f"assets/{name}.sig"), key):
            errors.append(f"APK signature mismatch for assets/{name} against pinned key")
    return errors


def check_assets(assets: Path) -> list[str]:
    errors: list[str] = []
    manifest_path = assets / MANIFEST_NAME
    if not manifest_path.is_file():
        return [f"missing {manifest_path}"]
    manifest = json.loads(manifest_path.read_text())
    if manifest.get("schema") != 1:
        errors.append(f"manifest schema is {manifest.get('schema')!r}, expected 1")
    entries = manifest.get("files")
    if not isinstance(entries, list):
        return errors + ["manifest has no files list"]

    covered = set()
    for entry in entries:
        rel = entry.get("path")
        if not isinstance(rel, str) or not rel:
            errors.append(f"manifest entry without path: {entry!r}")
            continue
        covered.add(rel)
        path = assets / rel
        if not path.is_file():
            errors.append(f"manifest entry missing on disk: {rel}")
            continue
        data = path.read_bytes()
        if entry.get("size") != len(data):
            errors.append(f"size mismatch for {rel}: manifest {entry.get('size')} != {len(data)}")
        if entry.get("sha256") != sha256(data):
            errors.append(f"sha256 mismatch for {rel}")

    on_disk = {
        p.relative_to(assets).as_posix()
        for p in assets.rglob("*")
        if p.is_file()
        and p.relative_to(assets).as_posix()
        not in (MANIFEST_NAME,)  # trust metadata: manifest itself + signatures
        and not p.relative_to(assets).as_posix().endswith(".sig")
    }
    uncovered = sorted(on_disk - covered)
    if uncovered:
        errors.append(f"files not covered by manifest: {uncovered[:5]}")

    syms = [e for e in entries if isinstance(e.get("path"), str) and e["path"].startswith("syms/")]
    hashes = [e.get("sha256") for e in syms]
    if len(hashes) != len(set(hashes)):
        errors.append("syms/ contains duplicate hashes (dedupe invariant broken)")

    return errors


def check_apk(apk: Path, max_bytes: int) -> list[str]:
    errors: list[str] = []
    if not apk.is_file():
        return [f"missing APK: {apk}"]
    size = apk.stat().st_size
    if size > max_bytes:
        errors.append(f"APK size {size} exceeds budget {max_bytes}")
    try:
        zf = zipfile.ZipFile(apk)
    except zipfile.BadZipFile:
        return errors + [f"not a zip/APK: {apk}"]

    names = set(zf.namelist())
    for name in REQUIRED_ASSETS:
        if f"assets/{name}" not in names:
            errors.append(f"APK missing required asset: assets/{name}")
    if "assets/root_stage.sh" in names:
        errors.append("APK still contains assets/root_stage.sh")

    manifest = json.loads(zf.read("assets/manifest.json"))
    for entry in manifest.get("files", []):
        rel = entry.get("path")
        if not isinstance(rel, str):
            continue
        name = f"assets/{rel}"
        if name not in names:
            errors.append(f"APK missing manifest asset: {name}")
            continue
        data = zf.read(name)
        if entry.get("sha256") != sha256(data):
            errors.append(f"APK asset hash mismatch: {name}")

    errors += check_apk_signatures(zf)

    for name in NATIVE_BINARIES:
        data = zf.read(f"assets/{name}")
        if not is_stripped(data):
            errors.append(f"APK native binary not stripped: assets/{name}")

    return errors


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--assets", default="assets")
    ap.add_argument("--apk", default=None)
    ap.add_argument("--max-apk-bytes", type=int, default=DEFAULT_MAX_APK_BYTES)
    args = ap.parse_args()

    assets = Path(args.assets)
    errors = check_assets(assets)
    errors += check_signatures(assets)
    if args.apk:
        errors += check_apk(Path(args.apk), args.max_apk_bytes)

    if errors:
        for err in errors:
            print(f"[!!] {err}")
        return 1
    print(f"[OK] assets verified ({assets})")
    if args.apk:
        apk = Path(args.apk)
        print(f"[OK] APK verified ({apk}, {apk.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
