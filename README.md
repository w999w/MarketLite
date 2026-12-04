# <img src="docs/branding/marketlite-icon.png" width="44" height="44" alt="街角铺图标"> 商店轻享 · MarketLite

[![](https://img.shields.io/badge/powered_by-dsh-4D6BFE?style=flat-square&logo=deepseek&logoColor=white)](https://github.com/deepseek-ai/deepseek-harness) [![ChatGPT 辅助开发](https://img.shields.io/badge/ChatGPT-辅助开发-367968?style=flat-square)](https://chatgpt.com/) ![模块语言 Java](https://img.shields.io/badge/模块-Java-B65319?style=flat-square) ![构建脚本 PowerShell](https://img.shields.io/badge/构建脚本-PowerShell-2465AA?style=flat-square) [![GitHub 最新正式版](https://img.shields.io/github/v/release/w999w/MarketLite?label=正式版&color=287A54&style=flat-square)](https://github.com/w999w/MarketLite/releases/latest)

为小米应用商店减少广告和推荐，保留常用入口。**[下载 1.4.1 正式版 APK](https://github.com/w999w/MarketLite/releases/download/v1.4.1/MarketLite-1.4.1.apk)** · [源码仓库](https://github.com/w999w/MarketLite) · [Xposed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.w999w.marketlite)

## 功能

**勾选「关闭…」表示隐藏或停用该项；取消勾选表示允许展示或使用。** 升级不会反转已经保存的选择。

1. **减少广告与推荐**：按需隐藏开屏、应用详情、搜索、下载管理和升级页中已识别的展示位。可勾选「关闭展示优化」暂停本地过滤，也可单独隐藏返回第三方应用的推广浮窗。
2. **整理首页与搜索**：隐藏搜索框推广词，自选首页标签和默认打开的页面。仅商店 `4.131.s.00 / 40008780` 可拖动排序；按控件特征适配时保留商店原序。
3. **精简底部导航**：短剧、游戏、小游戏可分别隐藏，剩余按钮和圆角底栏随数量调整。
4. **商店功能设置**：在「配置 → 界面」查看经核实的商店原生选项；只有读回真实值才显示开关。本地开关只隐藏首页搜索框左侧已识别的活动入口（含果树），不写官方值；官方果园接管时不叠加本地过滤。
5. **自选「我的」入口**：保留常用快捷方式，隐藏不需要的入口与底部推荐。
6. **管理模块外观与状态**：首页查看商店适配和商店实际报告的框架名称、版本与 API 入口；在「设置」切换主题、显示或隐藏模块桌面图标，或进入「关于」。匹配到商店原生设置页时，也可从其中的「商店轻享设置」进入，隐藏桌面图标后仍可使用。

## 截图

**模块界面** · 「首页」看适配状态和最近三条日志；「配置」调整商店展示；「设置」管理模块本身，末项「关于」打开独立页面。以下是旧版截图：图中已开启的「启用展示优化」「显示桌面图标」，在 1.4.1 中分别对应**未勾选**「关闭展示优化」「关闭桌面图标」。

<p><img src="docs/screenshots/home.webp" width="30%" alt="商店轻享首页"> <img src="docs/screenshots/settings.webp" width="30%" alt="去广告设置页"> <img src="docs/screenshots/module-settings.webp" width="30%" alt="模块设置：主题、桌面图标及关于"></p>

**商店内入口** · 在已识别的商店设置页，标题下的第一项是「商店轻享设置」。它不占用「我的」页，也不依赖模块桌面图标；点按返回可回到商店设置。

![商店设置首项：商店轻享设置](docs/screenshots/store-settings-entry.webp)

**默认优化效果** · 首页搜索框的推广词变为「搜索应用」，搜索与下载管理入口保留。上图为优化前，下图为优化后。

![默认搜索框优化前后对照](docs/screenshots/default-search.webp)

**默认底栏效果** · 「短剧」「游戏」「小游戏」默认隐藏，仅保留「首页」和「我的」，外层胶囊自动收窄。取消勾选对应的「关闭底部…入口」即可允许显示；升级保留你手动保存的选择。

![仅保留首页与我的时的自适应底栏](docs/screenshots/bottom-bar.webp)

## 环境

| 机型 | 系统 | 商店版本 | 验证范围 |
| --- | --- | --- | --- |
| 小米 14 Pro | 澎湃 4 · OS4.0.2.0.XNBCNXM · Android 17 | 4.131.10（40008800） | 模块 1.4.0 × Vector 2.2 实机：API 102 加载、搜索栏推广词、设置首项点击、底栏隐藏和收紧均确认 |
| 小米 14 Pro | 澎湃 4 · OS4.0.2.0.XNBCNXM · Android 17 | 4.131.s.00（40008780） | 1.3.0 实机记录：搜索优化、底栏和设置界面 |
| 小米 14 Pro | 澎湃 3 · OS3.0.310.0.WNBCNXM · Android 16 | 4.131.s.00（40008780） | 历史实测，未对本版做完整回归 |

**框架与作用域。** 1.4 系列的唯一模块入口使用 [libxposed API 102](https://github.com/libxposed/api/releases/tag/102.0.0)，没有传统 API 82 入口。框架须明确实现 API 102，例如 [Vector 2.2](https://github.com/JingMatrix/Vector/releases/tag/v2.2)。仅支持较早接口的框架（包括原版 LSPosed 1.9.2）请保留 [1.3.0](https://github.com/w999w/MarketLite/releases/tag/v1.3.0)，不要直接升级。安装匹配的版本后在框架中启用模块，作用域勾选「小米应用商店」（`com.xiaomi.market`），强行停止并重新打开商店。模块不检查特定管理器是否安装；连接卡显示商店**实际读取配置时报告的入口**；安装了框架或模块本身不算连接成功，读过配置也不等于每个广告位都已命中。更新后重启商店以加载新代码。外观配置无需单独授予模块 Root，可选系统工具的 Root 授权保持独立。参见 [LSPosed 官方启用说明](https://github.com/LSPosed/LSPosed/wiki/How-to-use-it)、[作用域说明](https://github.com/LSPosed/LSPosed/wiki/Module-Scope) 与 [Vector 的兼容说明](https://github.com/JingMatrix/Vector/blob/v2.2/README.md)。

**商店版本。** 保留历史构建上已经核对的规则。商店更新后，搜索卡片、底部按钮和设置入口按资源语义、原生布局角色、方法签名或宿主实际建树行为识别，不依靠固定坐标或仅靠版本号。匹配含糊时不改动；找到一条规则也不表示其他功能全部生效。不会把整套旧规则强加给新版商店。上表为实机记录，不代表所有框架、系统、商店版本组合均实测通过。

**官方开关与模块过滤是两回事。** 官方开关在商店主进程内通过已核实的接口读写，不用跳转到商店设置页。未读、过期、不可用不等于关；勾选「关闭展示优化」不修改任何官方值。`4.131.s.00 / 40008780` 的果园入口、福利活动、活动专题、视频专区、软件页快应用与全球上网已有静态契约；具体只显示当前设备真实读回的项。`4.131.10 / 40008800` 已核对上述六项的接口；运行时仍只显示商店实际读回的选项。模块修改要等待商店确认，该机实测约 12 秒。想更快手动修改，在「配置 → 界面 → 商店功能设置」点「去官方设置」，再选「功能设置」。权限管理、应用锁、安全检测、未成年人模式和自动安装不会被广告开关联动。

若只缺少商店设置页的入口，请说明其他展示规则是否生效。日志中的 `host preference class lookup`、`host preference method / constructor lookup`、`hook registration`、`native screen structure` 等代表不同阶段，不能仅凭设置入口缺失断定框架不支持模块。

遇到异常请到[源码仓库提交兼容性议题](https://github.com/w999w/MarketLite/issues/new?template=store-compat.yml)。请注明**机型、系统构建号和 Android 版本、商店版本名和版本码、模块与框架版本、作用域和开关状态**；写明问题页面、复现步骤、预期与实际结果。界面问题请附打码截图或录屏，崩溃可贴相关错误片段，勿上传账号信息、设备标识或完整日志。

## 如何恢复

- **恢复某个本地展示项**：取消勾选对应的「关闭…」，再进入同一商店页面。模块不再隐藏它，是否出现仍由商店决定。
- **暂停全部本地过滤**：在「配置 → 去广告」勾选「关闭展示优化」；取消勾选即可恢复原先的过滤选择。也可在框架中停用模块，再强行停止并重新打开商店。不必清除商店数据。暂停、停用或卸载模块都不会撤销已写回的官方设置；请在商店自己的「功能设置」按需调回。
- **恢复桌面图标**：从商店自己的「设置 → 商店轻享设置」（仅在识别到该页面时显示），或从支持「模块设置」的框架管理器打开商店轻享，在「设置」取消勾选「关闭桌面图标」。也可用已授权的 ADB 运行 `adb shell am start -a android.intent.action.MAIN -c de.robv.android.xposed.category.MODULE_SETTINGS -n io.github.w999w.marketlite/io.github.marketlite.MainActivity`。仅桌面启动入口受此开关控制，模块仍安装在系统中。
- **曾卸载快应用框架**：先在「配置 → 工具」中恢复；单纯停用或卸载模块不会恢复该系统组件。详见[快应用恢复指南](https://github.com/w999w/MarketLite/blob/main/docs/quick-app-recovery.md)。

## 借鉴项目与作者

- 商店适配思路参考 [NewFuckMarketAds](https://github.com/callng/NewFuckMarketAds)，原项目作者：[callng](https://github.com/callng)。
- 展示总开关、返回推广浮窗及框架状态呈现的思路参考 [moonbai/MiMarketPurify](https://github.com/moonbai/MiMarketPurify/tree/be30f1b0c69730c40b271970b7d58e11277097e8)（GPL-3.0）。MarketLite 独立实现，不模拟授权或更改安全检查。
- 模块框架：[Vector](https://github.com/JingMatrix/Vector)，维护方：[JingMatrix](https://github.com/JingMatrix)。
- 本项目维护：[w999w](https://github.com/w999w)。商店轻享是独立社区项目，非小米官方应用。

## 开源协议

以 [GNU GPL-3.0-or-later](https://github.com/w999w/MarketLite/blob/main/LICENSE) 授权。
