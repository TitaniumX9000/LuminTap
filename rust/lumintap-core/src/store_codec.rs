//! Version-tolerant TSV + JSON backup codec for LuminTap card storage.
//!
//! Seamlessly parses LuminTap 0.7's 7-column TSV (`id\tname\tuid\tatqa\tsak\tnote\tcreated_at`)
//! and LuminTap 1.0's extended 9-column TSV (adding `style_id\ticon_id`), plus
//! zero-dependency JSON export/import for user backups.

use crate::identity::{hex_parse, AccessIdentity};

const SEP: char = '\t';

pub fn serialize_tsv(cards: &[AccessIdentity]) -> String {
    let mut out = String::new();
    for c in cards {
        if !out.is_empty() {
            out.push('\n');
        }
        out.push_str(&escape_tsv(&c.id));
        out.push(SEP);
        out.push_str(&escape_tsv(&c.name));
        out.push(SEP);
        out.push_str(&c.uid_hex());
        out.push(SEP);
        out.push_str(&c.atqa_hex());
        out.push(SEP);
        out.push_str(&c.sak.to_string());
        out.push(SEP);
        out.push_str(&escape_tsv(&c.note));
        out.push(SEP);
        out.push_str(&c.created_at.to_string());
        out.push(SEP);
        out.push_str(&c.style_id.to_string());
        out.push(SEP);
        out.push_str(&c.icon_id.to_string());
        out.push(SEP);
        out.push_str(&c.pattern_id.to_string());
    }
    out
}

pub fn deserialize_tsv(raw: &str) -> Vec<AccessIdentity> {
    let mut out = Vec::new();
    for line in raw.split('\n') {
        if line.is_empty() {
            continue;
        }
        let cols: Vec<&str> = line.split(SEP).collect();
        if cols.len() < 7 {
            continue;
        }
        let Ok(uid) = hex_parse(cols[2]) else { continue };
        let Ok(atqa_vec) = hex_parse(cols[3]) else { continue };
        if atqa_vec.len() != 2 {
            continue;
        }
        let Ok(sak) = cols[4].parse::<i32>() else { continue };
        if !(0..=255).contains(&sak) {
            continue;
        }
        let created_at = cols[6].parse::<i64>().unwrap_or(0);
        let style_id = cols.get(7).and_then(|s| s.parse::<u8>().ok()).unwrap_or(0);
        let icon_id = cols.get(8).and_then(|s| s.parse::<u8>().ok()).unwrap_or(0);
        let pattern_id = cols.get(9).and_then(|s| s.parse::<u8>().ok()).unwrap_or(0);
        if let Ok(card) = AccessIdentity::new_with_pattern(
            unescape_tsv(cols[0]),
            unescape_tsv(cols[1]),
            uid,
            [atqa_vec[0], atqa_vec[1]],
            sak as u8,
            unescape_tsv(cols[5]),
            created_at,
            style_id,
            icon_id,
            pattern_id,
        ) {
            out.push(card);
        }
    }
    out
}

/// Zero-dependency JSON backup export (schema version 1).
pub fn export_json(cards: &[AccessIdentity], auto_card_id: &str) -> String {
    let mut out = String::from("{\"schema\":1,\"app\":\"LuminTap\",\"autoCardId\":\"");
    push_json_escaped(&mut out, auto_card_id);
    out.push_str("\",\"cards\":[");
    for (i, c) in cards.iter().enumerate() {
        if i > 0 {
            out.push(',');
        }
        out.push_str("{\"id\":\"");
        push_json_escaped(&mut out, &c.id);
        out.push_str("\",\"name\":\"");
        push_json_escaped(&mut out, &c.name);
        out.push_str("\",\"uid\":\"");
        out.push_str(&c.uid_hex());
        out.push_str("\",\"atqa\":\"");
        out.push_str(&c.atqa_hex());
        out.push_str("\",\"sak\":");
        out.push_str(&c.sak.to_string());
        out.push_str(",\"note\":\"");
        push_json_escaped(&mut out, &c.note);
        out.push_str("\",\"createdAt\":");
        out.push_str(&c.created_at.to_string());
        out.push_str(",\"styleId\":");
        out.push_str(&c.style_id.to_string());
        out.push_str(",\"iconId\":");
        out.push_str(&c.icon_id.to_string());
        out.push_str(",\"patternId\":");
        out.push_str(&c.pattern_id.to_string());
        out.push('}');
    }
    out.push_str("]}");
    out
}

/// Minimal safe JSON importer matching `export_json` output, returning `(cards, auto_card_id)`.
pub fn import_json(raw: &str) -> Result<(Vec<AccessIdentity>, String), &'static str> {
    let s = raw.trim();
    if !s.starts_with('{') || !s.ends_with('}') {
        return Err("Invalid JSON object");
    }
    let auto_id = find_json_string(s, "autoCardId").unwrap_or_default();
    let cards_start = s.find("\"cards\"").ok_or("Missing cards field")?;
    let arr_open = s[cards_start..].find('[').ok_or("Missing cards array")? + cards_start;
    let arr_close = s[arr_open..].rfind(']').ok_or("Unclosed cards array")? + arr_open;
    let body = &s[arr_open + 1..arr_close];

    let mut cards = Vec::new();
    let mut depth = 0i32;
    let mut obj_start = None;
    let mut in_str = false;
    let mut esc = false;

    for (idx, ch) in body.char_indices() {
        if in_str {
            if esc {
                esc = false;
            } else if ch == '\\' {
                esc = true;
            } else if ch == '"' {
                in_str = false;
            }
            continue;
        }
        match ch {
            '"' => in_str = true,
            '{' => {
                if depth == 0 {
                    obj_start = Some(idx);
                }
                depth += 1;
            }
            '}' => {
                depth -= 1;
                if depth == 0 {
                    if let Some(st) = obj_start.take() {
                        let obj = &body[st..=idx];
                        if let Some(card) = parse_card_object(obj) {
                            cards.push(card);
                        }
                    }
                }
            }
            _ => {}
        }
    }
    Ok((cards, auto_id))
}

fn parse_card_object(obj: &str) -> Option<AccessIdentity> {
    let id = find_json_string(obj, "id").unwrap_or_default();
    let name = find_json_string(obj, "name").unwrap_or_default();
    let uid_hex = find_json_string(obj, "uid")?;
    let atqa_hex = find_json_string(obj, "atqa")?;
    let sak = find_json_i64(obj, "sak")? as i32;
    if !(0..=255).contains(&sak) {
        return None;
    }
    let note = find_json_string(obj, "note").unwrap_or_default();
    let created_at = find_json_i64(obj, "createdAt").unwrap_or(0);
    let style_id = find_json_i64(obj, "styleId").unwrap_or(0).clamp(0, 7) as u8;
    let icon_id = find_json_i64(obj, "iconId").unwrap_or(0).clamp(0, 7) as u8;
    let pattern_id = find_json_i64(obj, "patternId").unwrap_or(0).clamp(0, 3) as u8;

    let uid = hex_parse(&uid_hex).ok()?;
    let atqa_v = hex_parse(&atqa_hex).ok()?;
    if atqa_v.len() != 2 {
        return None;
    }
    AccessIdentity::new_with_pattern(id, name, uid, [atqa_v[0], atqa_v[1]], sak as u8, note, created_at, style_id, icon_id, pattern_id).ok()
}

fn find_json_key<'a>(src: &'a str, key: &str) -> Option<&'a str> {
    let needle = format!("\"{}\"", key);
    let mut rest = src;
    while let Some(pos) = rest.find(&needle) {
        let after = rest[pos + needle.len()..].trim_start();
        if let Some(val) = after.strip_prefix(':') {
            return Some(val.trim_start());
        }
        rest = &rest[pos + needle.len()..];
    }
    None
}

fn find_json_string(src: &str, key: &str) -> Option<String> {
    let val = find_json_key(src, key)?;
    let mut chars = val.chars();
    if chars.next()? != '"' {
        return None;
    }
    let mut out = String::new();
    let mut esc = false;
    while let Some(ch) = chars.next() {
        if esc {
            match ch {
                '"' => out.push('"'),
                '\\' => out.push('\\'),
                'n' => out.push('\n'),
                'r' => out.push('\r'),
                't' => out.push('\t'),
                'u' => {
                    let hex: String = chars.by_ref().take(4).collect();
                    if let Ok(code) = u32::from_str_radix(&hex, 16) {
                        if let Some(c) = char::from_u32(code) {
                            out.push(c);
                        }
                    }
                }
                other => out.push(other),
            }
            esc = false;
        } else if ch == '\\' {
            esc = true;
        } else if ch == '"' {
            return Some(out);
        } else {
            out.push(ch);
        }
    }
    None
}

fn find_json_i64(src: &str, key: &str) -> Option<i64> {
    let val = find_json_key(src, key)?;
    let num: String = val
        .chars()
        .take_while(|c| c.is_ascii_digit() || *c == '-')
        .collect();
    num.parse::<i64>().ok()
}

fn escape_tsv(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '\t' => out.push_str("\\t"),
            '\n' => out.push_str("\\n"),
            _ => out.push(ch),
        }
    }
    out
}

fn unescape_tsv(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut chars = s.chars();
    while let Some(ch) = chars.next() {
        if ch == '\\' {
            if let Some(next) = chars.next() {
                match next {
                    't' => out.push('\t'),
                    'n' => out.push('\n'),
                    other => out.push(other),
                }
            }
        } else {
            out.push(ch);
        }
    }
    out
}

fn push_json_escaped(out: &mut String, s: &str) {
    for ch in s.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            other => out.push(other),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_tsv_migrates_v07_7_columns() {
        let v07 = "abcd1234\tDemo Card\t04112233\t0400\t40\tNfcA · MifareClassic\t1766210000000";
        let list = deserialize_tsv(v07);
        assert_eq!(list.len(), 1);
        assert_eq!(list[0].name, "Demo Card");
        assert_eq!(list[0].sak, 0x28);
        assert_eq!(list[0].style_id, 0);
    }

    #[test]
    fn test_tsv_and_json_roundtrip() {
        let card = AccessIdentity::new(
            "id01",
            "大门 \"A\"\t东",
            vec![0x04, 0xA1, 0xB2, 0xC3],
            [0x04, 0x00],
            0x08,
            "楼下\n门禁",
            12345,
            3,
            2,
        )
        .unwrap();
        let tsv = serialize_tsv(&[card.clone()]);
        assert_eq!(deserialize_tsv(&tsv), vec![card.clone()]);

        let json = export_json(&[card.clone()], "id01");
        let (parsed, auto) = import_json(&json).unwrap();
        assert_eq!(auto, "id01");
        assert_eq!(parsed, vec![card]);
    }
}
