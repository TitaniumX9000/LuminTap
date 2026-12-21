#!/usr/bin/env bash
set -euo pipefail

# LuminTap cross-platform build script (Linux / macOS / GitHub Actions)
# Reads versionName & versionCode from AndroidManifest.xml.
# Optional release signing via TAPLAB_KEYSTORE / TAPLAB_KEY_ALIAS / TAPLAB_STORE_PASS / TAPLAB_KEY_PASS.

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

VERSION_NAME="$(grep -oP 'android:versionName="\K[^"]+' AndroidManifest.xml | head -n1)"
VERSION_CODE="$(grep -oP 'android:versionCode="\K[^"]+' AndroidManifest.xml | head -n1)"
echo "LuminTap build target: v${VERSION_NAME} (versionCode=${VERSION_CODE})"

ANDROID_JAR="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
BUILD_TOOLS="${BUILD_TOOLS:-$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n1)}"
OUT_APK="${TAPLAB_OUT_APK:-LuminTap.apk}"

KOTLIN_LIB=tools/kotlin-2.0.21/kotlinc/lib
if [[ ! -f "$KOTLIN_LIB/kotlin-compiler.jar" ]]; then
  mkdir -p tools
  archive=tools/kotlin-compiler-2.0.21.zip
  curl -fLsS --retry 3 -o "$archive" https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
  echo "0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a  $archive" | shasum -a 256 -c -
  unzip -qo "$archive" -d tools/kotlin-2.0.21
fi
rm -rf out/build
mkdir -p out/build

SO_BUILT=0
if [[ -n "${ANDROID_NDK_HOME:-}" ]]; then
  CLANG="$(find "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt" -name "aarch64-linux-android30-clang" | head -n1)"
  AR="$(find "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt" -name "llvm-ar" | head -n1)"
  if [[ -n "$CLANG" ]]; then
    echo "Building Rust core (aarch64-linux-android)..."
    CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CLANG" \
    CARGO_TARGET_AARCH64_LINUX_ANDROID_AR="$AR" \
    RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
      cargo build --manifest-path rust/lumintap-core/Cargo.toml --release --target aarch64-linux-android
    mkdir -p out/build/lib/arm64-v8a
    cp rust/lumintap-core/target/aarch64-linux-android/release/liblumintap_core.so out/build/lib/arm64-v8a/
    SO_BUILT=1
  fi
fi

"$BUILD_TOOLS/aapt2" compile --dir res -o out/build/res.zip
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java out/build/gen -o out/build/base.apk out/build/res.zip
javac -encoding UTF-8 --release 11 -classpath "$ANDROID_JAR" -d out/build/resources out/build/gen/net/stellafield/lumintap/R.java
java -cp "$KOTLIN_LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -jvm-target 11 -cp "out/build/resources:$ANDROID_JAR:$KOTLIN_LIB/kotlin-stdlib.jar" -d out/build/classes src
# Run the original JVM regression suites against the Kotlin classes.
TEST_CP="out/build/classes:out/build/resources:$ANDROID_JAR:$KOTLIN_LIB/kotlin-stdlib.jar"
javac -encoding UTF-8 --release 11 -cp "$TEST_CP" -d out/build/tests tests/*.java
for suite in ApduLabTest NfcPlanTest ToolboxFilesTest; do
  java -cp "out/build/tests:$TEST_CP" "net.stellafield.lumintap.$suite"
done
jar cf out/build/program.jar -C out/build/resources . -C out/build/classes .
java -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --min-api 30 --lib "$ANDROID_JAR" --output out/build out/build/program.jar "$KOTLIN_LIB/kotlin-stdlib.jar"
jar uf out/build/base.apk -C out/build classes.dex
if [[ "$SO_BUILT" -eq 1 ]]; then
  jar uf0 out/build/base.apk -C out/build lib/arm64-v8a/liblumintap_core.so
fi

"$BUILD_TOOLS/zipalign" -P 16 -f 4 out/build/base.apk out/build/aligned.apk || "$BUILD_TOOLS/zipalign" -f 4 out/build/base.apk out/build/aligned.apk

if [[ -n "${TAPLAB_KEYSTORE:-}" && -f "$TAPLAB_KEYSTORE" ]]; then
  ALIAS="${TAPLAB_KEY_ALIAS:-taplab-release}"
  : "${TAPLAB_STORE_PASS:?TAPLAB_STORE_PASS is required when TAPLAB_KEYSTORE is set}"
  export TAPLAB_KEY_PASS="${TAPLAB_KEY_PASS:-$TAPLAB_STORE_PASS}"
  echo "Signing with release keystore: $TAPLAB_KEYSTORE (alias=$ALIAS)"
  "$BUILD_TOOLS/apksigner" sign \
    --ks "$TAPLAB_KEYSTORE" --ks-key-alias "$ALIAS" \
    --ks-pass env:TAPLAB_STORE_PASS --key-pass env:TAPLAB_KEY_PASS \
    --out "$OUT_APK" out/build/aligned.apk
else
  KEYSTORE="${KEYSTORE:-tools/debug.jks}"
  mkdir -p "$(dirname "$KEYSTORE")"
  if [[ ! -f "$KEYSTORE" ]]; then
    keytool -genkeypair -alias lab -keyalg RSA -keystore "$KEYSTORE" -storepass android -keypass android -dname CN=LuminTap -validity 3650
  fi
  echo "Signing with local dev keystore: $KEYSTORE"
  "$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --out "$OUT_APK" out/build/aligned.apk
fi

"$BUILD_TOOLS/apksigner" verify "$OUT_APK"
echo "LuminTap ${VERSION_NAME} built successfully: ${OUT_APK}"
