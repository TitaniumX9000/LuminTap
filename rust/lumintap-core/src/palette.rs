//! Curated MD3-harmonized virtual card visual presets.
//!
//! Each preset defines `(start_argb, end_argb, accent_argb, label)`.

pub struct CardTheme {
    pub start: u32,
    pub end: u32,
    pub accent: u32,
    pub label: &'static str,
}

pub const CARD_THEMES: [CardTheme; 8] = [
    CardTheme {
        start: 0xFF005A50,
        end: 0xFF0B2F2B,
        accent: 0xFF8EF5E4,
        label: "深海青",
    },
    CardTheme {
        start: 0xFF1F4E79,
        end: 0xFF0D253D,
        accent: 0xFF9FCAFF,
        label: "远山蓝",
    },
    CardTheme {
        start: 0xFF3E5A2C,
        end: 0xFF1B2B12,
        accent: 0xFFC5E8A2,
        label: "苔原绿",
    },
    CardTheme {
        start: 0xFF7D3B2B,
        end: 0xFF3C1B14,
        accent: 0xFFFFB5A0,
        label: "陶土红",
    },
    CardTheme {
        start: 0xFF6B4E16,
        end: 0xFF332308,
        accent: 0xFFFAD27C,
        label: "琥珀金",
    },
    CardTheme {
        start: 0xFF5A335C,
        end: 0xFF281529,
        accent: 0xFFEDB8F0,
        label: "暮山紫",
    },
    CardTheme {
        start: 0xFF34416E,
        end: 0xFF171E38,
        accent: 0xFFB8C6FF,
        label: "靛青雾",
    },
    CardTheme {
        start: 0xFF2F3837,
        end: 0xFF151919,
        accent: 0xFFB7CBC8,
        label: "石墨灰",
    },
];

pub fn get_theme(style_id: u8) -> &'static CardTheme {
    &CARD_THEMES[(style_id as usize) % CARD_THEMES.len()]
}
