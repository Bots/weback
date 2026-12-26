#!/usr/bin/env bash
# Generate the WeBack artifact signing key (EC P-256).
#
# Creates the private key (never commit, never ship) and the public key.
# After generating, update Trust.SIGNING_KEY_B64 in
# core/src/main/kotlin/dev/bots/weback/core/Trust.kt with the new base64
# SPKI public key, then re-run scripts/sign-artifacts.sh.
set -euo pipefail

DIR="${WEBACK_KEY_DIR:-$HOME/.config/weback}"
KEY="$DIR/signing-key.pem"

[ -f "$KEY" ] && { echo "key already exists at $KEY" >&2; exit 1; }

mkdir -p "$DIR"
openssl ecparam -name prime256v1 -genkey -noout -out "$KEY"
openssl ec -in "$KEY" -pubout -out "$DIR/signing-pub.pem" 2>/dev/null

echo "private key: $KEY"
echo "public key:  $DIR/signing-pub.pem"
echo "base64 SPKI for Trust.SIGNING_KEY_B64:"
grep -v "PUBLIC KEY" "$DIR/signing-pub.pem" | tr -d '\n' | base64 -d | base64 -w0
echo
