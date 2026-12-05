# AutoQuest 识别资源说明

`AutoQuestFeature` 依赖本目录下的 `Recognition.json` 和一批模板图（PNG）。
模板缺失时功能不会崩溃：首次匹配失败会打一条「识别资源缺失」日志并自动暂停，
补上图片后重新开启「自动委托」开关即可。

## 需要的模板

| 对象名 | 文件名 | 用途 / 建议裁剪内容 |
|---|---|---|
| QuestPanel | quest_panel.png | 委托面板特征（标题栏或面板一角） |
| AcceptAll | accept_all.png | 「全部接取」按钮 |
| KatherineTalk | katherine_talk.png | 凯瑟琳对话气泡/名字 |
| TalkContinue | talk_continue.png | 剧情对话右下角「继续」 |
| ClaimReward | claim_reward.png | 领奖界面的「领取」按钮（✅ 已有） |
| ReDispatch | re_dispatch.png | 派遣界面的「重新派遣」按钮 |
| HpBar | hp_bar.png | **只在战斗时出现**的特征 |
| MainUi | main_paimon.png | 主界面固定元素（当前复用派蒙菜单按钮，省一张截图） |
| MainPaimon | main_paimon.png | 左上角派蒙菜单按钮（✅ 已有，取自 bettergi-scripts-list） |
| Handbook | handbook.png | 派蒙菜单里的「冒险之证」图标（✅ 已有） |
| CommissionTab | commission_tab.png | 冒险之证里的「委托」页签/入口 |
| PanelClose | panel_close.png | 面板左上角返回/关闭箭头 |
| DispatchSelect | dispatch_select.png | 派遣选人面板特征（标题或一角） |
| DispatchChar | dispatch_char.png | 可选角色条目（点一下选中一个） |
| DispatchConfirm | dispatch_confirm.png | 「派遣 / 确认」按钮（✅ 已有） |
| CannotReceive | cannot_receive.png | 「今日奖励已领取」提示（✅ 已有，用于停止重复领取） |

## 裁剪尺寸

**除 `main_paimon.png` 外**（它是 3040×1904 参考分辨率，配置里带 `reference`），
其余模板按 **1920×1080 基准**裁剪：

1. 手机原图截图，等比缩放到宽 1920；
2. 紧贴裁出元素，存成同名 PNG；
3. 放本目录即可（也可放 `本目录/<宽>x<高>/` 精确分辨率子目录）。

如果直接拿 1080P 截图裁，模板会被再缩小一次，匹配不上。

## 调参

- 误匹配：把 `threshold` 从 0.8 提到 0.85。
- 想省性能：给对象加 `search.box`（坐标基于 1920×1080），例如
  `"search": { "box": "rect(1200, 400, 700, 500)" }`。
- `HpBar` 一定不要用常驻血条，否则会一直判定「战斗中」。

## 凯瑟琳路线

导航依赖 `pathing-routes/katherine.route`：
`/sdcard/Android/data/com.bettergi.pocket/files/pathing-routes/katherine.route`。
内容是 BetterGI 路线 JSON（`info` + `positions`），可从电脑版 BetterGI 录制/导出。