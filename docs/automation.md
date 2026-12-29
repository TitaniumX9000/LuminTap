# Automation · LuminTap 2.0

## 设置 → 定时开关 NFC

添加关闭时段，点击重复日期选择开始日。周五 23:00–07:00 包括周六凌晨。相邻时段允许首尾相接，重复、完全包含、跨周重叠均会提示冲突。全天候关闭整周的计划无法保存。

旧版时段默认每天重复。已启用的旧重叠计划继续按合并结果运行，编辑器标记冲突，停用后需要先修正才能重新启用。在计划关闭期间可临时开启 NFC，下一次计划切换后恢复自动管理。修改计划、调整系统时间或时区、重启会重新计算。

## 设置 → 自动化

- **定时选卡** 默认在感应唤醒或磁贴触发时选卡。开启感应唤醒和 NFC 后，可按时段额外启用 UID 预激活。1×1 桌面开关始终指向手动设置的默认 UID 卡。
- **临时模拟** 选择已保存的身份卡，选 30、60 或 300 秒。需要系统精确闹钟授权和可用的 UID 接口，不会覆盖已有模拟。模拟期间可提前停止。手动切换其他卡会取消旧计时。系统限制、强行停止或撤销闹钟权限可能使恢复延迟，请核对停止状态。
- **桌面小组件** 解锁后轻触大组件卡面启停模拟，点右侧箭头切换到下一张卡。选中 UID 卡会更新默认卡，浏览 APDU 或 NDEF 卡不会改变默认 UID。1×1 组件只启停默认 UID 卡，无需开启感应唤醒。桌面会显示卡名和卡面，请勿使用敏感照片。
- **临时开启 NFC** 如果 NFC 原本关闭，系统支持且已授予「写入安全设置」时，小组件会临时开启 NFC。最后一张卡停用后，应用会尝试恢复关闭。NFC 已开启时，读卡和标准 APDU、NDEF 模拟无需这项权限。
- **小组件排查** 在「设置 → 自动化 → 小组件使用帮助」可以刷新两个组件，或打开应用信息。
  - 无法添加时，长按桌面空白处，在「小组件」或「插件」中查找 LuminTap。
  - 只显示灰色图标时，先打开应用并刷新。若仍无卡面，在应用信息的电池设置里检查是否允许后台运行。按需调整后重新添加组件，不必默认关闭电池优化。
  - 点击无反应时，先解锁手机，在「设置 → 感应唤醒 → 默认卡片」选择 UID 卡，感应唤醒本身可以关闭。手动打开 NFC，在卡包中试一次，排除系统接口或权限问题。需要密钥的 APDU 卡请在卡包内启动。
  - 仍能复现时，请提供机型、ROM、启动器版本、组件尺寸和具体表现。截图请遮住卡号和私人照片。
- **桌面快捷方式** 固定单张身份卡、APDU 或 NDEF 卡。卡片名称会显示在桌面上，请自行移除已不用的快捷方式。
- **Tasker / MacroDroid** 只允许已解锁设备按令牌设定的身份卡和时长启动。点选卡片和时长后复制令牌。任何获得令牌的应用均可重复触发该项操作，请勿分享或将令牌放入日志。删除卡片会撤销关联令牌，也可以在自动化页撤销全部令牌。

## vFlow

在「设置 → 自动化 → vFlow / Tasker / MacroDroid」选择身份卡和时长，点「复制 vFlow 命令」。在 vFlow 工作流中添加执行 Shell 命令的动作，粘贴命令，选择已授权的 Shizuku 执行模式。运行时请解锁手机、开启 NFC，并确保没有其他模拟会话。Preview 和正式版各有独立的包名与授权。

每条命令都含一个可复用的私密令牌。不要分享原命令、含令牌的工作流、执行日志或截图。不再使用时，在自动化页撤销令牌。广播发送成功只说明已投递，请在 LuminTap 检查计时状态。此集成使用 [vFlow Shell Command](https://github.com/ChaoMixian/vFlow/blob/master/app/src/main/java/com/chaomixian/vflow/core/workflow/module/shizuku/ShellCommandModule.kt)，无需另装 LuminTap 插件。

Select a card and duration under Automation, copy the vFlow command, then paste it in a Shell Command action using Shizuku. Keep the workflow private. A delivered broadcast does not guarantee activation. Check the active card in LuminTap.

## Tasker / MacroDroid

Create a timer token under Settings → Automation. Configure **Send Intent** as a broadcast with the following values. Use the exact package shown in the app.

| Field | Value |
| --- | --- |
| Action | `net.stellafield.lumintap.RUN` |
| Package | `net.stellafield.lumintap.preview` for Preview, `net.stellafield.lumintap` for release |
| Class | `net.stellafield.lumintap.AutomationReceiver` |
| Extra | String named `token` with the private value copied from LuminTap. In Tasker use `token:YOUR_VALUE`. |
| Target | Broadcast Receiver |

Each token permits repeated activation of one saved UID card for its configured duration only. Keep it private. The device must be unlocked, NFC on, exact alarms allowed and emulation idle. Revoke access in Automation. No account or network connection is required.

## Weekly schedules and shortcuts

NFC Schedule uses the weekdays on which each off window starts. Midnight and Sunday boundaries are supported. Adjacent windows are allowed. Existing overlaps are flagged for correction. Use the temporary override during quiet hours to turn the radio on until the next transition.

The 1×1 switch controls the default UID card, even with Auto-Wake off. Unlock the phone, then tap the large widget’s card face to start or stop emulation. Tap the right arrow for the next card. Selecting a UID card updates the default. Browsing APDU or NDEF cards leaves it unchanged. Card names and artwork are visible on the launcher.

**Temporary NFC access.** On supported ROMs, widgets can use Write secure settings to turn NFC on temporarily. If NFC was off, LuminTap tries to switch it off again when the last card stops. With NFC on, scanning and standard APDU or NDEF emulation work without this permission.

**Widget help** is under Settings → Automation. If pinning fails, long-press the home screen and look under Widgets. For a grey placeholder, refresh from Widget help, check App info → Battery for background restrictions and re-add the widget if needed. If taps do nothing, unlock the phone, select a default UID in Auto-Wake and try the card in Wallet with NFC on. Start profiles requiring a key in Wallet. When reporting a problem, include the phone, ROM, launcher version, widget size and symptoms. Hide card numbers and personal photos.
