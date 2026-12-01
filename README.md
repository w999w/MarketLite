# <img src="docs/branding/marketlite-icon.png" width="44" height="44" alt="街角铺图标"> 商店轻享 · MarketLite

[![](https://img.shields.io/badge/powered_by-dsh-4D6BFE?style=flat-square&logo=deepseek&logoColor=white)](https://github.com/deepseek-ai/deepseek-harness) [![ChatGPT 辅助开发](https://img.shields.io/badge/ChatGPT-辅助开发-367968?style=flat-square)](https://chatgpt.com/) ![模块语言 Java](https://img.shields.io/badge/模块-Java-B65319?style=flat-square) ![构建脚本 PowerShell](https://img.shields.io/badge/构建脚本-PowerShell-2465AA?style=flat-square) [![正式版 1.2.1](https://img.shields.io/badge/正式版-1.2.1-287A54?style=flat-square)](https://github.com/w999w/MarketLite/releases/tag/v1.2.1)

为小米应用商店减少广告和推荐，保留常用入口。**[下载正式版 APK](https://github.com/w999w/MarketLite/releases/download/v1.2.1/MarketLite-1.2.1.apk)** · [源码仓库](https://github.com/w999w/MarketLite) · [Xposed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.w999w.marketlite)

## 功能

1. **减少广告与推荐**：按需隐藏开屏、应用详情、搜索、下载管理和升级页中已识别的展示位。
2. **整理首页与搜索**：隐藏搜索框推广词，自选首页标签、顺序和默认打开的页面。
3. **精简底部导航**：短剧、游戏、小游戏可分别隐藏，剩余按钮和圆角底栏随数量调整。
4. **自选「我的」入口**：保留常用快捷方式，隐藏不需要的入口与底部推荐。
5. **管理模块外观与状态**：首页显示适配状态和离线更新日志。默认玻璃主题，也可切换为支持自定义配色的清晰纯色主题。

## 截图

**模块界面** · 首页可切换主题，底部保留最近三条更新日志。配置分为「去广告」「界面」「工具」三个标签页，页内功能默认展开。

<p><img src="docs/screenshots/home.webp" width="30%" alt="商店轻享首页"> <img src="docs/screenshots/settings.webp" width="30%" alt="去广告设置页"> <img src="docs/screenshots/flat.webp" width="30%" alt="清晰纯色主题：无描边白色分组卡与薄荷绿状态卡"></p>

**默认优化效果** · 首页搜索框的推广词变为「搜索应用」，搜索与下载管理入口保留。上图为优化前，下图为优化后。

![默认搜索框优化前后对照](docs/screenshots/default-search.webp)

**默认底栏效果** · 「短剧」「游戏」「小游戏」默认隐藏，仅保留「首页」和「我的」，外层胶囊自动收窄。关掉对应的隐藏开关即可恢复；升级保留你手动保存的选择。

![仅保留首页与我的时的自适应底栏](docs/screenshots/bottom-bar.webp)

## 环境

| 机型 | 系统 | 商店版本 | 验证范围 |
| --- | --- | --- | --- |
| 小米 14 Pro | 澎湃 4 · OS4.0.2.0.XNBCNXM · Android 17 | 4.131.s.00（40008780） | 实机安装；搜索优化、底栏和设置界面 |
| 小米 14 Pro | 澎湃 3 · OS3.0.310.0.WNBCNXM · Android 16 | 4.131.s.00（40008780） | 历史实测，未对本版做完整回归 |

在 **Vector** 中启用「商店轻享」，作用域只选小米应用商店（`com.xiaomi.market`），然后重新启动商店。按商店**版本名和版本码**匹配规则，未知版本不套用已知规则。显示设置不需要单独授予模块 Root，系统工具另行授权。

## 如何恢复

- **恢复某一项**：在模块配置中关闭对应的「去除」开关，或重新开启「显示」开关，然后重新进入商店页面。
- **恢复整个商店界面**：在 Vector 停用模块，强行停止并重新打开小米应用商店。不必清除商店数据。
- **曾卸载快应用框架**：先在「配置 → 工具」中恢复；单纯停用或卸载模块不会恢复该系统组件。详见[快应用恢复指南](https://github.com/w999w/MarketLite/blob/main/docs/quick-app-recovery.md)。

## 借鉴项目与作者

- 商店适配思路参考 [NewFuckMarketAds](https://github.com/callng/NewFuckMarketAds)，原项目作者：[callng](https://github.com/callng)。
- 模块框架：[Vector](https://github.com/JingMatrix/Vector)，维护方：[JingMatrix](https://github.com/JingMatrix)。
- 本项目维护：[w999w](https://github.com/w999w)。商店轻享是独立社区项目，非小米官方应用。

## 开源协议

以 [GNU GPL-3.0-or-later](https://github.com/w999w/MarketLite/blob/main/LICENSE) 授权。
