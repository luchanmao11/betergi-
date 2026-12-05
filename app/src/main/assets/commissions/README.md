# 委托流程数据（来自 BetterGI 脚本仓库）

本目录是 **BetterGI 脚本仓库** 中 `repo/js/AutoCommission/assets/process/` 的原始拷贝，
用于驱动 Android 端的委托流程。目录结构：

```
commissions/<委托名>/<地区>/process.json   # 步骤
commissions/<委托名>/<地区>/*.json          # 该委托用到的地图追踪路线
```

`process.json` 的步骤类型：`地图追踪`、`对话`、`按键`、`等待`、`委托描述检测` 等，
解析逻辑见 `app/src/main/java/com/bettergi/pocket/feature/autoquest/plan/`。

来源：<https://github.com/babalae/bettergi-scripts-list>（AutoCommission 脚本，作者：星野）。
仅做格式解析与移动端适配（「按键 F」转为点击交互提示），未修改原始数据。
如果上游更新，重新拷贝本目录即可，代码无需改动。