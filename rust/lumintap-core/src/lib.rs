//! LuminTap 1.0 Rust Core — `liblumintap_core.so`
//!
//! Pure, safe, zero-dependency Rust engine for:
//! - ISO/IEC 14443-3A / NFC-A identity validation, hex codec, chip classification
//! - ISO 7816-4 / NFC Forum Type 4 Tag (NDEF) read-only APDU state machine
//! - Version-tolerant card store TSV & JSON backup codec (seamless v0.7 migration)
//! - Cross-device NCI baseline restore policy (`vermeer` vs generic / DerpFest)
//! - Passive RF field wake debouncing & auto-revert policy
//! - MD3-harmonized virtual card visual presets

pub mod diy_toolbox;
pub mod field_policy;
pub mod identity;
pub mod jni_min;
pub mod nci_policy;
pub mod palette;
pub mod schedule;
pub mod store_codec;
pub mod type4;

use std::sync::{Mutex, OnceLock};

pub const ENGINE_VERSION: &str = "1.2.0";

static TYPE4_STATE: OnceLock<Mutex<type4::Type4Engine>> = OnceLock::new();
static FIELD_STATE: OnceLock<Mutex<field_policy::FieldDetector>> = OnceLock::new();
static DIY_TOOLBOX_STATE: OnceLock<Mutex<diy_toolbox::DiyToolboxCardEngine>> = OnceLock::new();

fn type4_mutex() -> &'static Mutex<type4::Type4Engine> {
    TYPE4_STATE.get_or_init(|| Mutex::new(type4::Type4Engine::new()))
}

fn field_mutex() -> &'static Mutex<field_policy::FieldDetector> {
    FIELD_STATE.get_or_init(|| Mutex::new(field_policy::FieldDetector::new(field_policy::DEFAULT_COOLDOWN_MS)))
}

fn diy_toolbox_mutex() -> &'static Mutex<diy_toolbox::DiyToolboxCardEngine> {
    DIY_TOOLBOX_STATE.get_or_init(|| Mutex::new(diy_toolbox::DiyToolboxCardEngine::new()))
}

// ---------------------------------------------------------------------------
// JNI Entry Points for `net.stellafield.lumintap.NativeCore`
// ---------------------------------------------------------------------------

use jni_min::{
    jbytes_to_vec, jstring_to_string, slice_to_jbytes, string_to_jstring, JBoolean, JByteArray,
    JClass, JEnv, JInt, JLong, JString,
};

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_engineVersion(
    env: JEnv,
    _cls: JClass,
) -> JString {
    string_to_jstring(env, ENGINE_VERSION)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_selfTest(
    _env: JEnv,
    _cls: JClass,
) -> JBoolean {
    let id_ok = identity::validate_identity("04A1B2C3", "0004", 0x08)
        .map(|id| id.bit_frame_sdd() == 0x00 && id.platform_config() == 0x04 && id.is_legacy_type_a())
        .unwrap_or(false);

    let mut t = type4::Type4Engine::new();
    let t4_ok = t.exchange(&[0x00, 0xB0, 0x00, 0x00, 0x02]) == [0x69, 0x85]
        && t.exchange(&[0x00, 0xA4, 0x04, 0x00, 0x07, 0xD2, 0x76, 0x00, 0x00, 0x85, 0x01, 0x01, 0x00]) == [0x90, 0x00]
        && t.exchange(&[0x00, 0xD6, 0x00, 0x00, 0x01, 0x00]) == [0x69, 0x86];

    let json_ok = store_codec::import_json(
        "{\"schema\":1,\"autoCardId\":\"\",\"cards\":[]}",
    )
    .is_ok();

    let keys = std::array::from_fn(|_| "k".to_string());
    let payloads = std::array::from_fn(|_| "hi".to_string());
    let diy_toolbox_ok = diy_toolbox::sha256(b"abc")[0] == 0xBA
        && diy_toolbox::run_virtual_tap_trace(&keys, &payloads, "k", 1, 42).contains("DECRYPTED: hi");

    let sched_ok = schedule::is_in_off_window(23 * 60 + 30, 23 * 60, 7 * 60)
        && !schedule::is_in_off_window(12 * 60, 23 * 60, 7 * 60);

    if id_ok && t4_ok && json_ok && diy_toolbox_ok && sched_ok { 1 } else { 0 }
}

/// Returns empty string when valid, or an error description when invalid.
#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_validateIdentity(
    env: JEnv,
    _cls: JClass,
    uid_hex: JString,
    atqa_hex: JString,
    sak: JInt,
) -> JString {
    let u = jstring_to_string(env, uid_hex);
    let a = jstring_to_string(env, atqa_hex);
    match identity::validate_identity(&u, &a, sak) {
        Ok(_) => string_to_jstring(env, ""),
        Err(e) => string_to_jstring(env, e.as_str()),
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_classifyChip(
    env: JEnv,
    _cls: JClass,
    atqa: JByteArray,
    sak: JInt,
    uid_len: JInt,
) -> JString {
    let a = jbytes_to_vec(env, atqa);
    let pair = if a.len() >= 2 { [a[0], a[1]] } else { [0, 0] };
    let label = identity::classify_chip(pair, (sak & 0xFF) as u8, uid_len.max(0) as usize);
    string_to_jstring(env, label)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_isRandomRidPrefix(
    env: JEnv,
    _cls: JClass,
    uid: JByteArray,
) -> JBoolean {
    let v = jbytes_to_vec(env, uid);
    if identity::is_random_rid_prefix(&v) { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_formatUidSpaced(
    env: JEnv,
    _cls: JClass,
    uid: JByteArray,
) -> JString {
    let v = jbytes_to_vec(env, uid);
    string_to_jstring(env, &identity::hex_spaced(&v))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_formatUidMasked(
    env: JEnv,
    _cls: JClass,
    uid: JByteArray,
) -> JString {
    let v = jbytes_to_vec(env, uid);
    if v.len() <= 2 {
        return string_to_jstring(env, &identity::hex_spaced(&v));
    }
    let mut parts = Vec::with_capacity(v.len());
    for (i, b) in v.iter().enumerate() {
        if i == 0 || i == v.len() - 1 {
            parts.push(format!("{:02X}", b));
        } else {
            parts.push("••".to_string());
        }
    }
    string_to_jstring(env, &parts.join(" "))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_parseHex(
    env: JEnv,
    _cls: JClass,
    hex: JString,
) -> JByteArray {
    let s = jstring_to_string(env, hex);
    match identity::hex_parse(&s) {
        Ok(bytes) => slice_to_jbytes(env, &bytes),
        Err(_) => slice_to_jbytes(env, &[]),
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_hexEncode(
    env: JEnv,
    _cls: JClass,
    data: JByteArray,
) -> JString {
    let v = jbytes_to_vec(env, data);
    string_to_jstring(env, &identity::hex_encode(&v))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_shouldPreApplyBaseline(
    env: JEnv,
    _cls: JClass,
    device: JString,
    has_derpfest_state_api: JBoolean,
) -> JBoolean {
    let d = jstring_to_string(env, device);
    let plan = nci_policy::restore_plan_for_device(&d, has_derpfest_state_api != 0);
    if plan.pre_apply_baseline { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_baselineParams(
    env: JEnv,
    _cls: JClass,
    device: JString,
    has_derpfest_state_api: JBoolean,
) -> JByteArray {
    let d = jstring_to_string(env, device);
    let plan = nci_policy::restore_plan_for_device(&d, has_derpfest_state_api != 0);
    if plan.pre_apply_baseline {
        slice_to_jbytes(
            env,
            &[
                plan.sdd,
                plan.platform,
                plan.sel_info,
                plan.temp_uid[0],
                plan.temp_uid[1],
                plan.temp_uid[2],
                plan.temp_uid[3],
            ],
        )
    } else {
        slice_to_jbytes(env, &[])
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_statusMessage(
    env: JEnv,
    _cls: JClass,
    code: JInt,
) -> JString {
    string_to_jstring(env, nci_policy::status_message(code))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_type4Exchange(
    env: JEnv,
    _cls: JClass,
    apdu: JByteArray,
) -> JByteArray {
    let cmd = jbytes_to_vec(env, apdu);
    let resp = match type4_mutex().lock() {
        Ok(mut eng) => eng.exchange(&cmd),
        Err(_) => vec![0x6F, 0x00],
    };
    slice_to_jbytes(env, &resp)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_type4Reset(
    _env: JEnv,
    _cls: JClass,
) {
    if let Ok(mut eng) = type4_mutex().lock() {
        eng.reset_selection();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_type4SetText(
    env: JEnv,
    _cls: JClass,
    lang: JString,
    text: JString,
) {
    let l = jstring_to_string(env, lang);
    let t = jstring_to_string(env, text);
    if let Ok(mut eng) = type4_mutex().lock() {
        eng.set_text(&l, &t);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_type4SetPayload(
    env: JEnv,
    _cls: JClass,
    payload: JByteArray,
) {
    let p = jbytes_to_vec(env, payload);
    if let Ok(mut eng) = type4_mutex().lock() {
        eng.set_payload(&p);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_type4Stats(
    _env: JEnv,
    _cls: JClass,
) -> JLong {
    match type4_mutex().lock() {
        Ok(eng) => (((eng.commands as u64) & 0xFFFF_FFFF) << 32 | ((eng.reads as u64) & 0xFFFF_FFFF)) as JLong,
        Err(_) => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_encodeNdefText(
    env: JEnv,
    _cls: JClass,
    lang: JString,
    text: JString,
) -> JByteArray {
    let l = jstring_to_string(env, lang);
    let t = jstring_to_string(env, text);
    slice_to_jbytes(env, &type4::encode_ndef_text_file(&l, &t))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_decodeNdefText(
    env: JEnv,
    _cls: JClass,
    payload: JByteArray,
) -> JString {
    let p = jbytes_to_vec(env, payload);
    match type4::decode_ndef_text(&p) {
        Some(s) => string_to_jstring(env, &s),
        None => string_to_jstring(env, ""),
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_fieldOnEvent(
    _env: JEnv,
    _cls: JClass,
    active: JBoolean,
    now_ms: JLong,
) -> JBoolean {
    match field_mutex().lock() {
        Ok(mut d) => if d.on_field(active != 0, now_ms) { 1 } else { 0 },
        Err(_) => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_normalizeRevertSeconds(
    _env: JEnv,
    _cls: JClass,
    seconds: JInt,
) -> JInt {
    field_policy::normalize_revert_seconds(seconds)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_exportJsonFromTsv(
    env: JEnv,
    _cls: JClass,
    tsv: JString,
    auto_card_id: JString,
) -> JString {
    let raw = jstring_to_string(env, tsv);
    let auto_id = jstring_to_string(env, auto_card_id);
    let cards = store_codec::deserialize_tsv(&raw);
    string_to_jstring(env, &store_codec::export_json(&cards, &auto_id))
}

/// Returns TSV with an extra first header line `AUTO:<id>` when valid, or empty string on parse error.
#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_importJsonToTsv(
    env: JEnv,
    _cls: JClass,
    json: JString,
) -> JString {
    let raw = jstring_to_string(env, json);
    match store_codec::import_json(&raw) {
        Ok((cards, auto_id)) => {
            let mut out = format!("AUTO:{}\n", auto_id.replace('\n', ""));
            out.push_str(&store_codec::serialize_tsv(&cards));
            string_to_jstring(env, &out)
        }
        Err(_) => string_to_jstring(env, ""),
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_themeStartColor(
    _env: JEnv,
    _cls: JClass,
    style_id: JInt,
) -> JInt {
    palette::get_theme((style_id & 0xFF) as u8).start as JInt
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_themeEndColor(
    _env: JEnv,
    _cls: JClass,
    style_id: JInt,
) -> JInt {
    palette::get_theme((style_id & 0xFF) as u8).end as JInt
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_themeAccentColor(
    _env: JEnv,
    _cls: JClass,
    style_id: JInt,
) -> JInt {
    palette::get_theme((style_id & 0xFF) as u8).accent as JInt
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_themeLabel(
    env: JEnv,
    _cls: JClass,
    style_id: JInt,
) -> JString {
    string_to_jstring(env, palette::get_theme((style_id & 0xFF) as u8).label)
}

// ---------------------------------------------------------------------------
// DIY Toolbox encrypted card engine JNI exports (SHA-256 + HMAC-SHA256 + CTR)
// ---------------------------------------------------------------------------

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxConfigureEncoded(
    env: JEnv,
    _cls: JClass,
    encoded_keys: JString,
    encoded_payloads: JString,
) -> JBoolean {
    let keys = jstring_to_string(env, encoded_keys);
    let payloads = jstring_to_string(env, encoded_payloads);
    let Some(keys) = diy_toolbox::decode_sector_values(&keys) else { return 0 };
    let Some(payloads) = diy_toolbox::decode_sector_values(&payloads) else { return 0 };
    match diy_toolbox_mutex().lock() {
        Ok(mut eng) => {
            eng.configure(&keys, &payloads);
            1
        }
        Err(_) => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxExchange(
    env: JEnv,
    _cls: JClass,
    apdu: JByteArray,
    seed_ms: JLong,
) -> JByteArray {
    let cmd = jbytes_to_vec(env, apdu);
    let resp = match diy_toolbox_mutex().lock() {
        Ok(mut eng) => eng.exchange(&cmd, seed_ms as u64),
        Err(_) => vec![0x6F, 0x00],
    };
    slice_to_jbytes(env, &resp)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxReset(
    _env: JEnv,
    _cls: JClass,
) {
    if let Ok(mut eng) = diy_toolbox_mutex().lock() {
        eng.reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxStats(
    _env: JEnv,
    _cls: JClass,
) -> JLong {
    match diy_toolbox_mutex().lock() {
        Ok(eng) => (((eng.commands as u64) & 0xFFFF_FFFF) << 32 | ((eng.auth_ok_count as u64) & 0xFFFF_FFFF)) as JLong,
        Err(_) => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyPreviewHex(
    env: JEnv, _cls: JClass, key: JString, payload: JString, sector: JInt,
) -> JString {
    let key = jstring_to_string(env, key);
    let payload = jstring_to_string(env, payload);
    string_to_jstring(env, &diy_toolbox::preview_hex(&key, &payload, (sector & 15) as u8))
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxCiphertextHex(
    env: JEnv,
    _cls: JClass,
    sector: JInt,
) -> JString {
    let hex = match diy_toolbox_mutex().lock() {
        Ok(eng) => identity::hex_encode(eng.ciphertext((sector & 0x0F) as u8)),
        Err(_) => String::new(),
    };
    string_to_jstring(env, &hex)
}

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_diyToolboxVirtualTapEncoded(
    env: JEnv,
    _cls: JClass,
    encoded_keys: JString,
    encoded_payloads: JString,
    reader_key: JString,
    sector: JInt,
    seed_ms: JLong,
) -> JString {
    let encoded_keys = jstring_to_string(env, encoded_keys);
    let encoded_payloads = jstring_to_string(env, encoded_payloads);
    let rk = jstring_to_string(env, reader_key);
    let Some(keys) = diy_toolbox::decode_sector_values(&encoded_keys) else {
        return string_to_jstring(env, "Invalid 16-sector key configuration");
    };
    let Some(payloads) = diy_toolbox::decode_sector_values(&encoded_payloads) else {
        return string_to_jstring(env, "Invalid 16-sector payload configuration");
    };
    let trace = diy_toolbox::run_virtual_tap_trace(
        &keys,
        &payloads,
        &rk,
        (sector & 0x0F) as u8,
        seed_ms as u64,
    );
    string_to_jstring(env, &trace)
}

// ---------------------------------------------------------------------------
// NFC Auto On/Off Schedule JNI Exports
// ---------------------------------------------------------------------------

#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_schedInOffWindow(
    _env: JEnv,
    _cls: JClass,
    now_min: JInt,
    off_min: JInt,
    on_min: JInt,
) -> JBoolean {
    if schedule::is_in_off_window(now_min, off_min, on_min) { 1 } else { 0 }
}

/// Returns packed `((target_on ? 1 : 0) << 16) | (delta_minutes & 0xFFFF)`.
#[no_mangle]
pub unsafe extern "system" fn Java_net_stellafield_lumintap_NativeCore_schedNextTransition(
    _env: JEnv,
    _cls: JClass,
    now_min: JInt,
    off_min: JInt,
    on_min: JInt,
) -> JInt {
    let (next_on, delta) = schedule::next_transition(now_min, off_min, on_min);
    ((if next_on { 1 } else { 0 }) << 16) | (delta & 0xFFFF)
}
