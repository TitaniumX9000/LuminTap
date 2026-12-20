//! Virtual Encrypted Smartcard Toy Engine (pure safe Rust, zero dependencies).
//!
//! Educational sandbox simulating a challenge-response encrypted smartcard
//! using real SHA-256, HMAC-SHA256, and SHA-256-CTR stream encryption.
//!
//! Private non-conflicting HCE AID: `F0 54 41 50 4C 41 42 54` ("TAPLABT").
//!
//! APDU Protocol (CLA = 0x00):
//! - `00 A4 04 00 08 F05441504C414254` : SELECT Toy Card AID -> `9000`
//! - `00 84 00 00 08`                  : GET CHALLENGE -> `<8B nonce> 9000`
//! - `00 20 00 <sec> 08 <8B tag>`      : VERIFY AUTH `HMAC(key, nonce || sec)[0..8]` -> `9000` / `6300`
//! - `00 B0 <sec> 00 00`               : READ encrypted payload (requires auth) -> `<ciphertext> 9000` / `6982`
//! - `00 CA 00 00 00`                  : GET INFO (UID len, auth flag, cipher id) -> `9000`
//!
//! Note: Never cracks, reads, or emulates proprietary real-world MIFARE Classic Crypto1 sectors.

pub const TOY_AID: [u8; 8] = [0xF0, 0x54, 0x41, 0x50, 0x4C, 0x41, 0x42, 0x54];
pub const TOY_AID_HEX: &str = "F05441504C414254";

const SW_OK: [u8; 2] = [0x90, 0x00];
const SW_WRONG_LENGTH: [u8; 2] = [0x67, 0x00];
const SW_AUTH_FAILED: [u8; 2] = [0x63, 0x00];
const SW_SECURITY_NOT_SATISFIED: [u8; 2] = [0x69, 0x82];
const SW_CONDITIONS_NOT_SATISFIED: [u8; 2] = [0x69, 0x85];
const SW_FILE_NOT_FOUND: [u8; 2] = [0x6A, 0x82];
const SW_INS_NOT_SUPPORTED: [u8; 2] = [0x6D, 0x00];
const SW_CLA_NOT_SUPPORTED: [u8; 2] = [0x6E, 0x00];

/// Compact FIPS 180-4 SHA-256 implementation (zero external crates).
pub fn sha256(data: &[u8]) -> [u8; 32] {
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ];

    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];

    let bit_len = (data.len() as u64) * 8;
    let mut msg = data.to_vec();
    msg.push(0x80);
    while (msg.len() % 64) != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());

    for chunk in msg.chunks_exact(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }

        let (mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh) =
            (h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7]);

        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = hh.wrapping_add(s1).wrapping_add(ch).wrapping_add(K[i]).wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);

            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }

        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
        h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g);
        h[7] = h[7].wrapping_add(hh);
    }

    let mut out = [0u8; 32];
    for (i, word) in h.iter().enumerate() {
        out[i * 4..i * 4 + 4].copy_from_slice(&word.to_be_bytes());
    }
    out
}

pub fn hmac_sha256(key: &[u8], msg: &[u8]) -> [u8; 32] {
    let mut k_pad = [0u8; 64];
    if key.len() > 64 {
        let hashed = sha256(key);
        k_pad[..32].copy_from_slice(&hashed);
    } else {
        k_pad[..key.len()].copy_from_slice(key);
    }
    let mut ipad = Vec::with_capacity(64 + msg.len());
    for b in k_pad {
        ipad.push(b ^ 0x36);
    }
    ipad.extend_from_slice(msg);
    let inner = sha256(&ipad);

    let mut opad = [0u8; 96];
    for i in 0..64 {
        opad[i] = k_pad[i] ^ 0x5C;
    }
    opad[64..96].copy_from_slice(&inner);
    sha256(&opad)
}

/// Derives a 32-byte key from a user passphrase (or hex key string).
pub fn derive_key(passphrase: &str) -> [u8; 32] {
    let mut buf = Vec::with_capacity(16 + passphrase.len());
    buf.extend_from_slice(b"LuminTapToyKey-v1:");
    buf.extend_from_slice(passphrase.as_bytes());
    sha256(&buf)
}

/// SHA-256-CTR symmetric encryption/decryption (self-inverse).
pub fn ctr_crypt(key: &[u8; 32], sector: u8, input: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(input.len());
    let mut counter: u32 = 0;
    let mut offset = 0usize;
    while offset < input.len() {
        let mut seed = Vec::with_capacity(37);
        seed.extend_from_slice(key);
        seed.push(sector);
        seed.extend_from_slice(&counter.to_be_bytes());
        let stream = sha256(&seed);
        let take = (input.len() - offset).min(32);
        for i in 0..take {
            out.push(input[offset + i] ^ stream[i]);
        }
        offset += take;
        counter = counter.wrapping_add(1);
    }
    out
}

pub fn compute_auth_tag(key: &[u8; 32], nonce: &[u8; 8], sector: u8) -> [u8; 8] {
    let mut msg = [0u8; 9];
    msg[..8].copy_from_slice(nonce);
    msg[8] = sector;
    let mac = hmac_sha256(key, &msg);
    let mut tag = [0u8; 8];
    tag.copy_from_slice(&mac[..8]);
    tag
}

/// Constant-time 8-byte comparison.
fn ct_eq_8(a: &[u8], b: &[u8; 8]) -> bool {
    if a.len() != 8 {
        return false;
    }
    let mut diff = 0u8;
    for i in 0..8 {
        diff |= a[i] ^ b[i];
    }
    diff == 0
}

#[derive(Debug, Clone)]
pub struct ToyCardEngine {
    selected: bool,
    authenticated_sector: Option<u8>,
    nonce: [u8; 8],
    nonce_counter: u64,
    key: [u8; 32],
    sector: u8,
    encrypted_payload: Vec<u8>,
    pub commands: u64,
    pub auth_ok_count: u64,
    pub auth_fail_count: u64,
}

impl Default for ToyCardEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl ToyCardEngine {
    pub fn new() -> Self {
        let mut s = Self {
            selected: false,
            authenticated_sector: None,
            nonce: [0x54, 0x41, 0x50, 0x4C, 0x41, 0x42, 0x01, 0x00],
            nonce_counter: 1,
            key: derive_key("lumintap-demo-key"),
            sector: 1,
            encrypted_payload: Vec::new(),
            commands: 0,
            auth_ok_count: 0,
            auth_fail_count: 0,
        };
        s.configure("lumintap-demo-key", 1, "Hello Encrypted Card!");
        s
    }

    pub fn configure(&mut self, passphrase: &str, sector: u8, plaintext: &str) {
        self.key = derive_key(passphrase);
        self.sector = sector & 0x0F;
        let bytes = plaintext.as_bytes();
        let trimmed = if bytes.len() > 160 { &bytes[..160] } else { bytes };
        self.encrypted_payload = ctr_crypt(&self.key, self.sector, trimmed);
        self.authenticated_sector = None;
    }

    pub fn set_nonce_seed(&mut self, seed: u64) {
        self.nonce_counter = self.nonce_counter.wrapping_add(1);
        let mut buf = [0u8; 16];
        buf[..8].copy_from_slice(&seed.to_be_bytes());
        buf[8..16].copy_from_slice(&self.nonce_counter.to_be_bytes());
        let h = sha256(&buf);
        self.nonce.copy_from_slice(&h[..8]);
    }

    pub fn ciphertext(&self) -> &[u8] {
        &self.encrypted_payload
    }

    pub fn reset(&mut self) {
        self.selected = false;
        self.authenticated_sector = None;
    }

    pub fn exchange(&mut self, cmd: &[u8], seed_ms: u64) -> Vec<u8> {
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

        // SELECT AID (F05441504C414254)
        if ins == 0xA4 && p1 == 0x04 {
            self.reset();
            let valid = (cmd.len() == 13 || cmd.len() == 14)
                && cmd[4] == 8
                && cmd[5..13] == TOY_AID;
            self.selected = valid;
            return if valid { SW_OK.to_vec() } else { SW_FILE_NOT_FOUND.to_vec() };
        }

        if !self.selected {
            return SW_CONDITIONS_NOT_SATISFIED.to_vec();
        }

        match ins {
            // GET CHALLENGE
            0x84 => {
                self.set_nonce_seed(seed_ms);
                self.authenticated_sector = None;
                let mut resp = Vec::with_capacity(10);
                resp.extend_from_slice(&self.nonce);
                resp.extend_from_slice(&SW_OK);
                resp
            }
            // VERIFY AUTH (00 20 00 <sector> 08 <8B hmac>)
            0x20 => {
                if cmd.len() != 13 || cmd[4] != 8 {
                    return SW_WRONG_LENGTH.to_vec();
                }
                let expected = compute_auth_tag(&self.key, &self.nonce, p2);
                if p2 == self.sector && ct_eq_8(&cmd[5..13], &expected) {
                    self.authenticated_sector = Some(p2);
                    self.auth_ok_count = self.auth_ok_count.saturating_add(1);
                    SW_OK.to_vec()
                } else {
                    self.authenticated_sector = None;
                    self.auth_fail_count = self.auth_fail_count.saturating_add(1);
                    SW_AUTH_FAILED.to_vec()
                }
            }
            // READ ENCRYPTED PAYLOAD (requires successful AUTH)
            0xB0 => {
                if self.authenticated_sector != Some(p1) {
                    return SW_SECURITY_NOT_SATISFIED.to_vec();
                }
                let mut resp = Vec::with_capacity(self.encrypted_payload.len() + 2);
                resp.extend_from_slice(&self.encrypted_payload);
                resp.extend_from_slice(&SW_OK);
                resp
            }
            // GET PUBLIC CARD INFO
            0xCA => {
                let auth_byte = if self.authenticated_sector.is_some() { 1u8 } else { 0u8 };
                vec![0x01, self.sector, auth_byte, self.encrypted_payload.len() as u8, 0x90, 0x00]
            }
            _ => SW_INS_NOT_SUPPORTED.to_vec(),
        }
    }
}

/// Runs a complete interactive APDU simulation trace between a virtual reader and
/// the configured toy card using `reader_key`. Returns newline-separated log lines.
pub fn run_virtual_tap_trace(
    card_key: &str,
    reader_key: &str,
    sector: u8,
    plaintext: &str,
    seed_ms: u64,
) -> String {
    use crate::identity::hex_encode;
    let sec = sector & 0x0F;
    let mut card = ToyCardEngine::new();
    card.configure(card_key, sec, plaintext);

    let mut log = Vec::new();
    // 1. SELECT AID
    let mut sel = vec![0x00, 0xA4, 0x04, 0x00, 0x08];
    sel.extend_from_slice(&TOY_AID);
    let r1 = card.exchange(&sel, seed_ms);
    log.push(format!("R → SELECT AID {}", hex_encode(&TOY_AID)));
    log.push(format!("C ← {}", hex_encode(&r1)));

    // 2. GET CHALLENGE
    let r2 = card.exchange(&[0x00, 0x84, 0x00, 0x00, 0x08], seed_ms);
    let mut nonce = [0u8; 8];
    if r2.len() >= 10 {
        nonce.copy_from_slice(&r2[..8]);
    }
    log.push("R → GET CHALLENGE".to_string());
    log.push(format!("C ← {} 9000", hex_encode(&nonce)));

    // 3. VERIFY HMAC AUTH
    let rkey = derive_key(reader_key);
    let tag = compute_auth_tag(&rkey, &nonce, sec);
    let mut auth = vec![0x00, 0x20, 0x00, sec, 0x08];
    auth.extend_from_slice(&tag);
    let r3 = card.exchange(&auth, seed_ms);
    log.push(format!("R → AUTH S{:02} {}", sec, hex_encode(&tag)));
    let auth_ok = r3 == SW_OK;
    log.push(format!(
        "C ← {} ({})",
        hex_encode(&r3),
        if auth_ok { "OK" } else { "AUTH FAIL" }
    ));

    // 4. READ ENCRYPTED SECTOR
    let r4 = card.exchange(&[0x00, 0xB0, sec, 0x00, 0x00], seed_ms);
    log.push(format!("R → READ S{:02}", sec));
    if auth_ok && r4.len() >= 2 && r4[r4.len() - 2..] == SW_OK {
        let ct = &r4[..r4.len() - 2];
        let dec = ctr_crypt(&rkey, sec, ct);
        let dec_str = String::from_utf8_lossy(&dec);
        log.push(format!("C ← {} 9000", hex_encode(ct)));
        log.push(format!("✓ DECRYPTED: {}", dec_str));
    } else {
        log.push(format!("C ← {} (DENIED)", hex_encode(&r4)));
    }
    log.join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::identity::hex_encode;

    #[test]
    fn test_sha256_nist_vector() {
        let h = sha256(b"abc");
        assert_eq!(
            hex_encode(&h),
            "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"
        );
    }

    #[test]
    fn test_ctr_roundtrip() {
        let k = derive_key("secret-pass");
        let ct = ctr_crypt(&k, 3, "门禁秘密payload".as_bytes());
        assert_ne!(ct, "门禁秘密payload".as_bytes());
        let pt = ctr_crypt(&k, 3, &ct);
        assert_eq!(String::from_utf8(pt).unwrap(), "门禁秘密payload");
    }

    #[test]
    fn test_virtual_tap_ok_and_fail() {
        let ok = run_virtual_tap_trace("my-key", "my-key", 2, "LuminTap Secret", 123456);
        assert!(ok.contains("AUTH FAIL") == false);
        assert!(ok.contains("DECRYPTED: LuminTap Secret"));

        let fail = run_virtual_tap_trace("my-key", "wrong-key", 2, "LuminTap Secret", 123456);
        assert!(fail.contains("6300 (AUTH FAIL)"));
        assert!(fail.contains("6982 (DENIED)"));
    }
}
