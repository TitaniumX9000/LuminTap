# Automation · 1.9 Preview

## 设置 → 定时开关 NFC

添加关闭时段，点击重复日期选择开始日。周五 23:00–07:00 包括周六凌晨。相邻时段允许首尾相接，重复、完全包含、跨周重叠均会提示冲突。全天候关闭整周的计划无法保存。

旧版时段默认每天重复。已启用的旧重叠计划继续按合并结果运行，编辑器标记冲突，停用后需要先修正才能重新启用。在计划关闭期间可临时开启 NFC，下一次计划切换后恢复自动管理。修改计划、调整系统时间或时区、重启会重新计算。

## 设置 → 自动化

- **定时选卡** 只在感应唤醒和磁贴启动身份卡时选择卡片。时段外使用默认卡，不会在时间边界强制切换正在模拟的卡。请先在感应唤醒中选好默认卡。选卡计划和系统开关计划分别检查冲突，选卡不会主动打开 NFC。
- **临时模拟** 选择已保存的身份卡，选 30、60 或 300 秒。需要系统精确闹钟授权和可用的 UID 接口，不会覆盖已有模拟。模拟期间可提前停止。手动切换其他卡会取消旧计时。系统限制、强行停止或撤销闹钟权限可能使恢复延迟，请核对停止状态。
- **桌面小组件** 点击卡面左半边或右半边切换上一张或下一张默认身份卡，不启动模拟或打开应用。桌面显示卡名和卡面，请勿使用敏感照片。桌面不支持直接添加时，可长按桌面选择小组件。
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

Card schedules choose the UID card at the next Auto-Wake or tile activation. Tap the left or right half of the widget to cycle default cards without opening the app or starting emulation. Card names and art are visible on the launcher. Pin individual cards for direct access. Timers are best effort under Android power restrictions.
