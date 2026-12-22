# LuminTap（简体中文）

**一个卡包管理 NFC-A 身份卡、自定义 APDU 卡和 Type 4 NDEF 标签。** LuminTap 支持 Android NFC 读卡、HCE 卡模拟、APDU 对测和系统 NFC 定时开关。兼容的 ROM 还可免 Root 模拟指定 UID。

[下载 2.0 Preview 2](https://github.com/TitaniumX9000/LuminTap/releases/tag/v2.0.0-preview.2) · [稳定版](https://github.com/TitaniumX9000/LuminTap/releases/latest) · [English](README.md)

### 2.0 预览版亮点

**Preview 2** 轻触已保存的卡片，分别编辑数据和卡面。UID、APDU 和 NDEF 均支持照片、透明度、玻璃效果与纹理。APDU 和 NDEF 会话仅在前台运行，离开会话页即停止。桌面小组件显示默认 UID 卡的卡面，轻触左右半区切换默认卡。

换机或卸载前，在设置中创建加密备份并妥善保存密码。加密备份包含卡面、HCE 配置、密钥、扇区和定时计划。普通 UID JSON 仅用于身份卡迁移。

- **首次引导** 检查 NFC、HCE 和 ROM 接口。Android 12 及以上可通过本机无线配对授权，无需电脑。
- **[NFC Studio](docs/studio.md)** 支持多记录 NDEF、离线二维码、APDU 应答断言、BER-TLV 解析和脱敏日志导出。
- **[自动化](docs/automation.md)** 支持按周定时开关 NFC、桌面小组件切卡和 vFlow、Tasker、MacroDroid 广播控制。
- **[兼容性中心](docs/compatibility.md)** 提供本地诊断与双机测试指引。实际发出的 UID 仍需外部读卡器确认。

| 想做什么 | 从哪里开始 |
|---|---|
| 读卡和整理卡片 | 扫描后查看 UID、ATQA、SAK 和芯片类型。扫描保存、手动新建和已有卡片共用编辑器，可预览颜色、花纹、图标并填写备注。扫描参数默认锁定，确认警告后才可修改。 |
| 日常使用门禁卡 | 在「设置 → 权限」确认系统支持，用快捷设置磁贴启停默认卡，也可开启感应唤醒和定时开关 NFC。 |
| 独立定时开关系统 NFC | 无需添加卡片或开启模拟。可设置多个按星期重复的关闭时段，例如 23:00–07:00 和 12:30–13:30，支持跨午夜，新增和编辑时检查重叠。 |
| 自定义 HCE 与 APDU | 设置 AID、SELECT 应答和指令规则，支持本地对测、实体读卡器交互和挑战应答。 |
| 编辑 MIFARE Classic 1K 文件 | 导入或导出二进制 dump、Hex 文本或完整的 MCT 扇区文本，在同一编辑器切换 Text 和 Hex。厂商块与扇区尾块有颜色标记。 |
| 调试实体 CPU 卡和 NFC 标签 | 读卡页在停止命令后继续接管贴卡事件，离开页面才释放。可自定义 ISO 7816-4 APDU 挑战应答，验证 NTAG 424 DNA SUN、写入 SDM 配置，或执行 MIFARE DESFire EV2/EV3 AES-128 双向认证。 |

扫描只导入公开识别参数，不会复制密钥或扇区内容。UID 模拟无法代替加密认证。编辑文件只改本地数据，**写入 SDM 配置会改变实体标签**，请仅操作有授权的卡片。

[English README](README.md) · [更新日志](CHANGELOG.md) · [下载最新版本](https://github.com/TitaniumX9000/LuminTap/releases/latest)

---

## 我的手机能用吗？

**先看功能，再看 ROM。** 从 v1.7 起，APK 不依赖原生 CPU 架构，最低 Android 11（API 30），清单要求 NFC 和 HCE。手机能读卡、能刷公交，或权限页显示「全部授予」，都不能单独证明能模拟指定 UID。

| 功能 | 手机需要满足的条件 |
|---|---|
| 扫描、向实体卡发送 APDU | 打开 NFC。发送 APDU 还需要标签支持 ISO-DEP。读到 UID 不代表能读取受保护的数据。 |
| 自定义 APDU 卡、只读 Type 4 NDEF 标签 | Android HCE 可用，系统能把相应 AID 路由给 LuminTap。无需授予系统设置写入权限。[标准 HCE](https://developer.android.com/develop/connectivity/nfc/hce#device-uid) 不能保证呈现固定 UID。 |
| 指定 NFC-A UID、ATQA、SAK | NFC 已开启，ROM 向应用开放可调用的 `NfcAdapter.getNfcOemExtension()` 和 `NfcOemExtension.emulateNfcTechnologyATag`，已授予 `WRITE_SECURE_SETTINGS`，且控制器和固件接受该组参数。 |
| 感应唤醒 | 在 UID 模拟条件之外，还需要系统允许注册射频场回调，并允许前台服务运行。可先测试手动模拟。 |
| 定时开关 NFC | 独立于卡包。需要系统设置写入权限及 ROM 允许应用调用 NFC 开关接口。没有精确闹钟权限时可能延迟。 |

### 一分钟自查 UID 支持

打开 NFC，进入 **设置 → 关于 → 复制设备兼容性报告**，查看 `Capability` 一行。建议先检查接口，再决定是否授权。

- `NO_NFC` / `NFC_OFF` 表示没有可用的 NFC 适配器或 NFC 已关闭。
- `NO_API` / `API_BLOCKED` 表示应用找不到兼容接口或无法访问。Shizuku 和 ADB 只能辅助授权，无法补上 ROM 缺失的接口。设置默认钱包或「通过 NFC 启动」也不能解决这个问题。
- `NO_PERMISSION` 表示已找到接口，还需按下方步骤授权。
- `READY` 表示通过本机预检。请用有权管理的测试卡开启手动模拟，用第二台读卡设备核对 UID，再停止模拟并检查恢复。即使 UID 一致，要求密钥认证的门禁仍可能拒绝。

### 实测与待验证范围

1.7 Preview 在 vermeer 上验证了实体卡扫描、AID 路由、备份文件往返和感应唤醒计时。唤醒测试向已注册的回调发送了测试事件。本版尚未用外部读卡器核对 UID 和 HCE 应答。

| 设备或系统 | 当前证据 |
|---|---|
| Redmi K70（`23113RKC6C`，`vermeer`）· LineageOS 24.0 / Android 17 | 项目已验证 NFC-A 身份模拟与停止恢复。本次测试机系统为 `24.0-20261219-NIGHTLY-vermeer`。 |
| POCO F6 Pro、其他机型或不同版本的 LineageOS、DerpFest、crDroid、Evolution X、AOSP | 尚未逐一验证。相同代号、芯片或 ROM 名称不能保证系统接口和固件行为相同。 |
| HyperOS、ColorOS、OriginOS、One UI、Pixel 原厂系统等 | 未列为 UID 实测支持。缺少扩展时，仍可按上表使用读卡、标准 HCE、卡包及文件工具。 |

欢迎在 [GitHub Issues](https://github.com/TitaniumX9000/LuminTap/issues) 提交机型、完整 ROM 构建号、兼容性报告，以及手动启动、外部读回、停止恢复和感应唤醒各自的结果。请隐去卡号、密钥、卡片文件和原始报文。

---

## 安装与授权

### 从 1.7 升级或重新安装

1. 在旧版「设置 → 导出卡片备份 (JSON) → 保存文件」将文件保存到下载目录。用「导入卡片备份 (JSON) → 打开文件」核对预览数量后取消。
2. **这份备份只覆盖身份卡**，包括公开参数、备注和外观。密钥、扇区数据、APDU / NDEF 配置和定时计划需另行保存或记录。备份含卡号，请勿公开。
3. 优先尝试覆盖安装。若系统拒绝更新，先确认安装包来源和版本。仅在确认所需数据已另存后卸载旧版，安装目标版本，再从「设置 → 导入卡片备份 (JSON)」打开文件、预览并确认。重新检查授权与默认卡。回退到旧版也可能需要卸载。

### 首次使用

**2.0 预览版** 首次打开会检查 NFC、HCE 和 ROM 的身份模拟接口。所有授权均可跳过，之后可从「设置 → 关于 → 重新查看引导」返回。

Android 12 及以上可在授权页选择本机无线配对。连接 Wi-Fi，将应用和系统无线调试页面分屏，先填连接端口，再打开配对码弹窗填写配对端口和六位码。客户端仅连接本机，执行当前安装包的系统设置写入授权。完成后请在系统中忘记 LuminTap，并恢复原无线调试开关。也可使用 Shizuku、电脑 ADB 或已配置的 Root。

1. 前往 **[Releases](https://github.com/TitaniumX9000/LuminTap/releases/latest)** 下载并安装 `LuminTap-*.apk`。
2. 在兼容系统上使用身份模拟时，可通过 Shizuku 一键授权，或执行一次 ADB 命令：

```bash
adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS
```

3. *可选* 在「设置 → 权限 → 通过 NFC 启动应用」确认加入系统列表。若系统不支持直接登记，可在解锁后回到桌面贴兼容卡片。系统会根据标签类型和应用偏好决定是否弹出选择器。

**感应唤醒** 监听读卡器的射频场，触发后临时启用选定卡片，默认 15 秒后恢复。手动模拟则持续到主动停止。所测 vermeer 系统的射频回调和 NFC-A 配置不依赖默认钱包身份。支付终端也可能触发感应唤醒，如果遇到支付冲突，可先关闭此功能。

---

## 核心特性

- **硬件级 NFC-A 身份模拟**：调用 `NfcOemExtension.emulateNfcTechnologyATag` 模拟公开 `UID`（4 / 7 / 10 字节）、`ATQA`、`SAK`，内置 7 / 6 / 5 参数多签名反射兼容。
- **纯 Kotlin 与 Android 系统加密 API**。SHA-256、HMAC 和 AES 使用系统实现，私有 HCE 使用 AES-256-GCM 和 SecureRandom。
- **身份卡备份**。可在设置中保存 JSON 文件或复制到剪贴板，导入文件和粘贴内容均可先检查再确认。备份包含卡号和备注，请妥善保存。
- **Material Design 3 卡包体验**：动态取色、完整深/浅色适配、8 套渐变配色、4 种卡面纹理（波纹/极简/网格/斜纹）、8 类分类图标、UID 隐私遮罩与中英双语自动跟随系统。
- **快捷设置磁贴一键启停**：模拟中点击立即停止并把 NFC 路由让位给 **Google Wallet / 支付宝**等移动支付；待机时点击一键激活默认卡片。
- **自动化** 在设置首页点开关可直接启停，点标题可进入详情。感应唤醒可选默认卡和延迟。振动反馈和应用语言位于偏好设置。NFC 定时开关可独立使用，关闭时段结束后自动开启系统 NFC。未授予精确闹钟权限时，实际切换可能延迟。
- **MIFARE Classic 扇区探测**：读卡时仅用标准默认密钥做轻量探测，说明卡片是否带有加密保护及适用范围。
- **NFC Studio**：基于 `AES-256-GCM / HMAC-SHA256` 的加密卡挑战-应答模拟工具，支持应用内 Virtual Tap 报文模拟、私有 HCE AID（`F05441504C414254`）以及一键加入卡包。
- **文件导入** 支持通过系统文件选择器导入 1024 字节的 Classic 1K 文件或 2048 位十六进制文本。保存前可检查 64 个块，套用密钥模板会保留尾块访问控制字节。编辑仅作用于本地数据。
- **扇区编辑器** 选中扇区后可切换 Text 和 Hex。对二进制扇区，Text 编辑前三个数据块并保留尾块，Hex 可编辑全部四块。切换扇区会保留草稿，保存时统一应用。
- **设置** 首页顶部可直接切换感应唤醒、定时开关 NFC 和启动时读卡。权限一栏显示授权状态与可用功能，点入后可逐项管理。
- **检查更新** 点击「设置 → 关于 → 检查更新」时才查询 GitHub。若系统限制应用联网，可检查「应用信息 → 移动数据用量 → 允许网络访问」。

## 一个卡包，三类卡片

点击「我的卡片」右侧的 **+**。UID 卡使用 NFC-A 控制器，自定义 APDU 卡响应指定 AID，NDEF 标签通过只读 Type 4 HCE 分享文本、HTTP(S) 网址或电子名片。后两类卡独立于 UID 模拟。点击卡片编辑，点击右侧播放按钮启动。锁形按钮表示启动前需要输入测试密钥。编辑页右上角的钱包图标可以切换配置，更多菜单支持另存为和删除。离开模拟页面后停止应答。

APDU 会话查看器在内存中保留最近一次会话，解析指令头和应答状态，支持导出 TXT。日志可能含有标识符和报文数据，分享前请检查。HCE 配置保存在本机，不包含在 UID 卡片的 JSON 备份中。

### 按状态应答

点「编辑状态转换」填写指令、应答和状态。以下示例让同一条指令连续两次得到不同的数据。

```text
start -> ready | 80CA000000 => 019000
ready -> start | 80CA000000 => 029000
```

在本地读卡脚本中输入两行 `80CA000000` 即可对测。初始状态是 `start`，指定状态的规则优先于通用规则。当前状态填 `*` 表示任意状态，下一状态留空表示不切换。开启读卡器认证后，只有主动勾选了「认证前也允许此指令」的规则可以提前执行，文本格式以 `?` 开头，例如 `?start`。重新 SELECT 或断开连接会重置会话。

## ISO-DEP 读卡器与自定义 HCE

打开 **NFC Studio → 自定义 HCE**，点「本地对测」即可在一台手机上检查收发逻辑。双机测试时，模拟端保持解锁，点击「启动 HCE」并停留在该页面。另一台手机打开「读卡器 · 发送 APDU」，选择 Raw APDU，点「载入 HCE 示例」后启动读卡，再将两台手机靠近。请使用自有的私有 AID。退出 HCE 页面会停止应答。

| 读卡器发送 | 手机应答 | 含义 |
|---|---|---|
| `00A4040007F04C554D494E0100` | `9000` | SELECT 选中示例 AID |
| `80CA000000` | `4C756D696E5461709000` | UTF-8 文本 LuminTap 和成功状态字 |
| 选卡并完成所需认证后，发送未匹配的指令 | `6D00` | 未配置相应规则 |

在模拟端设置 5–16 字节的 AID 和 SELECT 应答，每行写一条精确匹配规则，例如 `80CA000000 => 4C756D696E5461709000`。应答末尾包含 SW1/SW2。读卡器填写 AID 后会自动发送 SELECT，也可以留空，逐行填写完整的十六进制指令。部分指令会修改卡片数据，请仅操作已获授权的测试卡。

**可选的读卡器认证** 使用 LuminTap 测试协议。两端选择相同算法和测试密钥。读卡器先发 `0084000010` 获取 16 字节随机挑战，再发 `0082000008{MAC}`，通过后才能使用自定义规则。读卡器会自动计算并替换 `{MAC}`，AES-CMAC 取从 0 开始的奇数下标字节，HMAC-SHA256 取前 8 字节。挑战仅允许尝试一次，重新选卡或断开连接会重置认证。该流程只验证读卡器，不提供双向认证或后续报文加密。保存配置时，规则和脚本以明文留在本机，专用密钥字段不会保存。

**扇区文件与私有协议** 默认折叠。编辑后先保存，可导出 1024 字节的二进制文件、Hex 文本或 MCT。导出包含完整尾块，其中可能有密钥。纯文本扇区使用零填充和默认尾块。Android HCE 无法直接模拟原生 Classic 扇区。

### DIY 私有协议 v2

仅影响 AID `F05441504C414254`。旧版读卡程序需要按 [v2 报文规范](README.md#diy-private-hce-v2) 更新。本地卡片和扇区配置可以沿用。先用 GET INFO 确认版本，再获取 16 字节挑战。每个挑战只能验证一次，验证通过后可读取对应扇区。每次读取都使用新的 12 字节 IV，返回密文及 16 字节 GCM 认证标签。密文预览为独立示例，同一内容每次生成的报文也会不同。

该协议仅用于测试。请使用高熵测试密钥，避免使用真实门禁或支付凭据。密钥保存在应用偏好设置中，身份卡 JSON 不包含密钥。切勿公开会话报文。

## 限制说明

- **MIFARE Classic 加密扇区**：LuminTap 仅模拟公开的 NFC-A 身份参数，不会读取、破解 `Crypto-1` 加密扇区。仅核对卡号的门禁通常可刷开；校验扇区密文的门禁无法通过普通手机模拟。
- **`0x08` 开头的 4 字节卡号**：按 ISO/IEC 14443-3 与 NCI 2.0 规范，首字节 `08` 保留给动态随机 ID，大多数 NFC 控制器无法将其固定输出。
- **移动支付让位与息屏刷卡**：付款前点一下下拉快捷设置磁贴或主页「停止」即可交回支付路由。息屏刷卡依赖机型 `/vendor/etc/libnfc-*.conf` 中开启 `CE_ON_SCREEN_OFF_STATE=1` 且 `SCREEN_OFF_POWER_STATE` 不为 `0`。
- **单回调独占**：AOSP `NfcService` 全局只允许一个特权 `NfcOemExtension` 回调，若 ROM 预装了常驻独占该接口的厂商钱包，可能出现冲突。

## 构建与测试

Rust 实现保留在 [v1.6.0 标签](https://github.com/TitaniumX9000/LuminTap/tree/v1.6.0)，暂停维护。当前构建无需 Cargo 和 NDK。使用 JDK 21 和 Android SDK 35。脚本自动校验 Kotlin 2.0.21 编译器，运行 JVM 测试后使用 R8 打包。

```bash
# Windows 构建
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1

# Linux / macOS 构建
ANDROID_HOME=/path/to/sdk ./build.sh
```

## 开源许可

[Apache License 2.0](LICENSE) · 参考项目 [`DerpFest-AOSP/android_packages_apps_AccessCard`](https://github.com/DerpFest-AOSP/android_packages_apps_AccessCard)（Apache-2.0）。
