# AutoQuest 识别资源说明

`AutoQuestFeature` 用到的模板（全部 1920×1080 基准）：

| 对象 | 文件 | 状态 | 来源 |
|---|---|---|---|
| MainUi | main_paimon.png | ✅ | 派蒙菜单按钮（scripts-list） |
| DailyReward | daily_reward.png | ✅ | BetterGI AutoSkip `icon_daily_reward.png` |
| Explore | explore.png | ✅ | BetterGI AutoSkip `icon_explore.png` |
| ClaimReward | claim_reward.png | ✅ | scripts-list「领取奖励」 |
| CannotReceive | cannot_receive.png | ✅ | scripts-list「今日奖励已领取」 |
| DispatchConfirm | dispatch_confirm.png | ✅ | 实机截图（探索派遣结果「确认」） |
| DispatchPanel | dispatch_panel.png | ✅ | 实机截图（探索派遣标题） |
| ClaimAll | claim_all.png | ✅ | 实机截图（全部领取按钮） |
| DispatchAgain | dispatch_again.png | ✅ | 实机截图（探索派遣结果「再次派遣」） |
| HpBar | hp_bar.png | ❌ 待补 | 只在战斗时出现的特征 |
| ReDispatch | re_dispatch.png | ❌ 待补 | 「重新派遣」对话按钮（另有 Explore 可用，可不上） |

待补的按 1920 宽基准裁剪（截图缩到宽 1920 再裁元素）即可，不用改代码。

## 移动端实机结论

每日委托登录后就是「已接取」状态，任务面板只有追踪，没有桌面版 F1 冒险之证里的「全部接取」。
领奖和派遣都在凯瑟琳对话里：
- 点「领取奖励」图标（DailyReward）直到出现「今日奖励已领取」（CannotReceive）；
- 点「探索派遣」图标（Explore）→ 选人 → 确认。

## 凯瑟琳路线

`pathing-routes/katherine.route`，内容是 BetterGI 路线 JSON（`info`+`positions`）。
仓库内置了 `assets/pathing/autoquest/冒险家协会_*.json`，复制对应地区的一条即可。
