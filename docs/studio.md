# NFC Studio · 2.0 Preview

## 快速上手

主页 → NFC Studio 集中提供 APDU 和 NDEF 编辑器、私有 HCE v2、ISO-DEP 读卡器、字节分析与兼容性中心。已有卡包、私有协议 AID 和数据存储格式保持兼容。点击已保存的卡片可直接打开原编辑器。

### APDU

本地对测可先使用默认配置。自动 SELECT 后，以下两行分别校验状态字和包括状态字的完整响应。失败会中止后续步骤。没有断言的旧脚本沿用原行为。

```text
80CA000000 => SW=9000
80CA000000 => 4C756D696E5461709000
```

- 在实体读卡器中，同样可以给 ISO-DEP 脚本增加断言。请仅在自己有权使用的测试设备上运行已检查过的指令。
- “测试配置”支持复制 JSON 及粘贴到草稿。导入不会自动发送命令或保存卡片。密钥栏不导出，导入后置空。规则、脚本和响应仍可能包含私密内容。
- 日志标注 APDU 头、状态字和往返耗时。有效负载提供 ASCII、合法 UTF-8 和可解析时的 BER-TLV 视图。本地对测时间只衡量软件处理。独立字节分析工具支持最多 4096 字节。
- 导出概要只保留协议头、长度、状态、耗时和断言结果。原始日志可能包含卡号、认证数据或 NDEF 内容。分享前自行检查。

### NDEF

1. 选择文本、网址、名片、邮件、电话、MIME 或 Wi-Fi。MIME 数据用十六进制输入。Wi-Fi 支持开放网络和 WPA2-PSK，凭据在保存的配置、报文和实体标签中均为明文，目标设备不一定支持导入。
2. 单记录可直接保存。组合消息时，从「记录与标签工具」追加当前记录，切换格式继续制作。最后选择「使用已追加的记录」再保存或模拟。点击列表项可删除。编辑期间退出会丢失未保存的列表。
3. 文本和网址可显示二维码。通过系统图片选择器从本地图片识别二维码，结果只填入草稿，不会打开链接。无需相机权限。
4. 读取实体标签会用读到的消息替换当前记录列表。写入仅支持已格式化、可写且容量充足的自有 NDEF 标签。确认后贴一张卡，写入后立即读回比对。若失败，检查原数据后再决定是否重试。不会自动格式化或锁定标签。
5. 最多 32 条记录、4094 字节消息。Type 4 HCE 对外仍为只读。退出模拟页面即停止应答。

### 触感与诊断

在设置中启用振动反馈。手动 UID 与 Auto-Wake 的振动代表兼容 ROM 上检测到了射频场，不能证明读卡器已经接受该卡。手动模拟仅在进程存活且支持回调时监听。HCE 对首次成功状态字响应反馈一次。相邻事件间隔少于 1.5 秒时合并。Android 13 及以上使用系统硬件反馈类别，旧系统使用默认振动通道。系统仍可限制振动。

[vFlow 设置和令牌撤销](automation.md)

## English

Open **NFC Studio** from Home. Existing profiles remain available in the wallet. The APDU editor and ISO-DEP reader accept the two assertion examples above. The first checks SW1/SW2, the second the full response. A mismatch stops the script. Template JSON omits the key field. Check rules and scripts for secrets. Prefer metadata-only exports. Raw traces can contain credentials.

In **NDEF Studio**, append records from the tools menu, then select the appended list to save or emulate it. Maximum 32 records and 4094 message bytes. Wi-Fi credentials are plaintext. Text and URLs can be shown as QR codes. Import QR images offline through the system picker. Read only your own tags. Confirmed writes replace the next compatible writable NDEF message and compare a fresh read. No formatting or permanent locking.

On supported ROMs, UID feedback indicates field detection only. HCE feedback fires on the first successful reply. Android may suppress vibration. See the [vFlow setup guide](automation.md) for revocable integration.
