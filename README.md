# Standby Bucket Manager

一个基于 **Shizuku**（ADB 权限，无需 Root）的 Android 轻量工具，用来查看和修改任意应用（含系统应用）的 **App Standby Bucket（应用待机分组）** 及 `RUN_ANY_IN_BACKGROUND` 后台运行状态。

## 功能

- 自动检测 Shizuku 运行与授权状态，一键请求授权
- 列出所有已安装应用（支持开关 **显示系统应用**）
- 实时搜索（应用名 / 包名）与按分组筛选（`Active 10` / `Working 20` / `Frequent 30` / `Rare 40` / `Restricted 45`）
- 点击任意应用即可修改 `standby-bucket`：
  - `am set-standby-bucket --user 0 <pkg> <active|working_set|frequent|rare|restricted>`
- 顺带查看并一键切换该应用的 `RUN_ANY_IN_BACKGROUND`（`allow` / `ignore`）

## 环境要求

- Android 9.0+（`minSdk = 28`）
- 已安装并启动 [Shizuku](https://shizuku.rikka.app/)（无线调试或 Root 模式均可）

## 构建

```bash
gradle assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。
