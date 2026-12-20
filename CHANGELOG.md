# TapLab 更新日志

## 1.2.1 · 2026-12-20

Android `versionCode` 13，`versionName` `1.2.1`，Rust 核心 `1.2.0`。

- 保留首次授权弹窗和原有操作入口，按缺少的权限说明对应功能。
- 修正英文界面中的中文通知、快捷操作、输入校验及部分状态消息，保留用户填写的卡名和备注。
- 打开 NFC 设置时优先使用系统专页；若 ROM 未提供对应入口，依次尝试 NFC 面板、无线设置和系统设置。
- 首页初始化 HCE 服务失败时仍可打开应用；启动 Type 4 测试时若服务不可用，显示错误提示。
- `rust/taplab-core/src/nci_policy.rs` 重构为表驱动 `DEVICE_BASELINES`，便于跨机型 PR 扩展。
- `AccessBackend.java` 增加 `emulateNfcTechnologyATag` 多签名反射兼容（依次匹配 7 / 6 / 5 参数签名）。
- `build.ps1` / `build.sh` 改为自动读取 `AndroidManifest.xml` 版本号，并支持通过环境变量使用独立发布签名 keystore。
- 新增 `.github/workflows/build.yml` CI 构建与 Tag 自动发布工作流。

### 验证范围

- Rust 单元测试：`cargo test --lib`（18/18 通过）。
- 打包签名校验：v3 签名通过，16KB 页对齐（`libtaplab_core.so`）。
- 实机验证（Redmi K70 / `vermeer` / LineageOS 24.0 Android 17）：覆盖安装成功，`versionCode=13`，`versionName=1.2.1`，冷启动约 307 ms，`WRITE_SECURE_SETTINGS` 授权保留。
- 跨 ROM 仅核对公开接口与多签名反射逻辑，尚未在非 `vermeer` 机型上实测。

[1.2.0 及更早版本记录](README.md)
