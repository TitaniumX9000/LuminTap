# LuminTap

**One wallet for NFC-A identities, custom APDU responders and Type 4 NDEF tags.** LuminTap is an Android NFC reader and HCE toolkit. Build and test APDU exchanges, share an NDEF tag or schedule system NFC. Rootless UID emulation requires a compatible ROM.

| Goal | Where to start |
|---|---|
| Scan and organize NFC cards | Inspect UID, ATQA, SAK and chip type. Choose colors, patterns, icons and notes in the same editor when scanning, adding or editing a card. Scanned identity fields stay locked until you confirm a warning. |
| Use an access card | Check Settings → Permissions for device support. Toggle the default card with the Quick Settings tile or enable Auto-Wake and NFC Schedule. |
| Schedule system NFC on/off | Set multiple daily off windows such as 23:00–07:00 and 12:30–13:30 without adding or emulating a card. Overnight and overlapping windows are supported. |
| Build a custom HCE responder | Set an AID, SELECT response and APDU rules. Test locally or with an external ISO-DEP reader. |
| Edit a MIFARE Classic 1K dump | Import or export binary, hex or complete MCT sector text. Switch between Text and Hex with color-coded manufacturer blocks and sector trailers. |
| Test physical smart cards | The foreground reader retains tag handling after Stop until you leave the page. Use it for custom ISO 7816-4 APDU challenge-response, NTAG 424 DNA SUN verification and SDM configuration, or MIFARE DESFire EV2/EV3 AES-128 mutual authentication. |

Scanning imports public identifiers only. UID emulation cannot reproduce encrypted authentication. Dump edits stay local. **Writing SDM settings changes the physical tag.** Only use cards you are authorized to manage.

[简体中文文档](README_zh.md) · [Changelog](CHANGELOG.md) · [Latest Release](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## Will my phone work?

The APK targets ARM64 phones running Android 11 (API 30) or later. The manifest requires NFC and HCE. Reading a card, using a transit wallet or seeing “All granted” does not establish support for a specific UID.

| Feature | Requirements |
|---|---|
| Scan tags or send APDUs | Enable NFC. APDU exchange requires an ISO-DEP card. Reading a UID does not grant access to protected data. |
| Custom APDU cards and read-only Type 4 NDEF tags | Android HCE and a route to LuminTap for the selected AID. No secure settings grant required. [Standard HCE](https://developer.android.com/develop/connectivity/nfc/hce#device-uid) cannot guarantee a fixed UID. |
| Set NFC-A UID, ATQA and SAK | Enable NFC. The ROM must expose callable `NfcAdapter.getNfcOemExtension()` and `NfcOemExtension.emulateNfcTechnologyATag` methods. Grant `WRITE_SECURE_SETTINGS`. The NFC controller and firmware must accept the requested parameters. |
| Auto-Wake | Requires UID support, access to the RF field callback and a running foreground service. Test manual activation first. |
| NFC Schedule | Works independently of cards. Requires secure settings access and a ROM that allows the NFC toggle calls. Without exact alarm access, transitions may be delayed. |

### Check UID support before granting access

Turn NFC on. Open **Settings → About → Copy Compatibility Report** and read the `Capability` field.

- `NO_NFC` / `NFC_OFF` means no adapter is available or NFC is off.
- `NO_API` / `API_BLOCKED` means the app could not find or access a compatible extension. ADB and Shizuku can grant permissions but cannot supply a missing API. Changing the default wallet or Launch via NFC will not add it either.
- `NO_PERMISSION` means the extension was found. Follow the grant instructions below.
- `READY` means local checks passed. Start manual emulation for an authorized test identity, compare the UID on a second reader, then stop and verify recovery. A matching UID alone cannot satisfy a reader that requires cryptographic authentication.

### Device and ROM evidence

| Device or ROM | Status |
|---|---|
| Redmi K70 (`23113RKC6C`, `vermeer`) · LineageOS 24.0 / Android 17 | NFC-A identity emulation and restoration verified on this combination. Current test phone build is `24.0-20261219-NIGHTLY-vermeer`. |
| POCO F6 Pro, other models or builds of LineageOS, DerpFest, crDroid, Evolution X and AOSP | Not individually verified. A shared codename, chipset or ROM family is insufficient to predict firmware behavior. |
| Stock HyperOS, ColorOS, OriginOS, One UI, Pixel software and others | UID support unverified. If the extension is absent, check the table above for reader, HCE, wallet and file tools that remain available. |

Please share your model, full ROM build, compatibility report and separate results for activation, external readback, restoration and Auto-Wake in [GitHub Issues](https://github.com/TitaniumX9000/LuminTap/issues). Omit UIDs, keys, dumps and raw APDU logs.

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

## One wallet, three card types

Tap **+** next to **My Cards**. A UID card uses the NFC-A controller, a custom APDU card responds to a private AID, and an NDEF tag shares text, an HTTP(S) link or a vCard over read-only Type 4 HCE. APDU and NDEF profiles work independently of UID emulation. Tap a row to edit, or its play button to start. A lock asks for the test key. The wallet icon switches profiles, and the overflow menu saves copies or deletes cards. Each HCE screen stops responding when it leaves the foreground.

The APDU log shows the latest session in memory, decodes command headers and response status, and exports to TXT. Logs can include payloads and identifiers. Review them before sharing. Saved HCE profiles stay on the device and are outside the UID-only JSON backup.

### Stateful replies

Open **Edit transitions** to add a command, response and state change. This two-step example returns different data for the same command on successive reads.

```text
start -> ready | 80CA000000 => 019000
ready -> start | 80CA000000 => 029000
```

Run the local test with two lines of `80CA000000`. The initial state is `start`. A state-specific match takes precedence over an unqualified rule or `*`. Leave the next state blank to stay in place. With reader authentication enabled, only explicitly public rules (prefix `?`, e.g. `?start`) may run before verification. SELECT and disconnect reset the session.

## ISO-DEP reader and custom HCE

Open **DIY Toolbox → Custom HCE**. Try **Run local test** before enabling NFC. To test with two devices, keep the HCE screen open and unlocked, tap **Start HCE**, then use **Reader · Send APDU → Raw APDU → Load HCE example** on the other phone. Tap **Start** and bring the phones together. Use a private AID you control. Leaving the HCE page stops the responder.

| Reader sends | Phone replies | Meaning |
|---|---|---|
| `00A4040007F04C554D494E0100` | `9000` | SELECT the sample AID |
| `80CA000000` | `4C756D696E5461709000` | UTF-8 “LuminTap” and success |
| An unmatched command after selection and any required authentication | `6D00` | No matching rule |

Set a 5–16 byte AID, the SELECT response and one exact `C-APDU => R-APDU` rule per line, including SW1/SW2. For example, `80CA000000 => 4C756D696E5461709000`. Spaces are optional. The reader sends SELECT automatically if the AID field is filled. Leave it empty to send a complete script, one hex command per line. Use only authorized test cards. Commands can change card data.

**Optional reader authentication** uses a LuminTap test protocol. Choose the same algorithm and test key on both devices. Send `0084000010` for a fresh 16-byte challenge, then `0082000008{MAC}` before the custom commands. The reader expands `{MAC}` from the challenge using odd-indexed bytes of AES-CMAC (zero-based) or the first eight bytes of HMAC-SHA256. Each challenge allows one attempt. Reselecting the AID or disconnecting resets authentication. This authenticates the reader only and provides no secure messaging. The saved local configuration includes the rules and script in plain text, excluding the dedicated key field.

**Sector files & private protocol** is collapsed by default. Import or export Classic 1K as 1,024 binary bytes, hex text or MCT. Save editor changes before exporting. Files include all trailer bytes, which may contain keys. Text-only sectors use zero padding and a default trailer. Android HCE does not expose native Classic blocks.

## Limitations

- **Encrypted MIFARE Classic (`Crypto-1`) sectors**: LuminTap only emulates public NFC-A identity (`UID`/`ATQA`/`SAK`). It works for UID-only access readers, not for doors that verify encrypted sector data.
- **`0x08` 4-byte UID prefix**: Per ISO/IEC 14443-3 and NCI 2.0, 4-byte UIDs starting with `08` are reserved for random IDs and may not remain fixed on hardware controllers.
- **Payment routing & screen-off**: Toggle the QS tile to yield routing when paying via HCE. Screen-off emulation requires `CE_ON_SCREEN_OFF_STATE=1` and non-zero `SCREEN_OFF_POWER_STATE` in `/vendor/etc/libnfc-*.conf`.
- **Single OEM callback**: AOSP `NfcService` allows one privileged `NfcOemExtension` callback at a time; ROMs with a persistent vendor wallet holding it may conflict.

## Build & Test

The Android app uses Kotlin and a Rust core. Both build scripts download Kotlin 2.0.21 on first use and verify its SHA-256 checksum.

Requires JDK 17+, Android SDK (`platforms/android-35` + `build-tools`), Rust (`aarch64-linux-android`), and Android NDK r27/r28 (optional; falls back to Kotlin only without NDK).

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
