//! ISO 7816-4 / NFC Forum Type 4 Tag (NDEF) APDU state machine.
//!
//! Read-only by design: rejects `UPDATE BINARY` (`0xD6`) with `6986`.

pub const NDEF_AID: [u8; 7] = [0xD2, 0x76, 0x00, 0x00, 0x85, 0x01, 0x01];
pub const NDEF_AID_HEX: &str = "D2760000850101";

/// Capability Container (E103) — 15 bytes, read-only, max NDEF file size 0x0100.
pub const CC_FILE: [u8; 15] = [
    0x00, 0x0F, 0x20, 0x00, 0xFF, 0x00, 0xFF, 0x04, 0x06, 0xE1, 0x04, 0x01, 0x00, 0x00, 0xFF,
];

/// Default NDEF Text record: "LuminTap K70" (lang "en").
pub const DEFAULT_NDEF_TEXT_FILE: [u8; 21] = [
    0x00, 0x13, 0xD1, 0x01, 0x0F, 0x54, 0x02, b'e', b'n', b'L', b'u', b'm', b'i', b'n', b'T',
    b'a', b'p', b' ', b'K', b'7', b'0',
];

const SW_OK: [u8; 2] = [0x90, 0x00];
const SW_WRONG_LENGTH: [u8; 2] = [0x67, 0x00];
const SW_FILE_NOT_FOUND: [u8; 2] = [0x6A, 0x82];
const SW_WRONG_PARAMS: [u8; 2] = [0x6B, 0x00];
const SW_CONDITIONS_NOT_SATISFIED: [u8; 2] = [0x69, 0x85];
const SW_COMMAND_NOT_ALLOWED: [u8; 2] = [0x69, 0x86];
const SW_INS_NOT_SUPPORTED: [u8; 2] = [0x6D, 0x00];
const SW_CLA_NOT_SUPPORTED: [u8; 2] = [0x6E, 0x00];

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum SelectedFile {
    None,
    Cc,
    Ndef,
}

#[derive(Debug, Clone)]
pub struct Type4Engine {
    app_selected: bool,
    file: SelectedFile,
    payload: Vec<u8>,
    pub commands: u64,
    pub reads: u64,
    read_complete: bool,
}

impl Default for Type4Engine {
    fn default() -> Self {
        Self::new()
    }
}

impl Type4Engine {
    pub fn new() -> Self {
        Self {
            app_selected: false,
            file: SelectedFile::None,
            payload: DEFAULT_NDEF_TEXT_FILE.to_vec(),
            commands: 0,
            reads: 0,
            read_complete: false,
        }
    }

    pub fn set_payload(&mut self, data: &[u8]) {
        if !data.is_empty() && data.len() <= 258 {
            self.payload = data.to_vec();
        }
    }

    pub fn set_text(&mut self, lang: &str, text: &str) {
        self.payload = encode_ndef_text_file(lang, text);
    }

    pub fn reset_selection(&mut self) {
        self.app_selected = false;
        self.file = SelectedFile::None;
        self.read_complete = false;
    }

    pub fn is_app_selected(&self) -> bool {
        self.app_selected
    }

    pub fn has_completed_read(&self) -> bool {
        self.read_complete
    }

    pub fn exchange(&mut self, cmd: &[u8]) -> Vec<u8> {
        self.commands = self.commands.saturating_add(1);
        if cmd.len() < 4 {
            return SW_WRONG_LENGTH.to_vec();
        }
        if cmd[0] != 0x00 {
            return SW_CLA_NOT_SUPPORTED.to_vec();
        }
        let ins = cmd[1];
        let p1 = cmd[2];
        let p2 = cmd[3];

        // SELECT by DF name (AID)
        if ins == 0xA4 && p1 == 0x04 {
            self.reset_selection();
            let valid = (p2 == 0x00 || p2 == 0x0C)
                && (cmd.len() == 12 || cmd.len() == 13)
                && cmd[4] == 7
                && cmd[5..12] == NDEF_AID;
            self.app_selected = valid;
            return if valid {
                SW_OK.to_vec()
            } else {
                SW_FILE_NOT_FOUND.to_vec()
            };
        }

        if !self.app_selected {
            return SW_CONDITIONS_NOT_SATISFIED.to_vec();
        }

        // SELECT by File ID (E103 / E104)
        if ins == 0xA4 {
            self.file = SelectedFile::None;
            if p1 != 0x00
                || (p2 != 0x0C && p2 != 0x00)
                || cmd.len() < 7
                || cmd[4] != 2
                || cmd[5] != 0xE1
            {
                return SW_FILE_NOT_FOUND.to_vec();
            }
            self.file = match cmd[6] {
                0x03 => SelectedFile::Cc,
                0x04 => SelectedFile::Ndef,
                _ => SelectedFile::None,
            };
            return if self.file == SelectedFile::None {
                SW_FILE_NOT_FOUND.to_vec()
            } else {
                SW_OK.to_vec()
            };
        }

        // UPDATE BINARY denied (read-only NDEF tag)
        if ins == 0xD6 {
            return SW_COMMAND_NOT_ALLOWED.to_vec();
        }

        // Only READ BINARY supported beyond SELECT
        if ins != 0xB0 {
            return SW_INS_NOT_SUPPORTED.to_vec();
        }

        let active_slice: &[u8] = match self.file {
            SelectedFile::None => return SW_COMMAND_NOT_ALLOWED.to_vec(),
            SelectedFile::Cc => &CC_FILE,
            SelectedFile::Ndef => &self.payload,
        };

        if cmd.len() != 5 {
            return SW_WRONG_LENGTH.to_vec();
        }

        let start = ((p1 as usize) << 8) | (p2 as usize);
        if start >= active_slice.len() {
            return SW_WRONG_PARAMS.to_vec();
        }
        let max_len = if cmd[4] == 0 { 256 } else { cmd[4] as usize };
        let end = active_slice.len().min(start.saturating_add(max_len));

        let mut resp = Vec::with_capacity((end - start) + 2);
        resp.extend_from_slice(&active_slice[start..end]);
        resp.extend_from_slice(&SW_OK);

        if self.file == SelectedFile::Ndef && end == active_slice.len() && !self.read_complete {
            self.read_complete = true;
            self.reads = self.reads.saturating_add(1);
        }
        resp
    }
}

/// Encodes a short-record UTF-8 NFC Forum Text record inside an NLEN-prefixed Type 4 NDEF file.
pub fn encode_ndef_text_file(lang: &str, text: &str) -> Vec<u8> {
    let lang_bytes = lang.as_bytes();
    let lang_len = lang_bytes.len().min(63);
    let mut text_bytes = text.as_bytes();
    if text_bytes.len() > 220 {
        // Truncate safely on UTF-8 char boundary
        let mut end = 220;
        while end > 0 && !text.is_char_boundary(end) {
            end -= 1;
        }
        text_bytes = &text_bytes[..end];
    }
    let payload_len = 1 + lang_len + text_bytes.len();
    let record_len = 4 + payload_len; // header + type_len + payload_len + 'T'
    let mut out = Vec::with_capacity(2 + record_len);
    out.push(((record_len >> 8) & 0xFF) as u8);
    out.push((record_len & 0xFF) as u8);
    out.push(0xD1); // MB=1, ME=1, CF=0, SR=1, IL=0, TNF=0x01 (Well-known)
    out.push(0x01); // TYPE LENGTH = 1
    out.push(payload_len as u8);
    out.push(b'T'); // RTD_TEXT
    out.push(lang_len as u8); // UTF-8 flag (bit 7 = 0) | lang length
    out.extend_from_slice(&lang_bytes[..lang_len]);
    out.extend_from_slice(text_bytes);
    out
}

/// Decodes a UTF-8 or UTF-16 NDEF RTD_TEXT payload (raw NDEF message bytes, without 2-byte NLEN).
pub fn decode_ndef_text(raw_payload: &[u8]) -> Option<String> {
    if raw_payload.len() < 2 {
        return None;
    }
    let status = raw_payload[0];
    let is_utf16 = (status & 0x80) != 0;
    let lang_len = (status & 0x3F) as usize;
    let start = 1 + lang_len;
    if start >= raw_payload.len() {
        return None;
    }
    let body = &raw_payload[start..];
    let s = if !is_utf16 {
        String::from_utf8(body.to_vec()).ok()?
    } else {
        if body.len() % 2 != 0 {
            return None;
        }
        let u16s: Vec<u16> = body
            .chunks_exact(2)
            .map(|c| u16::from_be_bytes([c[0], c[1]]))
            .collect();
        String::from_utf16(&u16s).ok()?
    };
    if s.len() <= 220 {
        Some(s)
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::identity::hex_parse;

    #[test]
    fn test_type4_full_sequence() {
        let mut t = Type4Engine::new();
        let cases = [
            ("00B0000002", "6985"),
            ("00A4040007D276000085010100", "9000"),
            ("00A4000C02E103", "9000"),
            ("00B000000F", "000F2000FF00FF0406E104010000FF9000"),
            ("00A4000C02E104", "9000"),
            ("00B0000002", "00139000"),
            ("00B0000213", "D1010F5402656E4C756D696E546170204B37309000"),
            ("00D600000100", "6986"),
            ("00B0FFFF02", "6B00"),
        ];
        for (cmd, expected) in cases {
            assert_eq!(
                t.exchange(&hex_parse(cmd).unwrap()),
                hex_parse(expected).unwrap(),
                "cmd={cmd}"
            );
        }
        assert_eq!(t.reads, 1);
        assert!(t.has_completed_read());
        t.reset_selection();
        assert!(!t.is_app_selected());
    }

    #[test]
    fn test_encode_custom_ndef_text() {
        let file = encode_ndef_text_file("en", "LuminTap K70");
        assert_eq!(file, DEFAULT_NDEF_TEXT_FILE);
        assert_eq!(decode_ndef_text(&file[6..]).as_deref(), Some("LuminTap K70"));
    }

    #[test]
    fn test_encode_utf8_cjk_truncation() {
        let file = encode_ndef_text_file("zh", "门禁测试");
        assert_eq!(decode_ndef_text(&file[6..]).as_deref(), Some("门禁测试"));
    }
}
