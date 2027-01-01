#!/bin/sh
# Rebuilds every port artifact from the vendored sources in this directory.
# Outputs land in third_party/build-out/ for comparison against assets/.
# Requires: Android NDK (r28 used), JDK 17, Android build-tools with d8.
set -e

NDK=${ANDROID_NDK_HOME:-/home/bots/Android/Sdk/ndk/28.2.13676358}
TOOL=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
CC=$TOOL/clang
JDK=${JAVA_HOME:-/home/bots/opt/jdk17}/bin
BT=${ANDROID_BUILD_TOOLS:-/home/bots/Android/Sdk/build-tools/37.0.0}
AJAR=${ANDROID_JAR:-/home/bots/Android/Sdk/platforms/android-34/android.jar}

HERE=$(cd "$(dirname "$0")" && pwd)
OUT=$HERE/build-out
mkdir -p $OUT

# 1. exp99284: standalone wrapper around exploit.c main()
$CC --target=aarch64-linux-android26 -fPIE -pie -O2 -std=c11 -Wall \
    -fno-stack-protector -fomit-frame-pointer -Wl,-z,max-page-size=4096 \
    -o $OUT/exp99284 \
    $HERE/cve-2026-99284/exploit.c $HERE/cve-2026-99284/elf_parser.c \
    $HERE/cve-2026-99284/root_shell.S -llog

# 2. exp43503: standalone driver that #includes dirtyclone.c
$CC --target=aarch64-linux-android26 -fPIE -pie -O2 -std=c11 -Wall \
    -march=armv8-a+crypto -I$HERE/cve-2026-43503 \
    -o $OUT/exp43503 $HERE/cve-2026-43503/main43503.c -llog

# 3. dcshell: interactive client for the @dfi_init relay
$CC --target=aarch64-linux-android21 -fPIE -pie -O2 -std=c11 \
    -o $OUT/dcshell $HERE/cve-2026-43503/dcclient.c

# 4. dc_payload_core.bin: assembled from payload_core.S
$CC --target=aarch64-linux-android21 -c -o $OUT/dc_core.o \
    $HERE/cve-2026-43503/payload_core.S
$TOOL/llvm-objcopy -O binary --only-section=.text $OUT/dc_core.o \
    $OUT/dc_payload_core.bin

# 5. ipsec-setup.jar: app_process IpSec helper (dex inside a jar)
BUILD=$OUT/ipsec-setup-build
rm -rf $BUILD
mkdir -p $BUILD
$JDK/javac -source 11 -target 11 -classpath $AJAR -d $BUILD \
    $HERE/ipsec-setup/IpsecSetup.java
PATH=$JDK:$PATH $BT/d8 --release --lib $AJAR \
    $BUILD/com/weback/ipsec/IpsecSetup.class --output $BUILD
# Deterministic zip: fixed timestamp so rebuilds are byte-identical.
touch -t 202701010000 $BUILD/classes.dex
zip -q -j -X $OUT/ipsec-setup.jar $BUILD/classes.dex
rm -rf $BUILD

echo "build done:"
file $OUT/exp99284 $OUT/exp43503 $OUT/dcshell
ls -l $OUT/dc_payload_core.bin $OUT/ipsec-setup.jar
