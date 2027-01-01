#!/usr/bin/env bash
# Build the native payloads from source with the Android NDK.
# Default NDK: ~/Android/Sdk/ndk/28.2.13676358 (r28c), API 30, arm64-v8a.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/28.2.13676358}"
API="${API:-30}"
HOST_TAG="${HOST_TAG:-linux-x86_64}"
CC="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin/aarch64-linux-android${API}-clang"
OUT="${OUT:-$HERE/build/arm64-v8a}"
OBJ="$OUT/obj"

[ -x "$CC" ] || { echo "clang not found: $CC" >&2; exit 1; }
mkdir -p "$OBJ"

CFLAGS="-O2 -g0 -fPIC -pthread -Wall -Wextra -Wno-unused-parameter -I$HERE"

echo "CC cve98260.c"
"$CC" $CFLAGS -c "$HERE/cve98260.c" -o "$OBJ/cve98260.o"
echo "CC ksu_endgame.c"
"$CC" $CFLAGS -c "$HERE/ksu_endgame.c" -o "$OBJ/ksu_endgame.o"
echo "CC ko_patch.c"
"$CC" $CFLAGS -Dmain=ko_patch_cli -c "$HERE/ko_patch.c" -o "$OBJ/ko_patch.o"

echo "LD libmagicroot.so"
"$CC" -shared -s -pthread -Wl,-soname,libmagicroot.so -Wl,-z,max-page-size=16384 \
    -o "$OUT/libmagicroot.so" "$OBJ/cve98260.o" "$OBJ/ksu_endgame.o" "$OBJ/ko_patch.o"

echo "CC magicroot"
"$CC" -O2 -g0 -s -fPIE -pie -pthread -Wall -Wextra -Wl,-z,max-page-size=16384 \
    -o "$OUT/magicroot" "$HERE/launcher.c" "$OBJ/ksu_endgame.o" "$OBJ/ko_patch.o" -ldl

echo "CC uid0"
"$CC" -O2 -g0 -s -fPIE -pie -pthread -Wall -Wextra -Wno-unused-parameter \
    -Wl,-z,max-page-size=16384 -o "$OUT/uid0" "$HERE/uid0.c"

echo "CC ksu_uapi7_probe"
"$CC" -O2 -g0 -s -fPIE -pie -pthread -Wall -Wextra -Wno-unused-parameter \
    -Wl,-z,max-page-size=16384 -o "$OUT/ksu_uapi7_probe" "$HERE/ksu_uapi7_probe.c"

echo "CC ksu_regrant"
"$CC" -O2 -g0 -s -fPIE -pie -pthread -Wall -Wextra -Wno-unused-parameter \
    -Wl,-z,max-page-size=16384 -o "$OUT/ksu_regrant" "$HERE/ksu_regrant.c"

echo "CC 99491 engine"
CFLAGS99491="-O2 -Wall -Wextra -Wno-unused-parameter -Wno-unused-function -I$HERE"
"$CC" $CFLAGS99491 -c "$HERE/exp99491.c" -o "$OBJ/exp99491.o"
"$CC" $CFLAGS99491 -c "$HERE/hold99491.c" -o "$OBJ/hold99491.o"
"$CC" $CFLAGS99491 -c "$HERE/endgame99491.c" -o "$OBJ/endgame99491.o"
"$CC" -O2 -static -s -o "$OUT/99491_engine" \
    "$OBJ/exp99491.o" "$OBJ/hold99491.o" "$OBJ/endgame99491.o" "$OBJ/ksu_endgame.o" "$OBJ/ko_patch.o"

chmod 755 "$OUT/magicroot" "$OUT/uid0" "$OUT/ksu_regrant" "$OUT/99491_engine"
echo "built $OUT/libmagicroot.so, $OUT/magicroot, $OUT/uid0, $OUT/ksu_regrant, $OUT/99491_engine"

if [ "${1:-}" = "--install" ]; then
    cp "$OUT/libmagicroot.so" "$ROOT/assets/libmagicroot.so"
    cp "$OUT/magicroot" "$ROOT/assets/magicroot"
    cp "$OUT/uid0" "$ROOT/assets/uid0"
    cp "$OUT/ksu_regrant" "$ROOT/assets/ksu_regrant"
    cp "$OUT/99491_engine" "$ROOT/assets/99491_engine"
    chmod 755 "$ROOT/assets/magicroot" "$ROOT/assets/uid0" "$ROOT/assets/ksu_regrant" "$ROOT/assets/99491_engine"
    echo "installed into assets/; run python3 scripts/gen_manifest.py"
fi
