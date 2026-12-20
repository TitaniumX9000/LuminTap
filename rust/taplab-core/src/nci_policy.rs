//! Cross-device NCI baseline restore policy for `NfcOemExtension.emulateNfcTechnologyATag`.
//!
//! Stock LineageOS 24.0's `emulateNfcTechnologyATag(false, ...)` only resets
//! `0x85=0x01`, `0x33=[]`, `0x58=[0]`, `0x59=[]` and does not restore
//! `0x30`/`0x31`/`0x32`. On `vermeer` (Redmi K70 / NXP SN100), we compensate
//! with `/odm/etc/libnfc-nxp.conf` defaults before issuing disable. On other
//! devices, or on DerpFest's transactional API, we never overwrite foreign
//! controller defaults.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RestorePlan {
    pub pre_apply_baseline: bool,
    pub sdd: u8,
    pub platform: u8,
    pub sel_info: u8,
    pub temp_uid: [u8; 4],
}

pub struct DeviceBaseline {
    pub device: &'static str,
    pub sdd: u8,
    pub platform: u8,
    pub sel_info: u8,
    pub temp_uid: [u8; 4],
}

/// Verified per-device `libnfc-nxp.conf` restore baselines for stock ROMs
/// that do not expose DerpFest's transactional `getNfcATagEmulationState()`.
/// Unknown devices intentionally skip pre-apply so foreign controller defaults
/// are never overwritten.
pub const DEVICE_BASELINES: &[DeviceBaseline] = &[
    DeviceBaseline {
        device: "vermeer", // Redmi K70 / NXP SN100 (/odm/etc/libnfc-nxp.conf)
        sdd: 0x04,
        platform: 0x00,
        sel_info: 0x60,
        temp_uid: [0x01, 0x02, 0x03, 0x04],
    },
];

pub fn restore_plan_for_device(device: &str, has_derpfest_state_api: bool) -> RestorePlan {
    if !has_derpfest_state_api {
        if let Some(entry) = DEVICE_BASELINES
            .iter()
            .find(|b| b.device.eq_ignore_ascii_case(device))
        {
            return RestorePlan {
                pre_apply_baseline: true,
                sdd: entry.sdd,
                platform: entry.platform,
                sel_info: entry.sel_info,
                temp_uid: entry.temp_uid,
            };
        }
    }
    RestorePlan {
        pre_apply_baseline: false,
        sdd: 0,
        platform: 0,
        sel_info: 0,
        temp_uid: [0; 4],
    }
}

/// Returns human-readable Chinese status message for backend error/status codes.
pub fn status_message(code: i32) -> &'static str {
    match code {
        0 => "操作成功",
        1 => "请先开启系统 NFC",
        2 => "NFC 控制器内部错误",
        -1 => "设备不支持 NFC",
        -2 => "缺少 WRITE_SECURE_SETTINGS 权限，请通过 ADB 授权",
        -3 => "当前系统未内置硬件模拟接口",
        -4 => "NFC 扩展服务不可用",
        -5 => "系统接口调用被拒绝",
        -6 => "系统接口调用异常",
        _ => "操作失败",
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_vermeer_stock_uses_baseline() {
        let p = restore_plan_for_device("vermeer", false);
        assert!(p.pre_apply_baseline);
        assert_eq!((p.sdd, p.platform, p.sel_info), (0x04, 0x00, 0x60));
    }

    #[test]
    fn test_derpfest_and_other_devices_skip_baseline() {
        assert!(!restore_plan_for_device("vermeer", true).pre_apply_baseline);
        assert!(!restore_plan_for_device("husky", false).pre_apply_baseline);
        assert!(!restore_plan_for_device("auraa1", false).pre_apply_baseline);
    }
}
