# Standby Bucket Manager

一个基于 **Shizuku**（ADB 权限，无需 Root）的 Android 轻量工具，提供 **待机分组管理** + **推送诊断（FCM / MiPush）** 双标签页 Material 3 界面。

## 功能

### 1. 待机分组（Buckets）
- 自动检测 Shizuku 运行与授权状态，一键请求授权
- 列出所有已安装应用（支持 **显示系统应用** 开关），实时搜索 + 分组筛选
- 顶部 `?` 按钮提供每个 `standby-bucket` 取值对 **后台任务、闹钟、联网、推送延迟和省电** 的具体影响说明
- 点击应用修改 `standby-bucket`（`am set-standby-bucket --user 0`），并支持一键切换 `RUN_ANY_IN_BACKGROUND`（`allow` / `ignore`）

### 2. 推送诊断（FCM / MiPush）
- 实时读取系统 **`GcmService`** 状态：连接服务器（`mtalk.google.com:5228`）、在线时长、重连次数、失败登录数、心跳间隔、`GMS` 是否在 Doze 白名单
- 检测每个应用是否支持 **FCM** / **MiPush**，是否开启通知权限（`POST_NOTIFICATIONS`），以及是否存在**被禁用的推送组件**（如 `XMPushService`、`NetworkStatusReceiver`、`FirebaseMessagingService`）
- 筛选 `异常/有风险` 应用，点击即可**一键启用被禁用的推送组件**或调整待机分组
- 内置 **「什么是 FCM？」** 新手 1 分钟说明

> **关于 FCM Token 的技术说明**：每个应用的 FCM Token 保存在各自的私有 `/data/data/` 目录及 Google 服务端。由于 Android 沙盒限制，Shizuku（ADB `shell` 权限，非 Root）无法读取其他应用的私有 Token 明文或服务端过期时间，因此本工具通过通道状态、组件启用状态、通知权限与待机分组来进行实用诊断。

## 环境要求

- Android 9.0+（`minSdk = 28`）
- 已安装并启动 [Shizuku](https://shizuku.rikka.app/)

## 构建

通过 GitHub Actions 自动构建并发布至 Releases（推送 `v*` 标签自动附加 APK）。
