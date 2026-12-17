# Balance Island v1.0.0

## 架构重构与 OpenAI OAuth / 自定义 JSON 源

- 按 `core`、`di`、`domain`、`providers`、`data`、`service`、`ui` 分层重构并彻底移除旧版 WebView 实验区；保持原有应用 ID（`com.noyorin.balanceisland`）、Keystore 别名与存储键，支持由 v0.9.2 直接无损覆盖升级。
- ChatGPT / Codex 正式转正为原生 OpenAI OAuth 2.0 接入（Custom Tabs PKCE 环回回调 + Device Code 备用登录），Refresh Token 经 `SecureKeyStore` 加密持久化并自动轮换。
- 新增通用只读「自定义 JSON 源」，自动识别余额、预算与多窗口套餐配额（公网强制 HTTPS，本机回环/局域网/Tailscale 允许 HTTP）。

## Aero 液态玻璃 UI 与主题定制

- 接入 PrismalAGSL，支持 Aero 磨砂/液态玻璃与 Material 3 双风格切换、底部 4 栏紧凑导航、主题色选择器（精选配色与自定义色相）及自定义背景图。
- 包含 PR #8 后台服务重启后自动恢复浮岛的持久化修复，以及刘海屏裁剪兼容、`backup_rules.xml` 与 `SecureKeyStore` 异常索引保护。

## 性能、功耗优化与浮岛体验增强

- **低 CPU / 低功耗**：`MainActivity.onStop()` 自动释放 Compose/AGSL 前台渲染并分离背景与内容图层；浮岛跑马灯采用 20 fps 预渲染低耗绘制；支持息屏刷新策略（保持/降频 30 分钟/暂停）与仅 Wi-Fi 刷新开关、横屏自动隐藏及前台通知栏余额摘要与「立即刷新」操作。
- **Codex 窄浮岛适配与圆形表盘图标**：新增压缩倒计时格式与「自动分级 / 无限滚动」模式切换、优先读取 JWT 显示名（回退 4 字符邮箱）与多账号 4 字符标签；支持悬浮窗 OpenAI 风格双弧圆形表盘图标（文字/表盘二选一）、运行时拖动位置校准，以及跟随系统 DPI / 开发者选项最小宽度变化实时缩放。

## 发布产物与验证

- 正式 Release 同时提供签名安装包 `BalanceIsland-v1.0.0.apk` 与最小可构建源码包 `BalanceIsland-v1.0.0-source-minimal.zip`（含 `app/src/main`、Gradle 工程配置、wrapper 与许可声明）。
- 五套语言资源同步至 335 个 string key；92 项 JVM 单元测试、Android Lint、Debug 与 Release 构建全部通过。
- 延续正式发布证书，可从 v0.9.2 及同证书主包直接覆盖升级并保留应用数据；最低支持 Android 8.0（API 26）。
