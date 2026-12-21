# LuminTap（简体中文）

LuminTap 是 Android NFC 读卡器和本地卡包，在兼容的 LineageOS、DerpFest 等 AOSP 系统上支持免 Root 的 NFC-A 门禁卡 UID 模拟。已在 Redmi K70（vermeer）上验证身份模拟。

| 想做什么 | 从哪里开始 |
|---|---|
| 读卡和整理卡片 | 扫描后查看 UID、ATQA、SAK 和芯片类型。扫描结果和卡片详情都能打开 DIY 工具箱，识别参数默认锁定。 |
| 日常使用门禁卡 | 在「设置 → 权限」确认系统支持，用快捷设置磁贴启停默认卡，也可开启感应唤醒和定时开关 NFC。 |
| 独立定时开关系统 NFC | 无需添加卡片或开启模拟。可设置多个每日关闭时段，例如 23:00–07:00 和 12:30–13:30，支持跨午夜和重叠时段。 |
| 编辑 MIFARE Classic 1K 文件 | 导入二进制 dump、Hex 文本或完整的 MCT 扇区文本，在同一编辑器切换 Text 和 Hex。厂商块与扇区尾块有颜色标记。 |
| 调试实体 CPU 卡和 NFC 标签 | 在读卡器模式下自定义 ISO 7816-4 APDU 挑战应答，验证 NTAG 424 DNA SUN、写入 SDM 配置，或执行 MIFARE DESFire EV2/EV3 AES-128 双向认证。 |

扫描只导入公开识别参数，不会复制密钥或扇区内容。UID 模拟无法代替加密认证。编辑文件只改本地数据，**写入 SDM 配置会改变实体标签**，请仅操作有授权的卡片。

[English README](README.md) · [更新日志](CHANGELOG.md) · [下载最新版本](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## 安装与授权

1. 前往 **[Releases](https://github.com/TitaniumX9000/LuminTap/releases/latest)** 下载并安装 `LuminTap-*.apk`。
2. 在兼容系统上使用身份模拟时，可通过 Shizuku 一键授权，或执行一次 ADB 命令：

```bash
adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS
```

3. *可选* 在「设置 → 权限 → 通过 NFC 启动应用」确认加入系统列表。若系统不支持直接登记，可在解锁后回到桌面贴兼容卡片。系统会根据标签类型和应用偏好决定是否弹出选择器。

**感应唤醒** 监听读卡器的射频场，触发后临时启用选定卡片，默认 15 秒后恢复。手动模拟则持续到主动停止。所测 vermeer 系统的射频回调和 NFC-A 配置不依赖默认钱包身份。支付终端也可能触发感应唤醒，如果遇到支付冲突，可先关闭此功能。

---

## 已验证机型与 ROM 兼容性

| 机型 / 芯片 | 系统 ROM | 支持状态 |
|---|---|---|
| **Redmi K70**（`vermeer` / POCO F6 Pro）· NXP SN100 | **LineageOS 24.0**（Android 17） | 已实测（`CORE_SET_CONFIG` 写 `LA_NFCID1` + 自动恢复基线） |
| 小米 / 红米 / 一加 / 索尼 / Pixel（NXP / ST） | **DerpFest 17**、**crDroid**、**Evolution X**、**AOSP 15–17** | 系统内置 `NfcOemExtension.emulateNfcTechnologyATag` 时完整可用 |
| 普通零售版 Android 12–16（无扩展接口） | 原厂 ROM | 仅读卡、卡包 UI 与 DIY 工具箱 |

---

## 核心特性

- **硬件级 NFC-A 身份模拟**：调用 `NfcOemExtension.emulateNfcTechnologyATag` 模拟公开 `UID`（4 / 7 / 10 字节）、`ATQA`、`SAK`，内置 7 / 6 / 5 参数多签名反射兼容。
- **Rust 核心引擎（`liblumintap_core.so`，16KB 页对齐）**：零外部依赖，负责身份校验、`0x08` 随机 RID 检测、芯片分类、只读 Type 4 NDEF APDU、跨机型基线表（`DEVICE_BASELINES`）、射频防抖、JSON 备份编解码与 DIY 工具箱加密引擎。
- **Material Design 3 卡包体验**：动态取色、完整深/浅色适配、8 套渐变配色、4 种卡面纹理（波纹/极简/网格/斜纹）、8 类分类图标、UID 隐私遮罩与中英双语自动跟随系统。
- **快捷设置磁贴一键启停**：模拟中点击立即停止并把 NFC 路由让位给 **Google Wallet / 支付宝**等移动支付；待机时点击一键激活默认卡片。
- **自动化** 在设置首页点开关可直接启停，点标题可进入详情。感应唤醒可选默认卡、延迟和震动。NFC 定时开关可独立使用，关闭时段结束后自动开启系统 NFC。未授予精确闹钟权限时，实际切换可能延迟。
- **MIFARE Classic 扇区探测**：读卡时仅用标准默认密钥做轻量探测，说明卡片是否带有加密保护及适用范围。
- **DIY 工具箱**：基于纯 Rust `SHA-256 / HMAC-SHA256 / CTR` 的加密卡挑战-应答模拟工具，支持应用内 Virtual Tap 报文模拟、私有 HCE AID（`F05441504C414254`）以及一键加入卡包。
- **文件导入** 支持通过系统文件选择器导入 1024 字节的 Classic 1K 文件或 2048 位十六进制文本。保存前可检查 64 个块，套用密钥模板会保留尾块访问控制字节。编辑仅作用于本地数据。
- **扇区编辑器** 选中扇区后可切换 Text 和 Hex。对二进制扇区，Text 编辑前三个数据块并保留尾块，Hex 可编辑全部四块。切换扇区会保留草稿，保存时统一应用。
- **设置** 首页顶部可直接切换感应唤醒、定时开关 NFC 和启动时读卡。权限一栏显示授权状态与可用功能，点入后可逐项管理。
- **检查更新** 点击「设置 → 关于 → 检查更新」时才查询 GitHub。若系统限制应用联网，可检查「应用信息 → 移动数据用量 → 允许网络访问」。

## 限制说明

- **MIFARE Classic 加密扇区**：LuminTap 仅模拟公开的 NFC-A 身份参数，不会读取、破解 `Crypto-1` 加密扇区。仅核对卡号的门禁通常可刷开；校验扇区密文的门禁无法通过普通手机模拟。
- **`0x08` 开头的 4 字节卡号**：按 ISO/IEC 14443-3 与 NCI 2.0 规范，首字节 `08` 保留给动态随机 ID，大多数 NFC 控制器无法将其固定输出。
- **移动支付让位与息屏刷卡**：付款前点一下下拉快捷设置磁贴或主页「停止」即可交回支付路由。息屏刷卡依赖机型 `/vendor/etc/libnfc-*.conf` 中开启 `CE_ON_SCREEN_OFF_STATE=1` 且 `SCREEN_OFF_POWER_STATE` 不为 `0`。
- **单回调独占**：AOSP `NfcService` 全局只允许一个特权 `NfcOemExtension` 回调，若 ROM 预装了常驻独占该接口的厂商钱包，可能出现冲突。

## 构建与测试

```bash
# Rust 单元测试
cargo test --lib --manifest-path rust/lumintap-core/Cargo.toml

# Windows 构建
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1

# Linux / macOS 构建
ANDROID_HOME=/path/to/sdk ANDROID_NDK_HOME=/path/to/ndk ./build.sh
```

## 开源许可

[Apache License 2.0](LICENSE) · 参考项目 [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard)（Apache-2.0）。
