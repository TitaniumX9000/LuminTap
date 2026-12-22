# Compatibility · 社区兼容性记录

One row per device, ROM build and app version. A successful API call does not prove what a reader received. “—” means untested. Use [the report template](../.github/ISSUE_TEMPLATE/compatibility.md) to contribute. This table ships in the repository only. No accounts, uploads or online device checks.

| Device | ROM | App | UID start/stop | RF callback | External UID | External HCE | Screen off |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Redmi K70 · vermeer | LineageOS 24 · 20261219 nightly · Android 17 | 1.7 Preview | OK | Registered, synthetic event only | — | — | — |
| Redmi K70 · vermeer | LineageOS 24 · Android 17 | 1.8 Preview | — | — | — | Test AID registered and removed locally only | — |

## 1.8 Preview · 双机对测

- **APDU** 在设置 → 兼容性中心，一台开启测试卡，另一台点验证 APDU 应答，再将天线贴近。模拟端需要 HCE，读卡端需要 NFC-A 和 ISO-DEP。无需相同 ROM。测试卡只在对话框保持前台时使用。若系统出现应用选择器，请选测试版本。以读卡端的验证结果为准。
- **UID** 在读卡端点比对 UID，先读自己的测试标签，移开并关闭结果，再点同一项读取模拟端的对应身份卡。比对 UID、ATQA 和 SAK 原始字节。不要在模拟端开启 APDU 测试卡。若读卡端隐藏 UID，仍在内存中完整比较。测试自有数据即可，结果不代表门禁可用。
- **NDEF** 同样分两次读取 NFC-A 标签与模拟卡，比对 Android 提供的完整 NDEF 消息序列化字节。即使文本相同，语言或记录类型不同也可能不一致。两项基准独立，可手动重置，退出页面即清除。
- **感应唤醒** 模拟端开启事件日志、配置默认测试卡并打开感应唤醒。读卡端进入 UID 比对产生射频场。分别核对 FIELD、AUTO_STARTED、外部读回和 AUTO_RESTORED。首次轮询可能早于身份切换，记录首次结果，必要时在超时前移开再贴。真实射频和注入测试事件分开报告。
- **定时开关** 核对 ALARM_TICK、REQUEST_ON/OFF 与系统实际开关状态。请求受理不代表切换已经完成。EXACT / INEXACT 表示下一次闹钟的安排方式。若延迟，先检查精确闹钟授权、应用后台限制和 ROM 自启动设置，无需统一关闭电池优化。
- **日志** 默认关闭，最多保留 48 条，最新在前。关闭会停止收集，清空会删除已有记录。兼容性中心的报告含时间、机型、构建 ID、权限和事件，不含卡号、原始报文或密钥。关于页的基础报告不含事件。分享前请复核内容。

## Reader fixture

Keep the test card dialog in the foreground. For an independent ISO-DEP reader, select the temporary test AID with `00A4040007F04C554D494E1800` and expect `9000`. Send `80CA000000` and expect `4C756D696E5461709000`. Timing covers the ISO-DEP connection and both commands, excluding discovery. This public fixture checks routing and response bytes only. Test custom profiles separately with the APDU reader.

For UID or NDEF, read a reference first, remove it, then repeat with the emulated card on the same reader. Exit the page to discard references. Record RF detection, actual readback and restoration separately. Check logs locally before sharing.
