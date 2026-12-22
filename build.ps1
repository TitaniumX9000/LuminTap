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
        "C:\Program Files\Android\openjdk\jdk-21.0.8",
        "C:\Program Files\Java\jdk-25.0.4.1"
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

function RunChecked {
    $exe, $rest = $args
    & $exe @rest
    if ($LASTEXITCODE) { throw "Command failed ($LASTEXITCODE): $exe" }
}

$kotlinLib = "tools/kotlin-2.0.21/kotlinc/lib"
if (!(Test-Path "$kotlinLib/kotlin-compiler.jar")) {
    $zip = "tools/kotlin-compiler-2.0.21.zip"
    RunChecked curl.exe -fLsS --retry 3 -o $zip https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
    if ((Get-FileHash $zip).Hash -ne "0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a") { throw "Invalid Kotlin compiler checksum" }
    Expand-Archive $zip -DestinationPath tools/kotlin-2.0.21 -Force
}
$qr = "tools/zxing-core-3.5.3.jar"
if (!(Test-Path $qr)) {
    RunChecked curl.exe -fLsS --retry 3 -o $qr https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar
}
if ((Get-FileHash $qr -Algorithm SHA256).Hash -ne "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82") { throw "Invalid ZXing checksum" }

$pairing = "tools/Spake2.java"
if (!(Test-Path $pairing)) {
    RunChecked curl.exe -fLsS --retry 3 -o $pairing https://raw.githubusercontent.com/xswl369/android-wireless-debug/05205b6417cac315ad4ab4c83d7680e4dc20d626/wirelessdebug/src/main/java/com/wirelessdebug/service/Spake2.java
}
if ((Get-FileHash $pairing -Algorithm SHA256).Hash -ne "13d31cbaea7dfe3842a8aaf73cccb43dd735eb3ab8dc21bec0bbb2c44976eb79") { throw "Invalid pairing dependency checksum" }

if (Test-Path out/build) { Remove-Item -Recurse -Force out/build }
New-Item -ItemType Directory -Path out/build | Out-Null

# Compile Android resources & link base APK
RunChecked aapt2 compile --dir res -o out/build/res.zip
RunChecked aapt2 link -I $jar --manifest AndroidManifest.xml --java out/build/gen -o out/build/base.apk out/build/res.zip

# Only the resource identifiers are generated Java.
RunChecked javac -encoding UTF-8 --release 11 -classpath $jar -d out/build/resources out/build/gen/net/stellafield/lumintap/R.java $pairing
RunChecked java -cp "$kotlinLib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -jvm-target 11 -cp "out/build/resources;$jar;$qr;$kotlinLib/kotlin-stdlib.jar" -d out/build/classes src

# Run the original JVM regression suites against the Kotlin classes.
$testClasspath = "out/build/classes;out/build/resources;$jar;$qr;$kotlinLib/kotlin-stdlib.jar"
$testFiles = (Get-ChildItem tests -Filter "*.java").FullName
RunChecked javac -encoding UTF-8 --release 11 -cp $testClasspath -d out/build/tests @testFiles
foreach ($suite in 'ApduLabTest', 'NfcPlanTest', 'ToolboxFilesTest','CoreParityTest') {
    RunChecked java -cp "out/build/tests;$testClasspath" "net.stellafield.lumintap.$suite"
}

# Shrink the application and Kotlin standard library
RunChecked jar cf out/build/program.jar -C out/build/resources . -C out/build/classes .
RunChecked java -Xmx2G `
    -cp tools/android-15/lib/d8.jar `
    com.android.tools.r8.R8 `
    --release `
    --min-api 30 `
    --lib $jar `
    --lib "$kotlinLib/annotations-13.0.jar" `
    --pg-conf proguard-rules.pro `
    --output out/build `
    out/build/program.jar `
    $qr "$kotlinLib/kotlin-stdlib.jar"

# Package the optimized DEX
RunChecked jar uf out/build/base.apk -C out/build classes.dex LICENSE NOTICE
# Zipalign (16KB page alignment when supported)
$alignOk = $false
try {
    & zipalign -P 16 -f 4 out/build/base.apk out/build/aligned.apk
    if ($LASTEXITCODE -eq 0) { $alignOk = $true }
} catch {}
if (-not $alignOk) {
    RunChecked zipalign -f 4 out/build/base.apk out/build/aligned.apk
}

# Sign & verify (prefers independent release keystore via TAPLAB_* env vars)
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
        --out $outApk out/build/aligned.apk
} else {
    if (!(Test-Path tools/debug.jks)) {
        RunChecked keytool -genkeypair -alias lab -keyalg RSA -keystore tools/debug.jks -storepass android -keypass android -dname CN=LuminTap -validity 3650
    }
    Write-Host "Signing with local dev keystore: tools/debug.jks" -ForegroundColor Yellow
    RunChecked java -jar tools/android-15/lib/apksigner.jar sign --ks tools/debug.jks --ks-pass pass:android --out $outApk out/build/aligned.apk
}

RunChecked java -jar tools/android-15/lib/apksigner.jar verify --verbose $outApk | Select-Object -First 8
$apkSize = (Get-Item $outApk).Length
Write-Host "LuminTap $versionName built successfully: $outApk ($apkSize bytes)" -ForegroundColor Green
