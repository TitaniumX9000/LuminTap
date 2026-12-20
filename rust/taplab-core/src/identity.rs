//! Core NFC-A identity model, validation, and protocol classification.
//!
//! Modeled after DerpFest AccessCard's `CardIdentity` / `TypeAIdentityCodec`
//! (Apache-2.0). Never stores or copies encrypted MIFARE Classic sectors or keys.

/// True when a 4-byte UID starts with `0x08`, which ISO/IEC 14443-3 & NCI 2.0
/// reserve for dynamically generated random IDs (controllers may ignore pinning it).
#[inline]
pub fn is_random_rid_prefix(uid: &[u8]) -> bool {
    uid.len() == 4 && uid[0] == 0x08
}

/// Valid NFC-A UID lengths per ISO/IEC 14443-3A.
pub const VALID_UID_LENS: [usize; 3] = [4, 7, 10];

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum IdentityError {
    InvalidUidLength(usize),
    InvalidAtqaLength(usize),
    InvalidSak(i32),
    OddHexLength,
    InvalidHexChar(char),
}

impl IdentityError {
    pub fn as_str(&self) -> &'static str {
        match self {
            IdentityError::InvalidUidLength(_) => "UID length must be 4, 7, or 10 bytes",
            IdentityError::InvalidAtqaLength(_) => "ATQA must be exactly 2 bytes",
            IdentityError::InvalidSak(_) => "SAK must be between 0x00 and 0xFF",
            IdentityError::OddHexLength => "Hex string has odd length",
            IdentityError::InvalidHexChar(_) => "Hex string contains invalid character",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AccessIdentity {
    pub id: String,
    pub name: String,
    pub uid: Vec<u8>,
    pub atqa: [u8; 2],
    pub sak: u8,
    pub note: String,
    pub created_at: i64,
    pub style_id: u8,
    pub icon_id: u8,
    pub pattern_id: u8,
}

impl AccessIdentity {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        id: impl Into<String>,
        name: impl Into<String>,
        uid: Vec<u8>,
        atqa: [u8; 2],
        sak: u8,
        note: impl Into<String>,
        created_at: i64,
        style_id: u8,
        icon_id: u8,
    ) -> Result<Self, IdentityError> {
        Self::new_with_pattern(id, name, uid, atqa, sak, note, created_at, style_id, icon_id, 0)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn new_with_pattern(
        id: impl Into<String>,
        name: impl Into<String>,
        uid: Vec<u8>,
        atqa: [u8; 2],
        sak: u8,
        note: impl Into<String>,
        created_at: i64,
        style_id: u8,
        icon_id: u8,
        pattern_id: u8,
    ) -> Result<Self, IdentityError> {
        if !VALID_UID_LENS.contains(&uid.len()) {
            return Err(IdentityError::InvalidUidLength(uid.len()));
        }
        let name_str = name.into();
        let trimmed = name_str.trim();
        let final_name = if trimmed.is_empty() {
            format!("NFC-A {}B", uid.len())
        } else {
            trimmed.to_string()
        };
        let note_str = note.into().trim().to_string();
        Ok(Self {
            id: id.into(),
            name: final_name,
            uid,
            atqa,
            sak,
            note: note_str,
            created_at,
            style_id: style_id % 8,
            icon_id: icon_id % 8,
            pattern_id: pattern_id % 4,
        })
    }

    /// NCI `LA_BIT_FRAME_SDD` maps directly to `SENS_RES` byte 1 (`atqa[0]`), no reversal.
    #[inline]
    pub fn bit_frame_sdd(&self) -> u8 {
        self.atqa[0]
    }

    /// NCI `LA_PLATFORM_CONFIG` maps directly to `SENS_RES` byte 2 (`atqa[1]`), no reversal.
    #[inline]
    pub fn platform_config(&self) -> u8 {
        self.atqa[1]
    }

    /// NCI `LA_SEL_INFO` maps directly to `SAK`.
    #[inline]
    pub fn sel_info(&self) -> u8 {
        self.sak
    }

    /// True when SAK bit 5 (`0x20`, ISO-DEP / Type 4) is clear (legacy Type-A access card).
    #[inline]
    pub fn is_legacy_type_a(&self) -> bool {
        (self.sak & 0x20) == 0
    }

    /// True when SAK & ATQA match another card's physical anti-collision identity.
    pub fn same_hardware(&self, other: &AccessIdentity) -> bool {
        self.uid == other.uid && self.atqa == other.atqa && self.sak == other.sak
    }

    pub fn uid_hex(&self) -> String {
        hex_encode(&self.uid)
    }

    pub fn uid_spaced(&self) -> String {
        hex_spaced(&self.uid)
    }

    /// Masked UID for privacy/screenshots, preserving first and last byte.
    pub fn uid_masked(&self) -> String {
        if self.uid.len() <= 2 {
            return self.uid_spaced();
        }
        let mut parts = Vec::with_capacity(self.uid.len());
        for (i, b) in self.uid.iter().enumerate() {
            if i == 0 || i == self.uid.len() - 1 {
                parts.push(format!("{:02X}", b));
            } else {
                parts.push("••".to_string());
            }
        }
        parts.join(" ")
    }

    pub fn atqa_hex(&self) -> String {
        hex_encode(&self.atqa)
    }

    pub fn sak_hex(&self) -> String {
        format!("{:02X}", self.sak)
    }

    pub fn summary_line(&self) -> String {
        format!(
            "UID {}  ·  ATQA {}  ·  SAK {}",
            self.uid_spaced(),
            self.atqa_hex(),
            self.sak_hex()
        )
    }

    pub fn chip_label(&self) -> &'static str {
        classify_chip(self.atqa, self.sak, self.uid.len())
    }
}

/// Best-effort human-readable NFC-A chip classification from public SENS_RES/SEL_RES bytes.
pub fn classify_chip(atqa: [u8; 2], sak: u8, uid_len: usize) -> &'static str {
    match (atqa, sak) {
        ([0x04, 0x00], 0x08) | ([0x00, 0x04], 0x08) => "Classic 1K",
        ([0x02, 0x00], 0x18) | ([0x00, 0x02], 0x18) => "Classic 4K",
        ([0x04, 0x00], 0x09) | ([0x00, 0x04], 0x09) => "MIFARE Mini",
        ([0x04, 0x00], 0x28) | ([0x00, 0x04], 0x28) => "Classic 1K · ISO-DEP",
        ([0x44, 0x00], 0x00) | ([0x00, 0x44], 0x00) => "NTAG / UL",
        ([0x44, 0x03], 0x20) | ([0x03, 0x44], 0x20) => "DESFire",
        ([0x04, 0x00], 0x88) | ([0x00, 0x04], 0x88) => "Classic 1K (INF)",
        _ => {
            if (sak & 0x20) != 0 {
                if (sak & 0x08) != 0 {
                    "CPU / Dual"
                } else {
                    "ISO-DEP / Type 4"
                }
            } else if sak == 0x08 {
                "Classic 1K"
            } else if sak == 0x18 {
                "Classic 4K"
            } else if sak == 0x00 {
                "Type 2 (NTAG/UL)"
            } else if uid_len == 7 {
                "NFC-A 7B"
            } else if uid_len == 10 {
                "NFC-A 10B"
            } else {
                "NFC-A"
            }
        }
    }
}

pub fn validate_identity(uid_hex: &str, atqa_hex: &str, sak: i32) -> Result<AccessIdentity, IdentityError> {
    let uid = hex_parse(uid_hex)?;
    if !VALID_UID_LENS.contains(&uid.len()) {
        return Err(IdentityError::InvalidUidLength(uid.len()));
    }
    let atqa_vec = hex_parse(atqa_hex)?;
    if atqa_vec.len() != 2 {
        return Err(IdentityError::InvalidAtqaLength(atqa_vec.len()));
    }
    if !(0..=255).contains(&sak) {
        return Err(IdentityError::InvalidSak(sak));
    }
    AccessIdentity::new(
        "",
        "",
        uid,
        [atqa_vec[0], atqa_vec[1]],
        sak as u8,
        "",
        0,
        0,
        0,
    )
}

pub fn hex_encode(bytes: &[u8]) -> String {
    const LUT: &[u8; 16] = b"0123456789ABCDEF";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(LUT[(b >> 4) as usize] as char);
        out.push(LUT[(b & 0x0F) as usize] as char);
    }
    out
}

pub fn hex_spaced(bytes: &[u8]) -> String {
    if bytes.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(bytes.len() * 3 - 1);
    const LUT: &[u8; 16] = b"0123456789ABCDEF";
    for (i, &b) in bytes.iter().enumerate() {
        if i > 0 {
            out.push(' ');
        }
        out.push(LUT[(b >> 4) as usize] as char);
        out.push(LUT[(b & 0x0F) as usize] as char);
    }
    out
}

/// Parses a hex string, ignoring spaces, colons, dashes, and underscores.
pub fn hex_parse(input: &str) -> Result<Vec<u8>, IdentityError> {
    let mut clean = Vec::with_capacity(input.len());
    for ch in input.chars() {
        if ch.is_ascii_hexdigit() {
            clean.push(ch);
        } else if ch == ' ' || ch == ':' || ch == '-' || ch == '_' || ch == '\t' {
            continue;
        } else {
            return Err(IdentityError::InvalidHexChar(ch));
        }
    }
    if clean.len() % 2 != 0 {
        return Err(IdentityError::OddHexLength);
    }
    let mut out = Vec::with_capacity(clean.len() / 2);
    for pair in clean.chunks_exact(2) {
        let hi = hex_val(pair[0]);
        let lo = hex_val(pair[1]);
        out.push((hi << 4) | lo);
    }
    Ok(out)
}

#[inline]
fn hex_val(ch: char) -> u8 {
    match ch {
        '0'..='9' => (ch as u8) - b'0',
        'a'..='f' => (ch as u8) - b'a' + 10,
        'A'..='F' => (ch as u8) - b'A' + 10,
        _ => 0,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_identity_mapping_no_reversal() {
        let id = validate_identity("04 A1 B2 C3", "0004", 0x08).unwrap();
        assert_eq!(id.bit_frame_sdd(), 0x00);
        assert_eq!(id.platform_config(), 0x04);
        assert_eq!(id.sel_info(), 0x08);
        assert!(id.is_legacy_type_a());
        assert_eq!(id.uid_hex(), "04A1B2C3");
        assert_eq!(id.uid_spaced(), "04 A1 B2 C3");
        assert_eq!(id.uid_masked(), "04 •• •• C3");
        assert_eq!(id.chip_label(), "Classic 1K");
    }

    #[test]
    fn test_dual_interface_card() {
        let id = validate_identity("04 11 22 33", "0400", 0x28).unwrap();
        assert_eq!(id.bit_frame_sdd(), 0x04);
        assert_eq!(id.platform_config(), 0x00);
        assert!(!id.is_legacy_type_a());
        assert_eq!(id.chip_label(), "Classic 1K · ISO-DEP");
    }

    #[test]
    fn test_7b_desfire() {
        let id = validate_identity("01:02:03:04:05:06:07", "0344", 0x20).unwrap();
        assert_eq!(id.uid.len(), 7);
        assert_eq!(id.uid_masked(), "01 •• •• •• •• •• 07");
        assert_eq!(id.chip_label(), "DESFire");
    }

    #[test]
    fn test_invalid_inputs() {
        assert!(validate_identity("010203", "0400", 0x08).is_err());
        assert!(validate_identity("01020304", "04", 0x08).is_err());
        assert!(validate_identity("01020304", "0400", 256).is_err());
        assert!(validate_identity("0102030G", "0400", 0x08).is_err());
        assert!(validate_identity("012", "0400", 0x08).is_err());
    }

    #[test]
    fn test_random_rid_prefix() {
        assert!(is_random_rid_prefix(&[0x08, 0x11, 0x22, 0x33]));
        assert!(!is_random_rid_prefix(&[0x04, 0x11, 0x22, 0x33]));
        assert!(!is_random_rid_prefix(&[0x08, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66]));
    }
}
