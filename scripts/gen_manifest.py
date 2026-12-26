#!/usr/bin/env python3
"""Generate or check assets/manifest.json (path, SHA-256, size per asset)."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

MANIFEST_NAME = "manifest.json"


def collect(assets: Path) -> list[dict]:
    entries = []
    for path in sorted(p for p in assets.rglob("*") if p.is_file()):
        rel = path.relative_to(assets).as_posix()
        if rel == MANIFEST_NAME or rel.endswith(".sig"):
            # manifest itself plus ECDSA signatures are trust metadata,
            # not part of the signed artifact set
            continue
        data = path.read_bytes()
        entries.append({
            "path": rel,
            "sha256": hashlib.sha256(data).hexdigest(),
            "size": len(data),
        })
    return entries


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--assets", default="assets")
    ap.add_argument("--out", default=None)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    assets = Path(args.assets)
    out = Path(args.out) if args.out else assets / MANIFEST_NAME
    entries = collect(assets)

    if args.check:
        current = json.loads(out.read_text())
        expected = current.get("files", [])
        if expected != entries:
            print("[!!] manifest is stale; rerun scripts/gen_manifest.py")
            return 1
        print(f"[OK] manifest covers {len(entries)} files")
        return 0

    payload = {"schema": 1, "files": entries}
    out.write_text(json.dumps(payload, indent=2) + "\n")
    print(f"[OK] wrote {out} with {len(entries)} files")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
