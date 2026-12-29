# LuminTap

**One wallet for NFC-A identities, custom APDU responders and Type 4 NDEF tags.** LuminTap is an Android NFC reader and HCE toolkit. Build and test APDU exchanges, share an NDEF tag or schedule system NFC. Rootless UID emulation requires a compatible ROM.

[Download 2.0.0](https://github.com/TitaniumX9000/LuminTap/releases/download/v2.0.0/LuminTap-2.0.0.apk) · [Release notes and checksum](https://github.com/TitaniumX9000/LuminTap/releases/tag/v2.0.0) · [简体中文](README_zh.md)

### What's new in 2.0.0

**Home screen widgets.** Add a widget from Settings → Automation. Unlock your phone, then tap the large widget’s card face to start or stop emulation. Tap the right arrow for the next card. The 1×1 switch controls only the default UID card. Start cards that require a key from Wallet.

On compatible ROMs with system settings access, a widget can temporarily turn NFC on. If NFC was off, LuminTap tries to turn it back off when the last card stops. Wallet now shows when an NFC off window is in effect and when it should end. Widget toggles are disabled while locked.

**Only a grey icon on the home screen?** Open Settings → Automation → Widget help in LuminTap and tap Refresh. If the card is still missing, check background restrictions in App info → Battery, then remove and re-add the widget. For the 1×1 switch, select a UID card in Settings → Auto-Wake → Default card. Auto-Wake can stay off.

### More in 2.0

- **Background HCE & Multi-AID Routing:** Run multiple private `F*` APDU cards and one standard Type 4 NDEF tag concurrently in the background without stealing the default payment wallet. Manage active routes from the top status pill.
- **One wallet for UID, APDU and NDEF cards.** Long-press a card to reorder, pin, duplicate or edit it.
- **UID State Machine & Background Reliability:** Foreground service protection prevents Android from freezing manual UID emulation in the background. New **UID Preactivation** windows inside Automation keep a card active during scheduled hours to avoid Auto-Wake first-tap misses.
- **Smooth Navigation & UI Polish:** Wallet, Studio and Settings share a single window with finger-tracking bottom bar drag (0.28% jank, P95 8 ms in 16-drag test on `vermeer`). Fixed `Theme.dropdown` popup width/offset so it never hides the arrow, moved the UID mask eye icon next to **My Cards → Add**, and fixed the monochrome launcher icon path.
- **Architecture & Safety:** Split `SettingsActivity` into dedicated page modules, introduced `AppState` coalesced broadcasts, async memory-budgeted card art decoding, encrypted backup diff previews, and offline APDU trace replay.

Before reinstalling, create an encrypted backup in Settings and keep its password safe. This includes artwork, HCE profiles, keys, sectors and schedules. Plain UID JSON is for identity transfers only.

- **Set up on your phone.** A guided check shows NFC, HCE and ROM support. Android 12+ can pair locally for optional system access without a computer.
- **[NFC Studio](docs/studio.md)** builds multi-record NDEF tags, generates QR codes offline, tests APDU responses and decodes BER-TLV. Export redacted traces for debugging.
- **[Automation](docs/automation.md)** switches NFC on a weekly schedule, selects cards from a home screen widget and accepts broadcasts from vFlow, Tasker and MacroDroid.
- **[Compatibility](docs/compatibility.md)** shows local diagnostics and guides two-phone tests. Confirm the transmitted UID with an external reader.

| Goal | Where to start |
|---|---|
| Scan and organize NFC cards | Inspect UID, ATQA, SAK and chip type. Choose colors, patterns, icons and notes in the same editor when scanning, adding or editing a card. Scanned identity fields stay locked until you confirm a warning. |
| Use an access card | Check Settings → Permissions for device support. Toggle the default card with the Quick Settings tile or enable Auto-Wake and NFC Schedule. |
| Schedule system NFC on/off | Set weekly off windows such as 23:00–07:00 and 12:30–13:30 without adding or emulating a card. Overnight windows are supported. New overlaps are rejected. |
| Build a custom HCE responder | Set an AID, SELECT response and APDU rules. Test locally or with an external ISO-DEP reader. |
| Edit a MIFARE Classic 1K dump | Import or export binary, hex or complete MCT sector text. Switch between Text and Hex with color-coded manufacturer blocks and sector trailers. |
| Test physical smart cards | The foreground reader retains tag handling after Stop until you leave the page. Use it for custom ISO 7816-4 APDU challenge-response, NTAG 424 DNA SUN verification and SDM configuration, or MIFARE DESFire EV2/EV3 AES-128 mutual authentication. |

Scanning imports public identifiers only. UID emulation cannot reproduce encrypted authentication. Dump edits stay local. **Writing SDM settings changes the physical tag.** Only use cards you are authorized to manage.

[简体中文文档](README_zh.md) · [Changelog](CHANGELOG.md) · [Latest Release](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## Will my phone work?

LuminTap runs without native ABI dependencies on Android 11 (API 30) or later. The manifest requires NFC and HCE. Reading a card, using a transit wallet or seeing “All granted” does not establish support for a specific UID.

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

On a Redmi K70 (`vermeer`), a PCR532 reader verified the preactivated UID, distinct APDU responses from two custom AIDs and a Type 4 NDEF text record. While locked, the phone still exposed the UID and rejected all three HCE SELECT requests. No default wallet was set. Coexistence with another default wallet remains untested. See the [RF test log](docs/pcr532-vermeer.md).

| Device or ROM | Status |
|---|---|
| Redmi K70 (`23113RKC6C`, `vermeer`) · LineageOS 24.0 / Android 17 | NFC-A identity emulation and restoration verified on this combination. Current test phone build is `24.0-20261219-NIGHTLY-vermeer`. |
| crDroid 13.2 | One user reported that LuminTap works. Device model and external UID readback are unconfirmed. |
| POCO F6 Pro, other models or builds of LineageOS, DerpFest, crDroid, Evolution X and AOSP | Not individually verified. A shared codename, chipset or ROM family is insufficient to predict firmware behavior. |
| Stock HyperOS, ColorOS, OriginOS, One UI, Pixel software and others | UID support unverified. If the extension is absent, check the table above for reader, HCE, wallet and file tools that remain available. |

Please share your model, full ROM build, compatibility report and separate results for activation, external readback, restoration and Auto-Wake in [GitHub Issues](https://github.com/TitaniumX9000/LuminTap/issues). Omit UIDs, keys, dumps and raw APDU logs.

---

## Install

### Upgrade from 1.7 or reinstall

1. In the old app, choose Settings → Export Backup (JSON) → Save file. Save to Downloads. Use Import Backup (JSON) → Open file to check the card count, then cancel.
2. **This file covers identity cards only**, including public identifiers, notes and styling. Save keys, sector data, APDU / NDEF configurations and schedules separately. Keep the file private.
3. Try installing over the existing app first. If Android refuses, check the source and version. Only uninstall once you have saved everything you need. Install the target version, then use Settings → Import Backup (JSON) to review and restore the file. Recheck permissions and the default card. Downgrading may also require uninstalling.

### First launch

**LuminTap 2.0** checks NFC, HCE and ROM support for identity emulation on first launch. Skip any permission and revisit Settings → About → Getting started at any time. Scanning and standard HCE work without Write secure settings. UID emulation and scheduled NFC switching require it.

On Android 12 or later, open local pairing and Wireless debugging side by side on Wi-Fi. Enter the connection port first, then open the pairing dialog and enter its separate port and six-digit code. The client connects only to loopback and requests WRITE_SECURE_SETTINGS for the current installation. Forget LuminTap afterward and restore the previous wireless debugging setting. Shizuku, desktop ADB and configured root access are also available.

1. Download `LuminTap-*.apk` from **[Releases](https://github.com/TitaniumX9000/LuminTap/releases/latest)** and install it.
2. For identity emulation on compatible builds, grant `WRITE_SECURE_SETTINGS` once via Shizuku or ADB:

```bash
adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS
```

3. *Optional* Open **Settings → Permissions → Launch via NFC** and confirm registration on supported ROMs. Otherwise, unlock the phone and tap a compatible tag from the launcher. A chooser depends on tag type and system preferences.

**Auto-Wake** listens for a reader field and temporarily activates the selected identity (15 seconds by default). A reader may request the UID before activation finishes. If the first tap fails, move the phone away and tap again. Payment terminals can also trigger Auto-Wake.

**UID preactivation** is optional per window under Settings → Automation → Card schedule. Keep NFC and Auto-Wake on. During the window the scheduled UID stays active and may be readable even while locked. When the window ends, Auto-Wake returns to on-demand activation. Manual sessions take priority. Android may delay transitions during deep sleep, especially without exact alarm access.

---

## Features

- **Hardware NFC-A Identity Emulation**: Emulates public `UID` (4 / 7 / 10 bytes), `ATQA` (`SENS_RES`), and `SAK` (`SEL_RES`) via `NfcOemExtension.emulateNfcTechnologyATag` with multi-signature reflection fallback (7 / 6 / 5 args).
- **Kotlin + Android cryptography** — The app uses system providers for SHA-256, HMAC and AES. The private HCE simulator uses AES-256-GCM and SecureRandom.
- **UID backup** — Save JSON with the system file picker or copy it. Review files or pasted backups before importing. Backups contain card identifiers and notes. Store them privately.
- **Material Design 3 Expressive Wallet**: Dynamic color, full Light/Dark mode, 8 card themes, 4 finishes (`Waves`, `Minimal`, `Grid`, `Lines`), 8 category icons, UID masking, and automatic English / Simplified Chinese localization.
- **One-Tap Quick Settings Tile**: Tap while active to stop emulation and yield NFC routing back to **Google Wallet / Alipay / NFC Pay**; tap while idle to emulate your default card.
- **Automation** Tap a switch to toggle or the row to configure it. Auto-Wake includes a default card and timeout. Haptics and app language are under Preferences. NFC Schedule turns the radio back on after each combined off window. Without exact alarm access, transitions may be delayed.
- **MIFARE Classic Read-Only Encryption Check**: Checks standard default keys when scanning to explain clearly whether a card uses encrypted sectors.
- **NFC Studio**: AES-256-GCM / HMAC-SHA256 challenge-response simulator with live Virtual Tap APDU trace, private HCE AID (`F05441504C414254`), and one-tap **Add to Wallet**.
- **Dump import** — Import a 1024-byte Classic 1K dump or 2048 hex digits via the system picker. Review all 64 blocks before saving. Key presets preserve the trailer access bytes. This edits local data only.
- **Sector editor** — Pick a sector and switch between Text and Hex. Text edits the three data blocks of a binary sector while preserving the trailer. Hex exposes all four blocks. Save applies all pending edits together.
- **Settings** — Auto-Wake, NFC Schedule and Scan on Launch are at the top. Open Permissions to review access and available features.
- **Check for updates** — Tap Settings → About → Check for updates to query GitHub. If your ROM blocks network access per app, check App info → Mobile data usage → Allow network access.

## One wallet, three card types

Tap **+** next to **My Cards**. A UID card uses the NFC-A controller, a custom APDU card responds to a private AID, and an NDEF tag shares text, an HTTP(S) link or a vCard over read-only Type 4 HCE. APDU and NDEF profiles work independently of UID emulation. Tap a row to edit, or its play button to start. A lock asks for the test key. The wallet icon switches profiles, and the overflow menu saves copies or deletes cards.

APDU and NDEF cards enabled in **Wallet** can respond in the background. **Studio** debug sessions run in the foreground. Leaving a session restores Wallet routing.

The APDU log shows the latest session in memory, decodes command headers and response status, and exports to TXT. Logs can include payloads and identifiers. Review them before sharing. Saved HCE profiles stay on the device and are outside the UID-only JSON backup.

### Stateful replies

Open **Edit transitions** to add a command, response and state change. This two-step example returns different data for the same command on successive reads.

```text
start -> ready | 80CA000000 => 019000
ready -> start | 80CA000000 => 029000
```

Run the local test with two lines of `80CA000000`. The initial state is `start`. A state-specific match takes precedence over an unqualified rule or `*`. Leave the next state blank to stay in place. With reader authentication enabled, only explicitly public rules (prefix `?`, e.g. `?start`) may run before verification. SELECT and disconnect reset the session.

## ISO-DEP reader and custom HCE

Open **NFC Studio → Custom HCE**. Try **Run local test** before enabling NFC. To test with two devices, keep the HCE screen open and unlocked, tap **Start HCE**, then use **Reader · Send APDU → Raw APDU → Load HCE example** on the other phone. Tap **Start** and bring the phones together. Use a private AID you control. Leaving the HCE page stops the responder.

| Reader sends | Phone replies | Meaning |
|---|---|---|
| `00A4040007F04C554D494E0100` | `9000` | SELECT the sample AID |
| `80CA000000` | `4C756D696E5461709000` | UTF-8 “LuminTap” and success |
| An unmatched command after selection and any required authentication | `6D00` | No matching rule |

Set a 5–16 byte AID, the SELECT response and one exact `C-APDU => R-APDU` rule per line, including SW1/SW2. For example, `80CA000000 => 4C756D696E5461709000`. Spaces are optional. The reader sends SELECT automatically if the AID field is filled. Leave it empty to send a complete script, one hex command per line. Use only authorized test cards. Commands can change card data.

**Optional reader authentication** uses a LuminTap test protocol. Choose the same algorithm and test key on both devices. Send `0084000010` for a fresh 16-byte challenge, then `0082000008{MAC}` before the custom commands. The reader expands `{MAC}` from the challenge using odd-indexed bytes of AES-CMAC (zero-based) or the first eight bytes of HMAC-SHA256. Each challenge allows one attempt. Reselecting the AID or disconnecting resets authentication. This authenticates the reader only and provides no secure messaging. The saved local configuration includes the rules and script in plain text, excluding the dedicated key field.

**Sector files & private protocol** is collapsed by default. Import or export Classic 1K as 1,024 binary bytes, hex text or MCT. Save editor changes before exporting. Files include all trailer bytes, which may contain keys. Text-only sectors use zero padding and a default trailer. Android HCE does not expose native Classic blocks.

### DIY private HCE v2

Only AID `F05441504C414254` changes. Readers written for v1 must update. Local profiles are reused. This simulator is for controlled tests. Use a high-entropy test secret. Profile secrets are stored in app preferences. The UID backup excludes them. Keep traces private.

1. SELECT with `00A4040008F05441504C414254`. GET INFO `00CA000000` returns four bytes (version `02`, sector, authentication flag, encrypted frame length) followed by `9000`.
2. GET CHALLENGE `0084000010` returns a fresh 16-byte challenge and clears previous authentication. Ignore the trailing status bytes when computing the proof.
3. Derive two 32-byte keys by taking SHA-256 of UTF-8 strings `LuminTapDIYToolbox-v2:auth:` and `LuminTapDIYToolbox-v2:enc:`, each followed immediately by the exact configured sector secret. Context bytes are `02 || sector || challenge` with one byte for sector (00–0F). Send `00 20 00 sector 10` followed by the first 16 bytes of HMAC-SHA256 over that context using the auth key. Each challenge allows one proof attempt.
4. READ `00 B0 sector 00 00` returns a fresh 12-byte IV, ciphertext and a 16-byte GCM tag, followed by `9000`. Decrypt with AES-256-GCM using the enc key, the supplied IV and the same context as associated data. Accept plaintext only after tag verification. Reselecting or disconnecting clears the session.

This is separate from the optional authentication of a custom APDU profile. It does not change the commands sent to physical tags.

## Limitations

- **Encrypted MIFARE Classic (`Crypto-1`) sectors**: LuminTap only emulates public NFC-A identity (`UID`/`ATQA`/`SAK`). It works for UID-only access readers, not for doors that verify encrypted sector data.
- **`0x08` 4-byte UID prefix**: Per ISO/IEC 14443-3 and NCI 2.0, 4-byte UIDs starting with `08` are reserved for random IDs and may not remain fixed on hardware controllers.
- **Payment routing & screen-off**: Toggle the QS tile to yield routing when paying via HCE. Screen-off emulation requires `CE_ON_SCREEN_OFF_STATE=1` and non-zero `SCREEN_OFF_POWER_STATE` in `/vendor/etc/libnfc-*.conf`.
- **Single OEM callback**: AOSP `NfcService` allows one privileged `NfcOemExtension` callback at a time; ROMs with a persistent vendor wallet holding it may conflict.

## Build & Test

The [v1.6.0 tag](https://github.com/TitaniumX9000/LuminTap/tree/v1.6.0) preserves the retired Rust engine. Current builds need neither Cargo nor the NDK. The build uses R8 and runs JVM regression tests before packaging. Both build scripts download Kotlin 2.0.21 and [ZXing Core 3.5.3](https://github.com/zxing/zxing/tree/zxing-3.5.3/core) on first use and verify SHA-256. ZXing is licensed under Apache 2.0.

Use JDK 21 and the Android SDK (platform 35 and build tools 35.0.0).

```bash
# Build APK (Linux / macOS)
ANDROID_HOME=/path/to/sdk ./build.sh

# Build APK (Windows PowerShell)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

## License & Acknowledgements

[Apache License 2.0](LICENSE) · Inspired by [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard) (Apache-2.0).
