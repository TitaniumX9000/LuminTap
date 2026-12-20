$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Read version metadata directly from AndroidManifest.xml
[xml]$manifest = Get-Content -Path "AndroidManifest.xml" -Raw -Encoding UTF8
$versionName = $manifest.manifest.versionName
$versionCode = $manifest.manifest.versionCode
if (-not $versionName) { throw "Could not read android:versionName from AndroidManifest.xml" }
Write-Host "LuminTap build target: v$versionName (versionCode=$versionCode)" -ForegroundColor Cyan

# Resolve Java JDK
if (-not $env:JAVA_HOME -or -not (Test-Path "$env:JAVA_HOME\bin\javac.exe")) {
    $jdkCandidates = @(
        "C:\Program Files\Java\jdk-25.0.4.1",
        "C:\Program Files\Android\openjdk\jdk-21.0.8"
    ) | Where-Object { Test-Path "$_\bin\javac.exe" }
    if ($jdkCandidates.Count -gt 0) {
        $env:JAVA_HOME = $jdkCandidates[0]
    }
}

$env:Path = "$env:JAVA_HOME\bin;$PWD\tools\android-15;$env:Path"
$jar = if ($env:ANDROID_JAR -and (Test-Path $env:ANDROID_JAR)) {
    $env:ANDROID_JAR
} elseif ($env:ANDROID_HOME -and (Test-Path "$env:ANDROID_HOME\platforms\android-35\android.jar")) {
    "$env:ANDROID_HOME\platforms\android-35\android.jar"
} else {
    "$PWD\tools\android-35\android.jar"
}

# Resolve Rust toolchain directly (avoids rustup wrapper friction in isolated shells)
$rustTc = Join-Path $env:USERPROFILE ".rustup\toolchains\stable-x86_64-pc-windows-msvc\bin"
if (Test-Path "$rustTc\rustc.exe") {
    $env:RUSTC = "$rustTc\rustc.exe"
    $cargoExe = "$rustTc\cargo.exe"
} else {
    $cargoExe = "cargo"
}

# Resolve Android NDK (supports ANDROID_NDK_HOME or default D:\dev\Android\ndk\android-ndk-r28c)
$ndkCandidates = @(
    $env:ANDROID_NDK_HOME,
    $env:NDK_HOME,
    "D:\dev\Android\ndk\android-ndk-r28c",
    "$env:LOCALAPPDATA\Android\Sdk\ndk"
) | Where-Object { $_ -and (Test-Path $_) }

$ndkDir = $null
foreach ($cand in $ndkCandidates) {
    if (Test-Path "$cand\toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android30-clang.cmd") {
        $ndkDir = $cand
        break
    }
    $sub = Get-ChildItem $cand -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if ($sub -and (Test-Path "$($sub.FullName)\toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android30-clang.cmd")) {
        $ndkDir = $sub.FullName
        break
    }
}

function RunChecked {
    $exe, $rest = $args
    & $exe @rest
    if ($LASTEXITCODE) { throw "Command failed ($LASTEXITCODE): $exe" }
}

if (Test-Path out) { Remove-Item -Recurse -Force out }
New-Item -ItemType Directory -Path out | Out-Null

# 1. Build Rust core (liblumintap_core.so for arm64-v8a) with 16KB page alignment
$soBuilt = $false
if ($ndkDir) {
    Write-Host "Building Rust core (aarch64-linux-android) using NDK: $ndkDir" -ForegroundColor Cyan
    $clang = "$ndkDir\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe"
    $ar = "$ndkDir\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-ar.exe"
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_AR = $ar
    $env:RUSTFLAGS = "-C link-arg=--target=aarch64-linux-android30 -C link-arg=-Wl,-z,max-page-size=16384"

    Push-Location "rust\lumintap-core"
    try {
        RunChecked $cargoExe build --release --target aarch64-linux-android
    } finally {
        Pop-Location
    }

    $soSrc = "rust\lumintap-core\target\aarch64-linux-android\release\liblumintap_core.so"
    if (!(Test-Path $soSrc)) { throw "Missing compiled Rust library: $soSrc" }
    New-Item -ItemType Directory -Force -Path "out\lib\arm64-v8a" | Out-Null
    Copy-Item $soSrc "out\lib\arm64-v8a\liblumintap_core.so" -Force
    $soSize = (Get-Item $soSrc).Length
    Write-Host "Compiled liblumintap_core.so ($soSize bytes)" -ForegroundColor Green
    $soBuilt = $true
} else {
    Write-Warning "Android NDK not found; packaging APK with Java fallback (no liblumintap_core.so)."
}

# 2. Compile Android resources & link base APK
RunChecked aapt2 compile --dir res -o out/res.zip
RunChecked aapt2 link -I $jar --manifest AndroidManifest.xml --java out/gen -o out/base.apk out/res.zip

# 3. Compile Java shell + generated R.java
$javaFiles = Get-ChildItem -Path "src" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
RunChecked javac -encoding UTF-8 --release 11 -classpath $jar -d out out/gen/net/stellafield/lumintap/R.java @javaFiles

# 4. Dex with D8
$jarArgs = @("cf", "out/program.jar", "-C", "out", "net")
if (Test-Path "out\moe") { $jarArgs += @("-C", "out", "moe") }
RunChecked jar @jarArgs
RunChecked java -cp tools/android-15/lib/d8.jar com.android.tools.r8.D8 --min-api 30 --lib $jar --output out out/program.jar

# 5. Add classes.dex and uncompressed 16KB-aligned native Rust library
RunChecked jar uf out/base.apk -C out classes.dex
if ($soBuilt) {
    RunChecked jar uf0 out/base.apk -C out lib/arm64-v8a/liblumintap_core.so
}

# 6. Zipalign (16KB page alignment when supported)
$alignOk = $false
try {
    & zipalign -P 16 -f 4 out/base.apk out/aligned.apk
    if ($LASTEXITCODE -eq 0) { $alignOk = $true }
} catch {}
if (-not $alignOk) {
    RunChecked zipalign -f 4 out/base.apk out/aligned.apk
}

# 7. Sign & verify (prefers independent release keystore via TAPLAB_* env vars)
$outApk = if ($env:TAPLAB_OUT_APK) { $env:TAPLAB_OUT_APK } else { "LuminTap.apk" }
if ($env:TAPLAB_KEYSTORE -and (Test-Path $env:TAPLAB_KEYSTORE)) {
    $alias = if ($env:TAPLAB_KEY_ALIAS) { $env:TAPLAB_KEY_ALIAS } else { "taplab-release" }
    $storePass = $env:TAPLAB_STORE_PASS
    $keyPass = if ($env:TAPLAB_KEY_PASS) { $env:TAPLAB_KEY_PASS } else { $storePass }
    if (-not $storePass) { throw "TAPLAB_STORE_PASS is required when TAPLAB_KEYSTORE is set" }
    Write-Host "Signing with release keystore: $env:TAPLAB_KEYSTORE (alias=$alias)" -ForegroundColor Cyan
    RunChecked java -jar tools/android-15/lib/apksigner.jar sign `
        --ks $env:TAPLAB_KEYSTORE --ks-key-alias $alias `
        --ks-pass "env:TAPLAB_STORE_PASS" --key-pass "env:TAPLAB_KEY_PASS" `
        --out $outApk out/aligned.apk
} else {
    if (!(Test-Path tools/debug.jks)) {
        RunChecked keytool -genkeypair -alias lab -keyalg RSA -keystore tools/debug.jks -storepass android -keypass android -dname CN=LuminTap -validity 3650
    }
    Write-Host "Signing with local dev keystore: tools/debug.jks" -ForegroundColor Yellow
    RunChecked java -jar tools/android-15/lib/apksigner.jar sign --ks tools/debug.jks --ks-pass pass:android --out $outApk out/aligned.apk
}

RunChecked java -jar tools/android-15/lib/apksigner.jar verify --verbose $outApk | Select-Object -First 8
$apkSize = (Get-Item $outApk).Length
Write-Host "LuminTap $versionName built successfully: $outApk ($apkSize bytes)" -ForegroundColor Green
