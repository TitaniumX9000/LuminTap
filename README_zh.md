# TapLab（简体中文）

面向 **LineageOS 24.0 / AOSP Android 17 / DerpFest 17** 的免 Root NFC-A 门禁卡包与 UID 模拟器，由零依赖 **Rust 核心** 与 **Material Design 3** 驱动。

[English README](README.md) · [更新日志](CHANGELOG.md) · [下载最新版本](https://github.com/TitaniumX9000/TapLab/releases/latest)

---

## 安装与授权

1. 前往 **[Releases](https://github.com/TitaniumX9000/TapLab/releases/latest)** 下载并安装 `TapLab-*.apk`。
2. 通过 ADB 执行一次授权即可使用（**无需 Root、无需刷机**）：

```bash
adb shell pm grant net.stellafield.taplab android.permission.WRITE_SECURE_SETTINGS
```

3. *（可选）* 在应用内打开 **设置 → 通过 NFC 启动应用** 并允许，贴近实体卡时即可直接唤起 TapLab。

---

## 核心特性

- **硬件级 NFC-A 身份模拟**：调用 AOSP `NfcOemExtension.emulateNfcTechnologyATag` 模拟公开 `UID`（4/7/10 字节）、`ATQA`、`SAK`，内置 7/6/5 参数多签名反射兼容。
- **Rust 核心引擎（`libtaplab_core.so`，16KB 页对齐）**：零外部依赖，负责身份校验、芯片分类、只读 Type 4 NDEF APDU、跨机型基线表（`DEVICE_BASELINES`）、射频防抖、JSON 备份编解码、定时窗口计算与加密卡沙盒。
- **Material Design 3 卡包体验**：动态取色、完整深/浅色适配、8 套渐变配色、4 种卡面纹理（波纹/极简/网格/斜纹）、8 类分类图标、UID 隐私遮罩与中英双语自动跟随系统。
- **快捷设置磁贴一键启停**：模拟中点击立即停止并把 NFC 路由让位给 Google Wallet / 支付宝等移动支付；待机时点击一键激活默认卡片。
- **感应自动模拟与 NFC 定时开关**：支持被动监听射频场自动启用卡片，以及设定每日自动关闭/开启时间段（如夜间 `23:00 → 07:00`）。
- **加密卡玩具实验室**：基于纯 Rust `SHA-256 / HMAC-SHA256 / CTR` 的教学沙盒，支持应用内 Virtual Tap 报文模拟、私有 HCE AID（`F05441504C414254`）以及加入卡包。
- **隐私优先**：免 Root、无联网权限、无外部存储权限，仅支持纯本地 JSON 备份与恢复。

## 兼容性与限制

- **完整可用**：内置 `NfcOemExtension.emulateNfcTechnologyATag` 的 LineageOS 24.0 / AOSP Android 17 / DerpFest 17 等系统 + 支持 `CORE_SET_CONFIG` 写入 `LA_NFCID1` 的 NFC 芯片（如 NXP SN100/SN110/SN220）+ ADB 授予 `WRITE_SECURE_SETTINGS`。
- **仅读卡与卡包 UI**：未开放该接口的零售版 Android 12–16 系统。
- **MIFARE Classic 加密扇区**：TapLab 仅模拟公开的 NFC-A 身份参数，不会读取、破解或模拟 `Crypto-1` 加密扇区。仅核对卡号的门禁通常可刷开；校验扇区密文的门禁无法通过普通手机模拟。
- **`0x08` 开头的 4 字节卡号**：按 ISO/IEC 14443-3 与 NCI 2.0 规范，首字节 `08` 保留给动态随机 ID，大多数 NFC 控制器无法将其固定输出。
- **移动支付让位与息屏刷卡**：付款前点一下下拉快捷设置磁贴或主页「停止」即可交回支付路由。息屏刷卡依赖机型 `/vendor/etc/libnfc-*.conf` 中开启 `CE_ON_SCREEN_OFF_STATE=1` 且 `SCREEN_OFF_POWER_STATE` 不为 `0`。
- **单回调独占**：AOSP `NfcService` 全局只允许一个特权 `NfcOemExtension` 回调，若 ROM 预装了常驻独占该接口的厂商钱包，可能出现冲突。

## 构建与测试

```bash
# Rust 单元测试
cargo test --lib --manifest-path rust/taplab-core/Cargo.toml

# Windows 构建
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1

# Linux / macOS 构建
ANDROID_HOME=/path/to/sdk ANDROID_NDK_HOME=/path/to/ndk ./build.sh
```

## 开源许可

[Apache License 2.0](LICENSE) · 参考项目 [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard)（Apache-2.0）。
