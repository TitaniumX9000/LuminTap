# LuminTap

**Rootless NFC-A smart card & access card UID emulator for LineageOS, DerpFest, crDroid, Evolution X, and AOSP (Android 15 / 16 / 17).**  
Powered by a zero-dependency **Rust core** (`liblumintap_core.so`) and **Material Design 3**.

> 免 Root **LineageOS / DerpFest / AOSP 智能卡与门禁卡模拟**（已实测 **Redmi K70 / `vermeer` / POCO F6 Pro** 等 NXP 芯片机型），仅需一次 ADB 授权即可跨设备使用。

[简体中文文档](README_zh.md) · [Changelog](CHANGELOG.md) · [Latest Release](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## Install

1. Download `LuminTap-*.apk` from **[Releases](https://github.com/TitaniumX9000/LuminTap/releases/latest)** and install it.
2. Grant `WRITE_SECURE_SETTINGS` once via ADB (**no root, no Magisk, no flashing**):

```bash
adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS
```

3. *(Optional)* In LuminTap, open **Settings → Launch via NFC** and allow it so tapping a physical card opens LuminTap directly.

---

## Verified Devices & ROM Support

| Device / Chipset | ROM / System | Status |
|---|---|---|
| **Redmi K70** (`vermeer` / POCO F6 Pro) · NXP SN100 | **LineageOS 24.0** (Android 17) | Verified (NCI `CORE_SET_CONFIG` + `LA_NFCID1` + restore baseline) |
| Xiaomi / Redmi / OnePlus / Sony / Pixel (NXP / ST) | **DerpFest 17**, **crDroid**, **Evolution X**, **AOSP Android 15–17** | Supported when `NfcOemExtension.emulateNfcTechnologyATag` is present |
| Retail Android 12–16 (no OEM extension API) | Stock OEM ROMs | Read-only scanner, wallet UI & HCE sandbox |

---

## Features

- **Hardware NFC-A Identity Emulation**: Emulates public `UID` (4 / 7 / 10 bytes), `ATQA` (`SENS_RES`), and `SAK` (`SEL_RES`) via `NfcOemExtension.emulateNfcTechnologyATag` with multi-signature reflection fallback (7 / 6 / 5 args).
- **Zero-Dependency Rust Core (`liblumintap_core.so`, 16KB page aligned)**: Identity validation, `0x08` random-RID detection, chip classification (MIFARE Classic / ISO-DEP / DESFire / NTAG), read-only Type 4 NDEF APDU engine, per-device NCI baseline table (`DEVICE_BASELINES`), RF debounce, JSON backup codec, schedule math, and cipher sandbox.
- **Material Design 3 Expressive Wallet**: Dynamic color, full Light/Dark mode, 8 card themes, 4 finishes (`Waves`, `Minimal`, `Grid`, `Lines`), 8 category icons, UID masking, and automatic English / Simplified Chinese localization.
- **One-Tap Quick Settings Tile**: Tap while active to stop emulation and yield NFC routing back to **Google Wallet / Alipay / NFC Pay**; tap while idle to emulate your default card.
- **Auto-Wake & Daily NFC Schedule**: Optional passive RF field auto-emulation plus scheduled NFC on/off windows (e.g. night quiet hours `23:00 → 07:00`).
- **MIFARE Classic Read-Only Encryption Check**: Checks standard default keys when scanning to explain clearly whether a card uses encrypted sectors (never cracks keys).
- **Cipher Card Lab (Toy Sandbox)**: Pure-Rust SHA-256 / HMAC-SHA256 / CTR challenge-response simulator with live Virtual Tap APDU trace, private HCE AID (`F05441504C414254`), and one-tap **Add to Wallet**.
- **Privacy First**: No root, no internet permission, no external storage permission. Local JSON backup/restore only.

## Limitations

- **Encrypted MIFARE Classic (`Crypto-1`) sectors**: LuminTap only emulates public NFC-A identity (`UID`/`ATQA`/`SAK`). It works for UID-only access readers, not for doors that verify encrypted sector data.
- **`0x08` 4-byte UID prefix**: Per ISO/IEC 14443-3 and NCI 2.0, 4-byte UIDs starting with `08` are reserved for random IDs and may not remain fixed on hardware controllers.
- **Payment routing & screen-off**: Toggle the QS tile to yield routing when paying via HCE. Screen-off emulation requires `CE_ON_SCREEN_OFF_STATE=1` and non-zero `SCREEN_OFF_POWER_STATE` in `/vendor/etc/libnfc-*.conf`.
- **Single OEM callback**: AOSP `NfcService` allows one privileged `NfcOemExtension` callback at a time; ROMs with a persistent vendor wallet holding it may conflict.

## Roadmap

- Optional one-tap `WRITE_SECURE_SETTINGS` grant via **Shizuku** (no PC required).
- Optional **Raw NCI** fallback backend and custom `ATS Historical Bytes` (`0x59`).
- One-tap compatibility report export in Settings for community device PRs.

## Build & Test

Requires JDK 17+, Android SDK (`platforms/android-35` + `build-tools`), Rust (`aarch64-linux-android`), and Android NDK r27/r28 (optional; falls back to pure Java without NDK).

```bash
# Rust unit tests
cargo test --lib --manifest-path rust/lumintap-core/Cargo.toml

# Build APK (Linux / macOS)
ANDROID_HOME=/path/to/sdk ANDROID_NDK_HOME=/path/to/ndk ./build.sh

# Build APK (Windows PowerShell)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

## License & Acknowledgements

[Apache License 2.0](LICENSE) · Inspired by [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard) (Apache-2.0).
