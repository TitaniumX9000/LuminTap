$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/.."
./build.ps1
if ((Get-Item LuminTap.apk).Length -gt 400000) { throw 'APK exceeds 400 KB' }
git diff --check
if ($LASTEXITCODE) { throw 'Whitespace check failed' }
git hash-object AndroidManifest.xml | Set-Content out/rc1-tested
