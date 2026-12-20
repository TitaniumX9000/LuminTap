# TapLab 1.2.1 — Rust 核心驱动的 MD3 NFC-A 门禁卡包

面向 **LineageOS 24.0 / AOSP Android 17 / DerpFest 17** 等内置 `NfcOemExtension.emulateNfcTechnologyATag` 的开源 NFC-A 智能卡模拟器。**免 Root、免刷机、免重编 ROM、无联网权限、无外部存储权限**。

---

[1.2.1 更新日志](CHANGELOG.md)

## 1.2.0 新增：NFC 定时自动开关与首次许可引导
- **Rust 定时窗口引擎 (`rust/taplab-core/src/schedule.rs`)**：正确处理跨午夜静默时段（如 `23:00 → 07:00`）与日间时段，自动计算下一次状态切换点（`cargo test --lib`：**18/18 通过**）。
- **系统级 NFC 定时开关 (`NfcScheduler.java` + `NfcScheduleReceiver.java`)**：
  - 支持在「设置 → NFC 定时开关」中自定义每日**自动关闭时间**与**自动开启时间**（默认 `23:00` 关闭 / `07:00` 开启），实时预览下一次执行动作。
  - 声明 `SCHEDULE_EXACT_ALARM` 与 `RECEIVE_BOOT_COMPLETED`，重启设备、修改时间或切换时区后自动重新排程；关闭 NFC 前自动安全清除当前模拟卡状态。
  - **首次安装权限引导**：首次启动时如尚未授予精确定时或 `WRITE_SECURE_SETTINGS` 权限，会弹窗引导用户一键跳转授权（不与 `Launch via NFC` 弹窗重叠）。

---

## 1.1.0 新增功能与修复
- **自定义加密卡玩具实验室 (`ToyLabActivity` + Rust `cipher_toy.rs`)**：
  - 纯安全零依赖 Rust 实现 **SHA-256**（通过 NIST `"abc"` 向量校验）、**HMAC-SHA256 挑战-应答鉴权**与 **SHA-256-CTR 流加密**。
  - 支持应用内 **Virtual Tap** 实时 APDU 报文回放（支持故意输错密钥验证 `6300 AUTH FAIL` / `6982 DENIED`）。
  - 支持私有非冲突 HCE AID（`F05441504C414254`）与另一台 NFC 手机/读卡器真实交互。
  - **支持一键「加入卡包」**：自定义卡片名称、UID、多协议预设（`Classic 1K + ISO-DEP` / `DESFire` / `CPU Dual` / `Legacy NFC-A`），在卡包显示 `Cipher / 加密` 徽章；激活模拟时自动联动开启 NFC-A 身份模拟与加密卡 HCE 协议，并可随时从卡片详情跳转回实验室编辑。
- **卡片详情与卡面自定义页 (`CardDetailActivity`)**：
  - 点按卡包内任意卡片进入详情页，实时预览并自定义 **8 套 MD3 渐变配色**、**4 种卡面纹理**（`Waves` / `Minimal` / `Grid` / `Lines`，同步渲染至系统快捷钱包 `WalletSvc`）、**8 类场景图标**、名称、备注、十六进制参数与感应自动卡开关。
  - 卡片右侧新增迷你 `Emulate / Stop` 胶囊按钮，兼顾一键启停与点卡定制。
- **跟随系统的英文 / 简体中文双语支持**：默认英文（`res/values/strings.xml`），简体中文（`res/values-zh/strings.xml`），全界面、通知、磁贴、快捷钱包同步切换。
- **修复深色模式主页面不跟随变化**：移除 `AndroidManifest.xml` 中 `android:configChanges` 的 `uiMode`，系统切换深/浅色主题或语言时所有页面均即时正确重建。
- **修复设置页「感应自动模拟」开关需点两次才开启**：改用持久化期望状态驱动 Switch 并在 `FieldMonitorSvc` 启动完成/失败时广播刷新，单次点击即刻生效且不再回弹。
- Rust 单元测试：`cargo test --lib`（**15/15 通过**）。

---

## 1.0.0 重大重构与新特性

- **Rust 核心引擎（`rust/taplab-core` → `libtaplab_core.so`）**：
  - 零外部依赖、纯安全 Rust、`panic = "abort"`、`LTO` + `strip`，16KB 页对齐（Android 15/16/17 原生兼容）。
  - 自研 UTF-16 安全 JNI 桥接（`jni_min.rs`，中文与 emoji 零失真）。
  - 负责：
    - `identity.rs`：ISO/IEC 14443-3A 公开身份校验（UID 4/7/10 字节、ATQA 2 字节不反转、SAK 0..255）、芯片识别（Classic 1K/4K、ISO-DEP、DESFire、NTAG/UL 等）、隐私遮罩格式化。
    - `type4.rs`：只读 ISO 7816-4 / NFC Forum Type 4 Tag (NDEF) APDU 状态机与 UTF-8 NDEF 文本编解码（修复了 NLEN 长度计算）。
    - `store_codec.rs`：向下兼容 0.7 7 列 TSV 的卡片编解码与零依赖 **JSON 备份导出 / 导入**。
    - `nci_policy.rs`：跨设备安全的 NCI 默认基线恢复策略（仅在原生 LineageOS `vermeer` 下预写 `0x04/0x00/0x60`）。
    - `field_policy.rs`：射频感应上升沿检测与冷却防抖状态机、自动恢复延迟归一化。
    - `palette.rs`：8 套 MD3 协调渐变卡面主题色板。
  - 完整主机端单元测试：`cargo test --lib`（12/12 通过）。
- **Material Design 3 Expressive 视觉重构**：
  - **动态取色 + 日间/夜间双主题 + Edge-to-Edge**。
  - **拟物感虚拟门禁卡 (`VirtualCardView`)**：8 种 MD3 渐变主题、8 类场景图标、对角光泽、非接触波纹水印、实时状态发光描边、等宽 UID 点按复制、**一键隐私遮罩（隐藏中间字节）**。
  - **动态波纹状态卡片 (`PulseHeroView`)**：待机 / 读卡雷达脉冲 / 模拟呼吸光环（自动跟随当前激活卡片主题色）。
  - **实时预览卡片编辑器 (`CardEditorDialog`)**：支持扫描保存、**手动录入 UID/ATQA/SAK（Rust 实时校验）**、外观与备注编辑。
  - **独立全屏设置页 (`SettingsActivity`)**：固定顶栏 + 分组圆角卡片设计。
- **修复与增强**：
  1. **启动/重启不再默认进入读卡模式**：默认冷静待机，点按「开始读卡」才启动监听（读到卡片自动停止）；仍保留可选开关 `设置 → 隐私与启动 → 启动时自动进入读卡模式`（默认关闭）。
  2. **新增「通过 NFC 启动应用 (Launch via NFC)」权限设置跳转与首次询问**：
     - 首次使用时（若系统支持且未允许）弹出引导询问。
     - `设置 → NFC 与权限 → 通过 NFC 启动应用` 实时显示状态并直达系统 `android.nfc.action.CHANGE_TAG_INTENT_PREFERENCE`（`ChangeNfcTagAppsActivity`）。
  3. **JSON 备份导出/导入、自定义 Type 4 NDEF 文本、可配置感应自动恢复延迟（10/15/30/60s）与震动开关**。
  4. **无缝升级**：保留包名 `net.stellafield.taplab`、签名密钥 `tools/debug.jks` 与 0.7 卡包数据/权限。

---

## 快速安装与授权

```powershell
adb install -r .\TapLab.apk
adb shell pm grant net.stellafield.taplab android.permission.WRITE_SECURE_SETTINGS
```

## 构建指南（Windows / Linux / macOS）

### 前置依赖
- Rust (`rustup target add aarch64-linux-android`) + Android NDK r27/r28（可选；未检测到 NDK 时 `build.ps1`/`build.sh` 会自动回退为纯 Java 打包）
- JDK 17+（本项目使用 JDK 25）
- Android SDK `build-tools` 与 `platforms/android-35`

### 构建与测试
```powershell
# 运行 Rust 核心单元测试
cargo test --lib --manifest-path rust\taplab-core\Cargo.toml

# 构建完整 1.0.0 APK（含 16KB 页对齐 libtaplab_core.so）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

Linux / macOS：
```bash
ANDROID_HOME=/path/to/sdk ANDROID_NDK_HOME=/path/to/ndk ./build.sh
```

---

## 实机验证记录（Redmi K70 / `vermeer` / LineageOS 24.0 Android 17）
- `primaryCpuAbi=arm64-v8a`，`lib/arm64-v8a/libtaplab_core.so` 未压缩且 **16KB 页对齐**（`zipalign -c -P 16 -v 4` 通过）。
- `TapLab.apk` 总大小：**462 KB**（v3 签名校验通过，冷启动约 232 ms）。
- 实机设置页确认：`libtaplab_core.so v1.0.0 · 自检通过`。
- 实机 `dumpsys nfc` 确认冷启动后不再触发 `reader_mode_change flags=15`。
- 实机点击「通过 NFC 启动应用」成功直达系统 `Launch via NFC` 页面（`com.android.settings/.spa.SpaActivity`）。
- 0.7 原有卡包数据与 `WRITE_SECURE_SETTINGS` 权限完整保留（示例文档已脱敏，不含实卡 UID）。

## 跨设备兼容性与边界
- **完整可用**：内置 `NfcOemExtension.emulateNfcTechnologyATag` 的 LineageOS 24.0 / AOSP Android 17 / DerpFest 17 等系统 + 支持 `CORE_SET_CONFIG` 自定义 `LA_NFCID1` 的 NFC 芯片 + ADB 授予 `WRITE_SECURE_SETTINGS`。
- **仅读卡与卡包 UI**：未开放 `emulateNfcTechnologyATag` 的零售版 Android 12–16 系统。
- **范围声明**：仅保存与模拟 NFC-A 公开身份参数（`UID`/`ATQA`/`SAK`），不读取或复制 MIFARE Classic 加密扇区与密钥。

## 开源许可与致谢
- 协议：**Apache License 2.0**（见 `LICENSE`）
- 灵感与接口参考：[`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard)（Apache-2.0）
- 历史备份：`TapLab-0.2` ~ `TapLab-0.7` 均已完整保留。
