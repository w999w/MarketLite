# 商店轻享 · MarketLite

小米应用商店的界面自定义模块，由 ChatGPT 编写，与用户共同实机测试。免费开源（GPL-3.0-or-later）。

非小米官方项目，按现状提供，不保证兼容所有版本。

## 下载

[GitHub Releases（下载安装包）](https://github.com/w999w/MarketLite/releases)

[下载 1.1.3 正式版](https://github.com/w999w/MarketLite/releases/download/v1.1.3/MarketLite-1.1.3.apk) · [Xposed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.w999w.marketlite/releases)

下一版 1.2.0 将采用浅色玻璃界面。配置按「去广告」「界面」「工具」分组，Root 工具默认收起。两仓提供同一份 APK。

1.1.3 SHA-256：`AD3E9E488B19D4009ED3E0E2A111272430134C7C4742E5F914A32A327BAC01D4`

1.0.1 起采用 `io.github.w999w.marketlite`，符合 Xposed 模块仓库的 GitHub 用户名前缀要求。旧包 `io.github.marketlite` 的配置不会自动迁移；请先在 Vector 停用旧模块、安装并启用新模块、重新设置配置，确认有效后再考虑卸载旧应用。不要同时启用两个版本。

- 使用 Vector/Xposed 兼容框架，建议作用域仅为 `com.xiaomi.market` 主进程。
- 功能包括广告与推荐的展示调整、首页标签管理、底栏与个人页快捷入口；不修改安全检查、安装验证、下载请求或设备标识。
- 普通界面设置无需 Root；终止商店与主用户级快应用卸载/恢复才需要单独授权。

## 实机截图

下图为 1.2.0 界面预览，在小米 14 Pro（澎湃 4）实机截取，已裁掉系统状态栏。

<p><img src="docs/screenshots/home.webp" width="32%" alt="模块首页：商店适配状态与 Vector 连接"> <img src="docs/screenshots/settings.webp" width="32%" alt="模块配置：去广告、界面、工具三个分区"></p>

**商店底栏**：仅保留「首页」和「我的」时，按钮与外层圆角背景一同居中收缩。

![实机商店底部自适应胶囊](docs/screenshots/bottom-bar.webp)

[此前的入口隐藏对照](docs/screenshots/hide-tabs.webp) · [此前的按钮居中对照](docs/screenshots/center-tabs.webp)

## 实机测试环境

| 项目 | 测试环境 |
| --- | --- |
| 机型 | Xiaomi 14 Pro（23116PN5BC / shennong） |
| 系统 | HyperOS 3.0.310.0.WNBCNXM（中国大陆版） |
| Android | 16 |
| 小米应用商店 | 4.131.s.00 |
| 模块框架 | Vector |

以上为澎湃 3 历史实测。另在同型号的澎湃 4（OS4.0.2.0.XNBCNXM / Android 17）确认商店仍为 `4.131.s.00`（`40008780`），实机验证过搜索框推广词隐藏、搜索结果顶部广告折叠和底栏隐藏。规则按**商店版本名和版本码**匹配，而非按系统大版本匹配。其他组合不启用该套规则；未逐页复现的广告不算已验证。

## 使用与恢复

安装后在 Vector 启用模块并使用模块建议范围，重新打开商店；应用首页提供权限检查与 GitHub Releases 更新检查。设置保存后自动同步，已经加载的数据可能需要重新进入对应页面。下载新版本后由 Android 系统确认安装。

停用模块或卸载本应用后，强行停止并重新打开商店，即可恢复原始界面；卸载本应用会清除本地配置。通过系统工具卸载的快应用框架不会随本应用卸载自动恢复，请参阅 [快应用命令与恢复](docs/quick-app-recovery.md)。

## 构建

JDK 17、Gradle 8.11.1、Android SDK 35：`gradle :app:assembleDebug`。本地工作目录中的 `build-local.ps1`、`test-local.ps1` 用于已有 Windows 测试环境。CI 的 debug 签名可能与本地测试 APK 不同，不保证直接覆盖安装。

适配参考：[NewFuckMarketAds](https://github.com/callng/NewFuckMarketAds)（GPL-3.0）。[GPL-3.0 许可证](https://www.gnu.org/licenses/gpl-3.0.html)。
