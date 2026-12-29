# LuminTap 更新日志

## 2.0.0

### LuminTap 2.0 · 中文

- **卡包** 统一管理 UID、APDU 和 Type 4 NDEF 卡。多张私有 AID 卡可与一张 NDEF 卡在后台同时响应。
- **桌面小组件** 轻触卡面启停，点右侧箭头切卡。1×1 开关直接控制默认 UID 卡。优化了 NFC 关闭时的启动等待。
- **自动化** 支持按周定时开关 NFC。常在固定时间刷卡，可以设置 UID 预激活时段，减少感应唤醒首次漏读。
- **NFC Studio** 可制作 NDEF 标签、调试 APDU 和回放通信记录。
- **检查更新修复** 版本比较现在支持 `alpha`、`beta`、`preview` 和 `rc` 预发布号，避免从 RC 版检查正式版更新时误报失败。

**升级前** 请先导出加密备份并保存密码，尤其是需要卸载重装时。模拟门禁卡号和定时开关 NFC 需先授予「写入安全设置」，仅读卡可先跳过。如仍在使用 `2.0.0-rc.1` / `rc.2`，请直接下载本版 APK 覆盖安装。

感谢 OpenAI Codex (@codex) 和 Google Gemini (@gemini-code-assist) 参与本版开发、界面设计与测试。

### LuminTap 2.0 · English

- **Wallet** brings UID, APDU and Type 4 NDEF cards together. Multiple private AIDs and one NDEF tag can respond in the background.
- **Home screen widgets** let you tap the card to toggle it or the right arrow to browse. The 1×1 switch controls your default UID card. Starting with NFC off now takes less time.
- **Automation** supports weekly NFC schedules. Set UID preactivation windows to reduce missed first taps with Auto-Wake.
- **NFC Studio** lets you create NDEF tags, test APDUs and replay traces.
- **Update check fix** Version comparison now handles `alpha`, `beta`, `preview` and `rc` prereleases so RC builds don't falsely fail when checking for stable releases.

**Before upgrading**, export an encrypted backup and keep its password, especially if reinstalling. To emulate access card UIDs and schedule NFC, grant Write secure settings; skip only if you just want to scan cards. If you are on `2.0.0-rc.1` / `rc.2`, install this APK directly over it.

Built with contributions from OpenAI Codex (@codex) and Google Gemini (@gemini-code-assist) across development, UI design and testing.

## 2.0.0-rc.1 · 2026-12-25

Android `versionCode` 28，`versionName` `2.0.0-rc.1`。

### 架构与可靠性
- **后台 HCE 与多 AID 路由**：APDU（`F*` 私有 AID）与 Type 4 NDEF 支持离开应用后继续模拟，多张不同 AID 卡片可同时启用，自动拒绝重复或支付 AID，不抢占默认钱包。
- **UID 状态机（`UidSession`）**：统一关闭、手动、临时、感应唤醒与预激活五种状态；手动常驻模拟接入前台服务，修复后台约 47 秒冻结终止导致 UID 变随机与状态不同步的问题。
- **UID 预激活时段**：可在自动化计划中为单个时段开启预激活（默认关闭），时段内常驻模拟避免 Auto-Wake 首次寻卡竞态，时段外自动恢复 Auto-Wake；新增首次刷卡竞态与锁屏提示。
- **状态与存储收敛**：引入 `AppState` 合并重复刷新；拆分 `SettingsActivity`（1,792 → 562 行）为权限、自动化、排程、诊断等独立页面模块；统一卡面与活动卡存储访问。

### 交互与视觉
- **单窗口跟手翻页**：Wallet、Studio、Settings 共用单窗口并保留滚动位置，底部导航支持跟手拖动切换与快速轻扫（`vermeer` 连续 16 次拖动卡顿率 0.28%，P95 8 ms）。
- **卡包增强**：支持长按拖动排序、置顶常用卡、快捷菜单（编辑数据/卡面、复制、删除），小组件同步排序（两侧切卡、中间启停）；点击顶部 HCE 状态胶囊打开路由总览并支持单独/全部停止。
- **卡面与工具**：图片改为异步解码 + 内存预算缓存；加密备份恢复前显示新增/修改/移除差异数量；Studio 新增离线 APDU 报文回放；修复单色图标左上角路径毛刺。
- **UI 修复**：`Theme.dropdown` 弹窗宽度动态匹配控件宽度并下移到箭头下方，不再遮挡右侧箭头；首页隐藏 UID 的眼睛图标移至「我的卡片」右侧「添加」按钮旁。

### 验证范围
- JVM 回归测试（APDU / 计划 / 导入与版本 / AES-GCM v2 互通与身份）全部通过。
- `vermeer` + PCR532（PN532 1.6）实机验证：UID、双 APDU、NDEF、多 AID 共存、UID+HCE 共存、后台 75 秒防冻结、预激活首次寻卡、跨时段自动换卡与锁屏行为均通过；签名 APK 377,966 字节（低于 400 KB 预算）。

## 2.0.0-preview.2

- 卡包支持单独编辑 UID、APDU 和 NDEF 卡面，可选照片、透明度、玻璃效果和纹理。APDU 和 NDEF 仅在前台会话中运行，离开页面即停止。
- 新增加密 JSON 备份与恢复。卸载前请导出并保存密码，普通 UID JSON 不含完整卡包。
- 桌面小组件沿用默认 UID 卡面，轻触左右半区切卡。新增主题选择、权限定位高亮与兼容性报告整合。
- 收紧 R8 保留规则，启用混淆。

## 2.0.0-preview.1

- 全新叠卡图标、Material 3 Expressive 首页与可跳过的首次引导。Android 12+ 支持本机无线调试配对授权。
- NFC Studio 新增多记录 NDEF、离线二维码、APDU 断言、BER-TLV 解析与脱敏日志。
- 按周定时开关系统 NFC，支持跨夜时段与冲突检查。桌面小组件切换默认卡，支持 vFlow、Tasker 和 MacroDroid。
- 兼容性中心提供本地诊断和双机测试。指定 UID 仍需 ROM 支持，本版尚未完成外部读卡器回读验证。

## 1.7.0 · 2026-12-22

Android `versionCode` 22，`versionName` `1.7.0`。

- 全量迁移至 Kotlin 和 Android 加密 API，启用 R8 裁剪。构建无需 Rust、JNI 或 NDK。旧 Rust 实现保留在 v1.6.0 标签，暂停维护。
- **私有协议 v2 有报文兼容性变化**。DIY 私有 AID 使用 AES-256-GCM，读卡端须更新到 v2。本地扇区、密钥配置和已有身份卡可沿用。自定义 APDU 规则、Type 4 NDEF、SUN、DESFire 协议不变。
- 身份卡 JSON 可保存为文件，或从系统文件选择器打开并预览。沿用剪贴板方式。合并已有身份时保留本机 ID、关联的 DIY 配置和默认卡关系。
- 首页识别卡片后保留静默读卡状态，关闭结果、离开页面或切换模拟时释放，减少持续贴卡导致的重复振动。

## 1.6.0 · 2026-12-21

Android `versionCode` 21，`versionName` `1.6.0`。

- 首页卡包支持 NFC-A UID、自定义 APDU 和只读 Type 4 NDEF 三类卡片。支持保存和切换多套 HCE 配置。
- 自定义 AID、SELECT 应答和按状态匹配的 APDU 规则，支持本地对测、会话查看和 TXT 导出。NDEF 可分享文本、网址和电子名片。
- 扫描保存、手动新建和已有 UID 卡共用编辑器，首次保存前即可选择卡面。扫描参数默认锁定。
- Classic 1K 文件支持二进制、Hex 和 MCT 导出。扇区工具默认收起。
- 读卡页空闲和停止命令后继续接管贴卡事件，修复重复振动和跳转到其他应用的问题。离开页面即释放。
- Android 应用层迁移至 Kotlin，保留 Rust 核心。更新中英文机型与 ROM 自查指南。

## 1.5.1 · 2026-12-21

Android `versionCode` 20，`versionName` `1.5.1`。

- 支持在兼容系统上确认登记「通过 NFC 启动」，保留已有的拒绝记录。已获得系统设置权限时隐藏 Shizuku 辅助授权入口。
- NFC 定时开关支持多个每日时段，自动处理跨午夜和重叠，可独立控制系统 NFC。原有定时设置自动沿用。
- 感应唤醒可在二级设置选择默认卡、恢复延迟和震动。修复自动恢复计时器可能误停手动模拟的问题。
- 调整设置页面顺序，更新中英文使用说明。

## 1.5.0 · 2026-12-21

Android `versionCode` 19，`versionName` `1.5.0`。

- 扫描结果与卡包接入 DIY 工具箱，默认锁定 UID、ATQA 和 SAK，修改前需确认。
- 新增 Classic 1K 文件导入、Text / Hex 编辑、密钥模板和特殊块标记。
- 新增实体卡读卡器模式，支持自定义 APDU、NTAG 424 DNA SUN 验证与 SDM 配置、DESFire EV2/EV3 AES-128 认证。
- 精简首页和设置，集中展示权限与可用功能，支持在「关于」手动检查 GitHub 更新。

## 1.4.0 · 2026-12-20

Android `versionCode` 18，`versionName` `1.4.0`。

- **全新品牌与包名迁移**：项目正式更名为 **LuminTap**，包名迁移至 `net.stellafield.lumintap`，Rust 核心库更名为 `liblumintap_core.so`（`rust/lumintap-core`），构建产物为 `LuminTap.apk`。
- 完整保留 `1.3.2` 全部功能（Shizuku 零依赖授权与自动 `pm grant`、前台 NFC 优先分发、首次启动「通过 NFC 启动」引导、MIFARE 探测与自然提示、定时开关与 DIY 工具箱）。

## 1.3.2 · 2026-12-20

Android `versionCode` 17，`versionName` `1.3.2`。

- **修复 Shizuku AIDL 事务码偏移 bug**：修正 `IShizukuService`（`8/15/16/18`）与 `IShizukuApplication`（`2/3`）事务码为 `IBinder.FIRST_CALL_TRANSACTION + N`，并增加 `onBinderReceived` 并发防重入。已在 `vermeer`（Redmi K70 / Android 17 / Shizuku 13.6.0）实测通过：正常弹出 Shizuku 官方授权框，允许后自动执行 `pm grant` 授予 `WRITE_SECURE_SETTINGS`。
- **前台 NFC 标签优先分发 (`enableForegroundDispatch`)**：在保持默认待机启动（不主动开启读卡模式）的前提下，当 LuminTap 处于前台时优先接收实体卡贴近事件，避免首次扫卡注册「通过 NFC 启动」时被支付宝等应用抢先拦截跳转。
- **优化「通过 NFC 启动」引导文案**：用更自然的语言说明重装后首次在应用内扫卡即可出现在系统列表中。

## 1.3.1 · 2026-12-20

Android `versionCode` 16，`versionName` `1.3.1`。

- **修复 Shizuku 运行时误报「未启动」**：改为实现官方 Shizuku Binder 推送协议（导出受 `INTERACT_ACROSS_USERS_FULL` 保护的 `LuminTapShizukuProvider` 接收 `sendBinder`，并补齐 `moe.shizuku.api.BinderContainer` 与 `moe.shizuku.client.V3_SUPPORT`）。
- **零依赖接入 Shizuku 授权与自动执行 `pm grant`**：
  - 在「设置 → NFC 与权限」支持直接向 Shizuku 发起授权申请，将 LuminTap 加入 Shizuku 的「已授权应用」列表。
  - 用户允许后，LuminTap 自动通过 `IShizukuService.newProcess` 执行 `pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS`，全程无需电脑或手动复制命令。
  - 首页缺少 `WRITE_SECURE_SETTINGS` 权限且检测到 Shizuku 运行时，直接显示「通过 Shizuku 授权」按钮。
- **构建脚本支持递归编译 `src/`**：更新 `build.ps1` 与 `build.sh`，递归编译并打包 `net/` 与 `moe/` 字节码目录。
- 兼容性报告新增 `shizukuAuthorized=` 字段。

## 1.3.0 · 2026-12-20

Android `versionCode` 15，`versionName` `1.3.0`。

- **轻量 Shizuku 状态探测与入口 (`ShizukuGrant.java`)**：零第三方 AAR 依赖，通过标准 `ContentProvider` 探测 `moe.shizuku.privileged.api` 安装与运行状态，支持从「设置 → NFC 与权限」一键唤起 Shizuku。
- **一键复制设备兼容性报告**：在「设置 → 关于 LuminTap」新增「复制设备兼容性报告」，输出脱敏的机型、Android 版本、命中的 `emulateNfcTechnologyATag` 参数数量（7/6/5）与权限状态，便于社区提交新机型适配 Issue（不含任何卡号或隐私信息）。
- **关于页显示 API 参数个数 (`arity`)**，方便跨 ROM 排查反射签名差异。

## 1.2.2 · 2026-12-20

Android `versionCode` 14，`versionName` `1.2.2`。

- **快捷设置磁贴一键启停与让位移动支付**：点击下拉磁贴可直接停止当前门禁模拟并恢复默认 NFC 路由（把支付路由交回 Google Wallet / 支付宝等），待机时点击直接激活感应自动卡（或首张已保存卡片）。
- **重绘快捷磁贴图标（`ic_tile.xml`）**：改为清晰的圆角门禁卡轮廓 + 磁条 + 右侧小波纹，不再与 Wi-Fi 图标混淆。
- **精简并改为英文默认 README**：[README.md](README.md) 面向 GitHub 首页更简洁清晰、易于搜索，完整中文说明拆分至 [README_zh.md](README_zh.md)。
- **修正 `0x08` 随机 RID 前缀限制**：
  - 将 DIY 工具箱默认演示 UID 从 `08 54 41 50` 改为 `04 54 41 50`。
  - Rust 核心新增 `is_random_rid_prefix` 检测，并在读卡、手动编辑与加入卡包时给出自然清晰的提示，说明以 `08` 开头的 4 字节 UID 按规范可能无法固定输出。
- **MIFARE Classic 扇区只读探测与自然语言提示**：读卡时使用标准默认密钥做轻量只读检测，用通顺地道的语言说明卡片是否含加密扇区及实际适用范围。
- 设置页「关于 LuminTap」改为动态读取 APK `versionName`。
- 补充跨机型底层限制与息屏供电配置（`CE_ON_SCREEN_OFF_STATE` / `SCREEN_OFF_POWER_STATE`）排查说明。

## 1.2.1 · 2026-12-20

Android `versionCode` 13，`versionName` `1.2.1`，Rust 核心 `1.2.0`。

- 保留首次授权弹窗和原有操作入口，按缺少的权限说明对应功能。
- 修正英文界面中的中文通知、快捷操作、输入校验及部分状态消息，保留用户填写的卡名和备注。
- 打开 NFC 设置时优先使用系统专页；若 ROM 未提供对应入口，依次尝试 NFC 面板、无线设置和系统设置。
- 首页初始化 HCE 服务失败时仍可打开应用；启动 Type 4 测试时若服务不可用，显示错误提示。
- `rust/lumintap-core/src/nci_policy.rs` 重构为表驱动 `DEVICE_BASELINES`，便于跨机型 PR 扩展。
- `AccessBackend.java` 增加 `emulateNfcTechnologyATag` 多签名反射兼容（依次匹配 7 / 6 / 5 参数签名）。
- `build.ps1` / `build.sh` 改为自动读取 `AndroidManifest.xml` 版本号，并支持通过环境变量使用独立发布签名 keystore。
- 新增 `.github/workflows/build.yml` CI 构建与 Tag 自动发布工作流。

### 验证范围

- Rust 单元测试：`cargo test --lib`（18/18 通过）。
- 打包签名校验：v3 签名通过，16KB 页对齐（`liblumintap_core.so`）。
- 实机验证（Redmi K70 / `vermeer` / LineageOS 24.0 Android 17）：覆盖安装成功，`versionCode=13`，`versionName=1.2.1`，冷启动约 307 ms，`WRITE_SECURE_SETTINGS` 授权保留。
- 跨 ROM 仅核对公开接口与多签名反射逻辑，尚未在非 `vermeer` 机型上实测。

[1.2.0 及更早版本记录](README.md)
