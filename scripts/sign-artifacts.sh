#!/usr/bin/env bash
# Sign every shipped artifact with the WeBack EC P-256 signing key.
#
# Signs, in place (writes <file>.sig, base64 DER ECDSA/SHA-256):
#   - weback app assets: manifest.json, methods.json, profiles.json, ledger.json
#   - weback-data repo:  methods.json, profiles.json, ledger.json
#
# The app pins the public half (core/.../Trust.kt) and verifies the chain
# on every launch (verified boot). Re-run this after changing any signed
# file, then commit the regenerated .sig files.
#
# Key location: $WEBACK_SIGNING_KEY (default ~/.config/weback/signing-key.pem).
# Generate one with scripts/generate-signing-key.sh. Never commit the key.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEY="${WEBACK_SIGNING_KEY:-$HOME/.config/weback/signing-key.pem}"
DATA_REPO="${WEBACK_DATA_REPO:-$ROOT/../weback-data}"

[ -f "$KEY" ] || { echo "signing key not found at $KEY" >&2; exit 1; }

sign() {
  local file="$1"
  openssl dgst -sha256 -sign "$KEY" -out /tmp/weback-sig.bin "$file"
  base64 -w0 /tmp/weback-sig.bin > "$file.sig"
  echo "signed $file"
}

cd "$ROOT"
for f in assets/manifest.json assets/methods.json assets/profiles.json assets/ledger.json; do
  sign "$f"
done

if [ -d "$DATA_REPO" ]; then
  cd "$DATA_REPO"
  for f in methods.json profiles.json ledger.json; do
    [ -f "$f" ] && sign "$f"
  done
fi

rm -f /tmp/weback-sig.bin
