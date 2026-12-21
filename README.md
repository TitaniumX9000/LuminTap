# LuminTap

LuminTap is an Android NFC reader and local card wallet with rootless NFC-A UID emulation on compatible LineageOS, DerpFest and other AOSP builds. Identity emulation has been tested on the Redmi K70 (vermeer).

| Goal | Where to start |
|---|---|
| Scan and organize NFC cards | Inspect UID, ATQA, SAK and chip type. Open DIY Toolbox from a scan or saved card. Identity fields are locked by default. |
| Use an access card | Check Settings → Permissions for device support. Toggle the default card with the Quick Settings tile or enable Auto-Wake and NFC Schedule. |
| Schedule system NFC on/off | Set multiple daily off windows such as 23:00–07:00 and 12:30–13:30 without adding or emulating a card. Overnight and overlapping windows are supported. |
| Edit a MIFARE Classic 1K dump | Import binary, hex or complete MCT sector text. Switch between Text and Hex with color-coded manufacturer blocks and sector trailers. |
| Test physical smart cards | Use reader mode for custom ISO 7816-4 APDU challenge-response, NTAG 424 DNA SUN verification and SDM configuration, or MIFARE DESFire EV2/EV3 AES-128 mutual authentication. |

Scanning imports public identifiers only. UID emulation cannot reproduce encrypted authentication. Dump edits stay local. **Writing SDM settings changes the physical tag.** Only use cards you are authorized to manage.

[简体中文文档](README_zh.md) · [Changelog](CHANGELOG.md) · [Latest Release](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## Install

1. Download `LuminTap-*.apk` from **[Releases](https://github.com/TitaniumX9000/LuminTap/releases/latest)** and install it.
2. For identity emulation on compatible builds, grant `WRITE_SECURE_SETTINGS` once via Shizuku or ADB:

```bash
adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS
```

3. *Optional* Open **Settings → Permissions → Launch via NFC** and confirm registration on supported ROMs. Otherwise, unlock the phone and tap a compatible tag from the launcher. A chooser depends on tag type and system preferences.

**Auto-Wake** listens for a reader field and temporarily activates the selected identity (15 seconds by default). Manual activation stays on until stopped. On the tested vermeer ROM, the field callback and NFC-A configuration are independent of the default wallet role. Payment terminals can also trigger Auto-Wake. Turn it off before paying if you encounter conflicts.

---

## Verified Devices & ROM Support

| Device / Chipset | ROM / System | Status |
|---|---|---|
| `vermeer` (Redmi K70 / POCO F6 Pro) · NXP SN100 | **LineageOS 24.0** (Android 17) | Verified (NCI `CORE_SET_CONFIG` + `LA_NFCID1` + restore baseline) |
| Xiaomi / Redmi / OnePlus / Sony / Pixel (NXP / ST) | **DerpFest 17**, **crDroid**, **Evolution X**, **AOSP Android 15–17** | Supported when `NfcOemExtension.emulateNfcTechnologyATag` is present |
| Retail Android 12–16 (no OEM extension API) | Stock OEM ROMs | Scanner, wallet UI & DIY Toolbox |

---

## Features

- **Hardware NFC-A Identity Emulation**: Emulates public `UID` (4 / 7 / 10 bytes), `ATQA` (`SENS_RES`), and `SAK` (`SEL_RES`) via `NfcOemExtension.emulateNfcTechnologyATag` with multi-signature reflection fallback (7 / 6 / 5 args).
- **Zero-Dependency Rust Core (`liblumintap_core.so`, 16KB page aligned)**: Identity validation, `0x08` random-RID detection, chip classification (MIFARE Classic / ISO-DEP / DESFire / NTAG), read-only Type 4 NDEF APDU engine, per-device NCI baseline table (`DEVICE_BASELINES`), RF debounce, JSON backup codec, and the DIY Toolbox encryption engine.
- **Material Design 3 Expressive Wallet**: Dynamic color, full Light/Dark mode, 8 card themes, 4 finishes (`Waves`, `Minimal`, `Grid`, `Lines`), 8 category icons, UID masking, and automatic English / Simplified Chinese localization.
- **One-Tap Quick Settings Tile**: Tap while active to stop emulation and yield NFC routing back to **Google Wallet / Alipay / NFC Pay**; tap while idle to emulate your default card.
- **Automation** Tap a switch to toggle or the row to configure it. Auto-Wake includes a default card, timeout and haptics. NFC Schedule turns the radio back on after each combined off window. Without exact alarm access, transitions may be delayed.
- **MIFARE Classic Read-Only Encryption Check**: Checks standard default keys when scanning to explain clearly whether a card uses encrypted sectors.
- **DIY Toolbox**: Pure-Rust SHA-256 / HMAC-SHA256 / CTR challenge-response simulator with live Virtual Tap APDU trace, private HCE AID (`F05441504C414254`), and one-tap **Add to Wallet**.
- **Dump import** — Import a 1024-byte Classic 1K dump or 2048 hex digits via the system picker. Review all 64 blocks before saving. Key presets preserve the trailer access bytes. This edits local data only.
- **Sector editor** — Pick a sector and switch between Text and Hex. Text edits the three data blocks of a binary sector while preserving the trailer. Hex exposes all four blocks. Save applies all pending edits together.
- **Settings** — Auto-Wake, NFC Schedule and Scan on Launch are at the top. Open Permissions to review access and available features.
- **Check for updates** — Tap Settings → About → Check for updates to query GitHub. If your ROM blocks network access per app, check App info → Mobile data usage → Allow network access.

## Limitations

- **Encrypted MIFARE Classic (`Crypto-1`) sectors**: LuminTap only emulates public NFC-A identity (`UID`/`ATQA`/`SAK`). It works for UID-only access readers, not for doors that verify encrypted sector data.
- **`0x08` 4-byte UID prefix**: Per ISO/IEC 14443-3 and NCI 2.0, 4-byte UIDs starting with `08` are reserved for random IDs and may not remain fixed on hardware controllers.
- **Payment routing & screen-off**: Toggle the QS tile to yield routing when paying via HCE. Screen-off emulation requires `CE_ON_SCREEN_OFF_STATE=1` and non-zero `SCREEN_OFF_POWER_STATE` in `/vendor/etc/libnfc-*.conf`.
- **Single OEM callback**: AOSP `NfcService` allows one privileged `NfcOemExtension` callback at a time; ROMs with a persistent vendor wallet holding it may conflict.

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
