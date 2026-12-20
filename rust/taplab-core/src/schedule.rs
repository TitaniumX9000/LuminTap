//! NFC auto on/off schedule math (handles overnight quiet windows cleanly).

/// Returns `true` if `now_min` (0..1439) falls inside the scheduled OFF window `[off_min, on_min)`.
///
/// Supports both overnight windows (e.g. `23:00` -> `07:00`) and daytime windows
/// (e.g. `09:00` -> `17:00`). When `off_min == on_min`, returns `false` (no window).
pub fn is_in_off_window(now_min: i32, off_min: i32, on_min: i32) -> bool {
    let now = now_min.rem_euclid(1440);
    let off = off_min.rem_euclid(1440);
    let on = on_min.rem_euclid(1440);
    if off == on {
        return false;
    }
    if off < on {
        // Same-day window: off <= now < on
        now >= off && now < on
    } else {
        // Overnight window: now >= off OR now < on
        now >= off || now < on
    }
}

/// Computes the next schedule transition from `now_min`.
///
/// Returns `(target_nfc_on, delta_minutes)` where `delta_minutes >= 1` (up to 1440).
/// If `off_min == on_min`, returns `(true, 0)` indicating no scheduled transition.
pub fn next_transition(now_min: i32, off_min: i32, on_min: i32) -> (bool, i32) {
    let now = now_min.rem_euclid(1440);
    let off = off_min.rem_euclid(1440);
    let on = on_min.rem_euclid(1440);
    if off == on {
        return (true, 0);
    }

    let d_off = forward_delta(now, off);
    let d_on = forward_delta(now, on);

    if d_off < d_on {
        (false, d_off)
    } else {
        (true, d_on)
    }
}

#[inline]
fn forward_delta(from_min: i32, to_min: i32) -> i32 {
    let d = (to_min - from_min).rem_euclid(1440);
    if d == 0 { 1440 } else { d }
}

pub fn clamp_minute(min: i32) -> i32 {
    min.rem_euclid(1440)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_overnight_window_23_to_07() {
        let off = 23 * 60;
        let on = 7 * 60;
        assert!(!is_in_off_window(22 * 60 + 59, off, on));
        assert!(is_in_off_window(23 * 60, off, on));
        assert!(is_in_off_window(2 * 60 + 30, off, on));
        assert!(is_in_off_window(6 * 60 + 59, off, on));
        assert!(!is_in_off_window(7 * 60, off, on));
        assert!(!is_in_off_window(12 * 60, off, on));

        assert_eq!(next_transition(22 * 60, off, on), (false, 60));
        assert_eq!(next_transition(23 * 60, off, on), (true, 8 * 60));
        assert_eq!(next_transition(6 * 60 + 30, off, on), (true, 30));
    }

    #[test]
    fn test_same_day_window_09_to_17() {
        let off = 9 * 60;
        let on = 17 * 60;
        assert!(!is_in_off_window(8 * 60 + 59, off, on));
        assert!(is_in_off_window(9 * 60, off, on));
        assert!(is_in_off_window(16 * 60 + 59, off, on));
        assert!(!is_in_off_window(17 * 60, off, on));
        assert_eq!(next_transition(8 * 60, off, on), (false, 60));
        assert_eq!(next_transition(10 * 60, off, on), (true, 7 * 60));
    }

    #[test]
    fn test_equal_times_disabled() {
        assert!(!is_in_off_window(100, 500, 500));
        assert_eq!(next_transition(100, 500, 500), (true, 0));
    }
}
