//! Passive RF field wake policy state machine.
//!
//! Rising-edge detector with cooldown debounce so `FieldMonitorSvc` triggers
//! auto-emulation cleanly without hammering the NFC controller.

pub const DEFAULT_COOLDOWN_MS: i64 = 3_500;
pub const DEFAULT_REVERT_MS: i64 = 15_000;

#[derive(Debug, Clone, Default)]
pub struct FieldDetector {
    last_field_active: bool,
    last_trigger_ms: i64,
    pub cooldown_ms: i64,
}

impl FieldDetector {
    pub fn new(cooldown_ms: i64) -> Self {
        Self {
            last_field_active: false,
            last_trigger_ms: 0,
            cooldown_ms: cooldown_ms.max(500),
        }
    }

    /// Returns `true` when emulation should be triggered on a debounced rising edge.
    pub fn on_field(&mut self, active: bool, now_ms: i64) -> bool {
        let rising = active && !self.last_field_active;
        self.last_field_active = active;
        if !rising {
            return false;
        }
        if self.last_trigger_ms != 0 && now_ms.saturating_sub(self.last_trigger_ms) < self.cooldown_ms {
            return false;
        }
        self.last_trigger_ms = now_ms;
        true
    }
}

/// Clamps user-selected auto-revert timeout into safe supported presets (seconds).
pub fn normalize_revert_seconds(sec: i32) -> i32 {
    match sec {
        ..=10 => 10,
        11..=15 => 15,
        16..=30 => 30,
        _ => 60,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_rising_edge_and_cooldown() {
        let mut d = FieldDetector::new(3500);
        assert!(!d.on_field(false, 1000));
        assert!(d.on_field(true, 2000));
        assert!(!d.on_field(true, 2100)); // still high
        assert!(!d.on_field(false, 2200));
        assert!(!d.on_field(true, 4000)); // inside cooldown
        assert!(!d.on_field(false, 5000));
        assert!(d.on_field(true, 6000)); // cooldown elapsed
    }
}
