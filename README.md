# TapLab

**Rootless NFC-A access card wallet & UID emulator for LineageOS 24 / AOSP Android 17 / DerpFest 17**, powered by a zero-dependency **Rust core** and **Material Design 3**.

[简体中文文档](README_zh.md) · [Changelog](CHANGELOG.md) · [Latest Release](https://github.com/TitaniumX9000/TapLab/releases/latest)

---

## Install

1. Download `TapLab-*.apk` from **[Releases](https://github.com/TitaniumX9000/TapLab/releases/latest)** and install it.
2. Grant `WRITE_SECURE_SETTINGS` once via ADB (**no root required**):

```bash
adb shell pm grant net.stellafield.taplab android.permission.WRITE_SECURE_SETTINGS
```

3. *(Optional)* Open **Settings → Launch via NFC** in TapLab and allow it so tapping a physical card opens TapLab directly.

---

## Features

- **Hardware NFC-A Identity Emulation**: Emulates public `UID` (4/7/10 bytes), `ATQA`, and `SAK` via AOSP's `NfcOemExtension.emulateNfcTechnologyATag` with multi-signature reflection fallback (7 / 6 / 5 args).
- **Rust Core (`libtaplab_core.so`, 16KB page aligned)**: Zero-dependency Rust handles identity validation, chip classification, read-only Type 4 NDEF APDU, NCI baseline policy (`DEVICE_BASELINES`), RF debounce, JSON backup codec, schedule math, and the cipher sandbox.
- **Material Design 3 Wallet**: Dynamic color, full Day/Night support, 8 card themes, 4 surface finishes (`Waves`, `Minimal`, `Grid`, `Lines`), 8 category icons, UID masking, and English / Simplified Chinese localization.
- **One-Tap Quick Settings Tile**: Tap to stop emulation and yield NFC routing back to Google Wallet / Alipay, or tap while idle to activate your default card.
- **Auto-Wake & NFC Schedule**: Optional passive RF field auto-emulation plus daily NFC auto on/off windows (e.g. night quiet hours `23:00 → 07:00`).
- **Cipher Card Lab (Toy Sandbox)**: Educational SHA-256 / HMAC-SHA256 / CTR challenge-response simulator with in-app Virtual Tap tracing and private HCE AID (`F05441504C414254`) that can be added to your wallet.
- **Privacy First**: No root, no internet permission, no external storage permission. Local JSON backup/restore only.

## Compatibility & Limits

- **Full emulation**: LineageOS 24.0 / AOSP Android 17 / DerpFest 17 (or forks exposing `NfcOemExtension.emulateNfcTechnologyATag`) + NFC chip supporting `CORE_SET_CONFIG` for `LA_NFCID1` (e.g. NXP SN100/SN110/SN220) + `WRITE_SECURE_SETTINGS` grant.
- **Read-only / Wallet UI**: Stock retail Android 12–16 builds without the OEM extension API.
- **MIFARE Classic encryption**: TapLab only emulates public NFC-A identity (`UID`/`ATQA`/`SAK`), not `Crypto-1` encrypted sectors. It works for UID-only doors, not for readers that verify encrypted sector data.
- **`0x08` 4-byte UID prefix**: Per ISO/IEC 14443-3 and NCI 2.0, 4-byte UIDs starting with `08` are reserved for random IDs and may not stay fixed on hardware controllers.
- **Payment routing & screen-off**: Pause emulation via the QS tile when paying with Google Wallet / Alipay. Screen-off emulation requires `CE_ON_SCREEN_OFF_STATE=1` and non-zero `SCREEN_OFF_POWER_STATE` in the device's `libnfc-*.conf`.
- **Single OEM callback**: AOSP `NfcService` allows only one privileged `NfcOemExtension` callback; ROMs with a persistent vendor wallet holding it may conflict.

## Build & Test

Requires JDK 17+, Android SDK (`platforms/android-35` + `build-tools`), Rust (`aarch64-linux-android` target), and Android NDK r27/r28 (optional; falls back to pure Java without NDK).

```bash
# Rust unit tests
cargo test --lib --manifest-path rust/taplab-core/Cargo.toml

# Build APK (Linux / macOS)
ANDROID_HOME=/path/to/sdk ANDROID_NDK_HOME=/path/to/ndk ./build.sh

# Build APK (Windows PowerShell)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

## License

[Apache License 2.0](LICENSE) · Inspired by [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard) (Apache-2.0).
